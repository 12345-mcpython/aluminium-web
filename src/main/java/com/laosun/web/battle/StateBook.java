package com.laosun.web.battle;

import com.laosun.aluminium.content.GameData;
import com.laosun.aluminium.model.CharacterData;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the content files themselves say about a state: the word the game uses for it, whose it is, and the rules
 * that put it on or read it.
 *
 * <p>The state-name table ({@code game/state_names.json}) declares every identity and its display word but no
 * meaning. The meaning is in the rule files: every rule carries a {@code source} line quoting the game's own text
 * (「当【白花之刻】达到2层时，罗刹会消耗全部【白花之刻】展开结界。」), and a rule names the state it applies or
 * checks for. So a state is explained by quoting the rules around it - the game's wording, not a paraphrase of it.
 *
 * <p>Quotes are kept per rule file, because a shared state is not a shared meaning: every character carries
 * {@code sys:technique}, and each character's file says something different about it. A unit is only ever shown
 * the quotes from its own file (or, for a state another character put on it, from that character's file), never
 * another character's.
 *
 * <p>The index is built on first use and kept: the rule files are a few megabytes, and a battle only ever shows a
 * handful of states.
 */
final class StateBook {

    private StateBook() {
    }

    /** Where a rule says "this unit carries that state": {@code has_state char:1203/barrier}. */
    private static final Pattern STATE_REF = Pattern.compile("has_state\\s+(\\S+)");

    /** The rule fields that name a state directly. */
    private static final Set<String> NAMING_FIELDS = Set.of("buff", "state", "while_state");

    private static final int MOST_QUOTES = 6;

    private static final Map<String, String> WORDS = new HashMap<>();
    private static final Map<String, String> OWNERS = new HashMap<>();

    static {
        loadNames();
    }

    private static volatile Map<String, Map<String, List<String>>> quotes;

    /**
     * The word the game uses for an identity.
     *
     * @param identity what the engine calls it
     * @return the declared word, or null when the table does not declare one
     */
    static String word(String identity) {
        return identity == null ? null : WORDS.get(identity);
    }

    /**
     * Whose state this is, as a character name: the owner the state-name table declares.
     *
     * @param identity what the engine calls it
     * @return the owner's name, or empty for a state the battle model owns
     */
    static String ownerName(String identity) {
        String cid = identity == null ? null : OWNERS.get(identity);
        if (cid == null) {
            return "";
        }
        try {
            CharacterData data = GameData.DEFAULT.characters().get(Integer.parseInt(cid));
            if (data == null || data.name() == null) {
                return "";
            }
            String chinese = data.name().chinese();
            return chinese == null || chinese.isBlank() ? data.name().english() : chinese;
        } catch (NumberFormatException notACid) {
            return "";
        }
    }

    /**
     * The game text of the rules that apply this state or check for it - from the file of the character it is
     * about, or of the character the state belongs to.
     *
     * @param identity what the engine calls it
     * @param cid      the character whose file is the one to read, or null when there is none
     * @return the quotes, possibly empty, never null
     */
    static List<String> quotes(String identity, Integer cid) {
        if (identity == null || identity.isBlank()) {
            return List.of();
        }
        Map<String, List<String>> byFile = quotes().get(identity);
        if (byFile == null || byFile.isEmpty()) {
            return List.of();
        }
        List<String> own = fromFile(byFile, cid);
        if (own != null) {
            return own;
        }
        String owner = OWNERS.get(identity);
        if (owner != null) {
            List<String> owned = fromFile(byFile, parse(owner));
            if (owned != null) {
                return owned;
            }
        }
        return List.of();
    }

    /** The quotes one character's file holds for this state, across every folder that file could live in. */
    private static List<String> fromFile(Map<String, List<String>> byFile, Integer cid) {
        if (cid == null) {
            return null;
        }
        List<String> found = byFile.get("characters/" + cid);
        if (found != null && !found.isEmpty()) {
            return found;
        }
        for (Map.Entry<String, List<String>> entry : byFile.entrySet()) {
            if (entry.getKey().endsWith("/" + cid) && !entry.getValue().isEmpty()) {
                return entry.getValue();
            }
        }
        return null;
    }

    private static Integer parse(String cid) {
        try {
            return Integer.valueOf(cid);
        } catch (NumberFormatException notACid) {
            return null;
        }
    }

    private static Map<String, Map<String, List<String>>> quotes() {
        Map<String, Map<String, List<String>>> built = quotes;
        if (built == null) {
            synchronized (StateBook.class) {
                built = quotes;
                if (built == null) {
                    built = buildQuotes();
                    quotes = built;
                }
            }
        }
        return built;
    }

    private static Map<String, Map<String, List<String>>> buildQuotes() {
        Map<String, Map<String, List<String>>> into = new LinkedHashMap<>();
        PathMatchingResourcePatternResolver resolver =
                new PathMatchingResourcePatternResolver(StateBook.class.getClassLoader());
        JsonMapper mapper = JsonMapper.builder().build();
        String[] folders = {"characters", "light_cones", "relic_sets", "memosprites", "warehouse"};
        for (String folder : folders) {
            Resource[] files;
            try {
                files = resolver.getResources("classpath*:game/" + folder + "/*.json");
            } catch (Exception unreadable) {
                continue;
            }
            for (Resource file : files) {
                String name = file.getFilename();
                if (name == null || !name.endsWith(".json")) {
                    continue;
                }
                String key = folder + "/" + name.substring(0, name.length() - ".json".length());
                try (InputStream in = file.getInputStream()) {
                    index(mapper.readValue(in, Map.class), into, key);
                } catch (Exception unreadable) {
                    // A file this screen cannot read explains nothing; the state falls back to its own word.
                }
            }
        }
        Map<String, Map<String, List<String>>> frozen = new HashMap<>();
        for (Map.Entry<String, Map<String, List<String>>> entry : into.entrySet()) {
            Map<String, List<String>> byFile = new HashMap<>();
            for (Map.Entry<String, List<String>> perFile : entry.getValue().entrySet()) {
                List<String> distinct = new ArrayList<>(new LinkedHashSet<>(perFile.getValue()));
                byFile.put(perFile.getKey(), List.copyOf(distinct.subList(0, Math.min(distinct.size(), MOST_QUOTES))));
            }
            frozen.put(entry.getKey(), Map.copyOf(byFile));
        }
        return Map.copyOf(frozen);
    }

    /** Every rule in one file: a rule is any object that carries a {@code source} line. */
    private static void index(Object node, Map<String, Map<String, List<String>>> into, String file) {
        if (node instanceof Map<?, ?> map) {
            Object source = map.get("source");
            if (source instanceof String text && !text.isBlank()) {
                Set<String> named = new LinkedHashSet<>();
                collect(map, named);
                String quote = quote(text);
                if (quote != null) {
                    for (String identity : named) {
                        into.computeIfAbsent(identity, key -> new LinkedHashMap<>())
                                .computeIfAbsent(file, key -> new ArrayList<>())
                                .add(quote);
                    }
                }
            }
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if ("_note".equals(entry.getKey())) {
                    continue;
                }
                index(entry.getValue(), into, file);
            }
        } else if (node instanceof List<?> list) {
            for (Object item : list) {
                index(item, into, file);
            }
        }
    }

    /** The states one rule names, in its effects and in its conditions. */
    private static void collect(Object node, Set<String> named) {
        if (node instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String field = String.valueOf(entry.getKey());
                Object value = entry.getValue();
                if ("_note".equals(field) || "source".equals(field)) {
                    continue;
                }
                if (NAMING_FIELDS.contains(field) && value instanceof String identity && !identity.isBlank()) {
                    named.add(identity.strip());
                    continue;
                }
                if (value instanceof String text) {
                    Matcher matcher = STATE_REF.matcher(text);
                    while (matcher.find()) {
                        named.add(matcher.group(1));
                    }
                    continue;
                }
                collect(value, named);
            }
        } else if (node instanceof List<?> list) {
            for (Object item : list) {
                collect(item, named);
            }
        }
    }

    /**
     * The game's own words out of a rule's source line: the line reads "1203 罗刹 天赋 生息的轮转 (120304,
     * Enhance): 「...」 效果量（Lv10）= ...", and the quoted sentence is the part a player would recognise.
     *
     * @param source the whole source line
     * @return the quoted text, or the whole line when it quotes nothing
     */
    private static String quote(String source) {
        int open = source.indexOf('\u300c');
        int close = source.lastIndexOf('\u300d');
        if (open >= 0 && close > open) {
            return source.substring(open, close + 1);
        }
        return source.strip();
    }

    private static void loadNames() {
        try (InputStream in = StateBook.class.getResourceAsStream("/game/state_names.json")) {
            if (in == null) {
                return;
            }
            JsonNode root = JsonMapper.builder().build().readTree(in);
            JsonNode entries = root.get("entries");
            if (entries == null) {
                return;
            }
            for (JsonNode entry : entries) {
                String identity = text(entry, "name");
                if (identity == null) {
                    continue;
                }
                String zh = text(entry, "zh");
                String en = text(entry, "en");
                String word = zh != null ? zh : en;
                if (word != null) {
                    WORDS.put(identity, word);
                }
                String owner = text(entry, "owner");
                if (owner != null && owner.chars().allMatch(Character::isDigit)) {
                    OWNERS.put(identity, owner);
                }
            }
        } catch (Exception unreadable) {
            // No table: every identity falls back to itself, which is a worse screen and never a wrong one.
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asString();
    }
}

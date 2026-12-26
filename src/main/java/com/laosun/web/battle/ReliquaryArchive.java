package com.laosun.web.battle;

import com.laosun.aluminium.content.Constant;
import com.laosun.aluminium.data.ExRanks;
import com.laosun.aluminium.enums.AttributeType;
import com.laosun.aluminium.enums.RelicType;
import com.laosun.aluminium.model.RelicSubAttribute;
import com.laosun.web.battle.Views.RelicRequest;
import com.laosun.web.battle.Views.SubRequest;
import com.laosun.web.battle.Views.WeaponRequest;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads the {@code relics[]} of a reliquary-archiver export and converts each piece back to the engine's
 * {@code (promoteLevel, attributeLevel)} sub-stat representation. The archive stores rolled values and roll
 * counts; the engine expands two integers through its own sub-attribute table, so the conversion is exact
 * inversion of that table and is checked back against the archived value.
 */
final class ReliquaryArchive {

    private static final Map<String, RelicType> SLOTS = Map.of(
            "Head", RelicType.HEAD,
            "Hands", RelicType.HAND,
            "Body", RelicType.BODY,
            "Feet", RelicType.BOOT,
            "Planar Sphere", RelicType.BALL,
            "Link Rope", RelicType.LINE);

    private static final Map<String, AttributeType> MAIN_STATS = Map.ofEntries(
            Map.entry("HP", AttributeType.HEALTH_PERCENT),
            Map.entry("ATK", AttributeType.ATTACK_PERCENT),
            Map.entry("DEF", AttributeType.DEFENCE_PERCENT),
            Map.entry("SPD", AttributeType.SPEED),
            Map.entry("CRIT Rate", AttributeType.CRIT_CHANCE),
            Map.entry("CRIT DMG", AttributeType.CRIT_ATTACK),
            Map.entry("Outgoing Healing Boost", AttributeType.OUTGOING_HEALING_BOOST),
            Map.entry("Energy Regeneration Rate", AttributeType.ENERGY_REGENERATION_RATE),
            Map.entry("Effect Hit Rate", AttributeType.EFFECT_HIT_RATE),
            Map.entry("Effect RES", AttributeType.EFFECT_RESISTANCE),
            Map.entry("Break Effect", AttributeType.BREAKING_EFFECT),
            Map.entry("Physical DMG Boost", AttributeType.PHYSICAL_DAMAGE_BOOST),
            Map.entry("Fire DMG Boost", AttributeType.FIRE_DAMAGE_BOOST),
            Map.entry("Ice DMG Boost", AttributeType.ICE_DAMAGE_BOOST),
            Map.entry("Lightning DMG Boost", AttributeType.THUNDER_DAMAGE_BOOST),
            Map.entry("Wind DMG Boost", AttributeType.WIND_DAMAGE_BOOST),
            Map.entry("Quantum DMG Boost", AttributeType.QUANTUM_DAMAGE_BOOST),
            Map.entry("Imaginary DMG Boost", AttributeType.IMAGINARY_DAMAGE_BOOST));

    private static final Map<String, AttributeType> SUB_STATS = Map.ofEntries(
            Map.entry("HP", AttributeType.HEALTH),
            Map.entry("ATK", AttributeType.ATTACK),
            Map.entry("DEF", AttributeType.DEFENCE),
            Map.entry("HP_", AttributeType.HEALTH_PERCENT),
            Map.entry("ATK_", AttributeType.ATTACK_PERCENT),
            Map.entry("DEF_", AttributeType.DEFENCE_PERCENT),
            Map.entry("SPD", AttributeType.SPEED),
            Map.entry("CRIT Rate_", AttributeType.CRIT_CHANCE),
            Map.entry("CRIT DMG_", AttributeType.CRIT_ATTACK),
            Map.entry("Effect Hit Rate_", AttributeType.EFFECT_HIT_RATE),
            Map.entry("Effect RES_", AttributeType.EFFECT_RESISTANCE),
            Map.entry("Break Effect_", AttributeType.BREAKING_EFFECT));

    private static final Map<String, String> SKILLS = Map.of(
            "basic", "COMMON",
            "skill", "SKILL",
            "ult", "ULTRA",
            "talent", "TALENT",
            "elation", "ELATION_SKILL");

    private static final Map<String, String> MEMOSPRITE_SKILLS = Map.of(
            "skill", "SUMMON_SKILL",
            "talent", "SUMMON_TALENT");

    /** One character copy read from the archive. */
    record ArchivedCharacter(int cid, int level, int eidolonRank, boolean exRank,
                             Map<String, Integer> skillLevels, WeaponRequest weapon) {
    }

    /** One relic read from the archive and the template id the archive says is wearing it. */
    record ArchivedRelic(RelicRequest request, Integer ownerCid) {
    }

    /** The parts of the archive that floor the player's roster: characters and their relics. */
    record ArchivedAccount(List<ArchivedCharacter> characters, List<ArchivedRelic> relics) {
    }

    private ReliquaryArchive() {
    }

    /**
     * Converts every relic in the archive. The whole list is validated before it is returned, so the caller
     * can apply the import atomically and report the offending entry when one is malformed.
     *
     * @param archive the parsed export, either the whole object or its bare {@code relics} array
     * @return one engine-facing piece request per archived relic, in archive order
     */
    static List<RelicRequest> relics(JsonNode archive) {
        if (archive == null) {
            throw new IllegalArgumentException("a reliquary-archiver archive is required");
        }
        JsonNode relics = root(archive) ? archive.get("relics") : archive;
        if (relics == null || !relics.isArray()) {
            throw new IllegalArgumentException("not a reliquary-archiver archive: missing relics[]");
        }
        List<RelicRequest> out = new ArrayList<>(relics.size());
        int index = 0;
        for (JsonNode entry : relics) {
            try {
                out.add(relic(entry));
            } catch (RuntimeException malformed) {
                throw new IllegalArgumentException("relics[" + index + "]: " + malformed.getMessage(), malformed);
            }
            index++;
        }
        return List.copyOf(out);
    }

    /**
     * Reads the archived characters, their equipped light cones, and the relics together with the character
     * template each was worn by. The caller maps those templates to the newly created copy ids.
     *
     * @param archive the parsed export object
     * @return characters and owned relic entries
     */
    static ArchivedAccount account(JsonNode archive) {
        if (!root(archive)) {
            throw new IllegalArgumentException("a reliquary-archiver archive object is required");
        }
        JsonNode characterNodes = archive.get("characters");
        JsonNode coneNodes = archive.get("light_cones");
        JsonNode relicNodes = archive.get("relics");
        if (characterNodes == null || !characterNodes.isArray()) {
            throw new IllegalArgumentException("not a reliquary-archiver archive: missing characters[]");
        }
        if (coneNodes == null || !coneNodes.isArray()) {
            throw new IllegalArgumentException("not a reliquary-archiver archive: missing light_cones[]");
        }
        if (relicNodes == null || !relicNodes.isArray()) {
            throw new IllegalArgumentException("not a reliquary-archiver archive: missing relics[]");
        }

        Map<String, WeaponRequest> cones = new LinkedHashMap<>();
        int index = 0;
        for (JsonNode node : coneNodes) {
            try {
                if (node == null || !node.isObject()) {
                    throw new IllegalArgumentException("the light cone entry is not an object");
                }
                String owner = owner(node, "location");
                if (owner == null) {
                    index++;
                    continue;
                }
                if (cones.put(owner, lightCone(node)) != null) {
                    throw new IllegalArgumentException("two light cones are worn by character " + owner);
                }
            } catch (RuntimeException malformed) {
                throw new IllegalArgumentException("light_cones[" + index + "]: " + malformed.getMessage(), malformed);
            }
            index++;
        }

        List<ArchivedCharacter> characters = new ArrayList<>(characterNodes.size());
        Set<String> templates = new java.util.LinkedHashSet<>();
        index = 0;
        for (JsonNode node : characterNodes) {
            try {
                ArchivedCharacter character = character(node, cones.get(id(node)));
                if (!templates.add(Integer.toString(character.cid()))) {
                    throw new IllegalArgumentException("character template " + character.cid() + " appears twice");
                }
                characters.add(character);
            } catch (RuntimeException malformed) {
                throw new IllegalArgumentException("characters[" + index + "]: " + malformed.getMessage(), malformed);
            }
            index++;
        }

        List<ArchivedRelic> relics = new ArrayList<>(relicNodes.size());
        index = 0;
        for (JsonNode node : relicNodes) {
            try {
                RelicRequest request = relic(node);
                String owner = owner(node, "location");
                Integer ownerCid = owner == null ? null : parseInteger(owner, "location");
                if (ownerCid != null && !templates.contains(Integer.toString(ownerCid))) {
                    throw new IllegalArgumentException("relic owner " + ownerCid
                            + " is not among the archived characters");
                }
                relics.add(new ArchivedRelic(request, ownerCid));
            } catch (RuntimeException malformed) {
                throw new IllegalArgumentException("relics[" + index + "]: " + malformed.getMessage(), malformed);
            }
            index++;
        }
        return new ArchivedAccount(List.copyOf(characters), List.copyOf(relics));
    }

    private static boolean root(JsonNode archive) {
        if (archive == null || !archive.isObject()) {
            return false;
        }
        String source = text(archive, "source");
        if (source != null && !source.isBlank() && !source.equals("reliquary_archiver")) {
            throw new IllegalArgumentException("unsupported archive source: " + source);
        }
        return true;
    }

    private static WeaponRequest lightCone(JsonNode node) {
        int id = parseInteger(requiredText(node, "id"), "id");
        int level = integer(node, "level");
        int ascension = integer(node, "ascension");
        int superimposition = integer(node, "superimposition");
        if (!Constant.WEAPONS.containsKey(id)) {
            throw new IllegalArgumentException("unknown light cone id " + id);
        }
        return new WeaponRequest(id, level, ascension > 0, superimposition);
    }

    private static ArchivedCharacter character(JsonNode node, WeaponRequest weapon) {
        if (node == null || !node.isObject()) {
            throw new IllegalArgumentException("the character entry is not an object");
        }
        int cid = parseInteger(requiredText(node, "id"), "id");
        int level = integer(node, "level");
        int eidolon = integer(node, "eidolon");
        JsonNode skills = node.get("skills");
        if (skills == null || !skills.isObject()) {
            throw new IllegalArgumentException("skills is missing or not an object");
        }
        Map<String, Integer> levels = new LinkedHashMap<>();
        for (Map.Entry<String, String> mapping : SKILLS.entrySet()) {
            JsonNode value = skills.get(mapping.getKey());
            if (value != null) {
                if (!value.isNumber()) {
                    throw new IllegalArgumentException("skill " + mapping.getKey() + " level is not a number");
                }
                levels.put(mapping.getValue(), value.asInt());
            }
        }
        JsonNode memosprite = node.get("memosprite");
        if (memosprite != null && !memosprite.isNull()) {
            if (!memosprite.isObject()) {
                throw new IllegalArgumentException("memosprite is not an object");
            }
            for (Map.Entry<String, String> mapping : MEMOSPRITE_SKILLS.entrySet()) {
                JsonNode value = memosprite.get(mapping.getKey());
                if (value != null) {
                    if (!value.isNumber()) {
                        throw new IllegalArgumentException("memosprite " + mapping.getKey() + " level is not a number");
                    }
                    levels.put(mapping.getValue(), value.asInt());
                }
            }
        }
        Loadouts.levelsOf(levels);
        JsonNode affinitive = node.get("affinitive_eidolons");
        boolean exRank = affinitive != null && !affinitive.isNull()
                && (!affinitive.isArray() || affinitive.size() > 0);
        if (exRank && !ExRanks.exists(cid)) {
            throw new IllegalArgumentException("character " + cid + " has an EX rank the engine does not offer");
        }
        new com.laosun.core.BattleSession.Loadout(cid, level, null, List.of(), exRank, eidolon);
        return new ArchivedCharacter(cid, level, eidolon, exRank, Map.copyOf(levels), weapon);
    }

    private static RelicRequest relic(JsonNode entry) {
        if (entry == null || !entry.isObject()) {
            throw new IllegalArgumentException("the relic entry is not an object");
        }
        String slotName = text(entry, "slot");
        RelicType slot = SLOTS.get(slotName);
        if (slot == null) {
            throw new IllegalArgumentException("unknown slot " + slotName);
        }
        String setText = text(entry, "set_id");
        if (setText == null) {
            throw new IllegalArgumentException("set_id is missing");
        }
        int setId;
        try {
            setId = Integer.parseInt(setText.trim());
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException("set_id is not an integer: " + setText);
        }
        int star = integer(entry, "rarity");
        int level = integer(entry, "level");

        AttributeType main = switch (slot) {
            case HEAD -> AttributeType.HEALTH;
            case HAND -> AttributeType.ATTACK;
            default -> {
                String stat = text(entry, "mainstat");
                AttributeType mapped = stat == null ? null : MAIN_STATS.get(stat);
                if (mapped == null) {
                    throw new IllegalArgumentException("unknown main stat " + stat);
                }
                yield mapped;
            }
        };
        Map<AttributeType, ?> mainTable = Constant.RELIC_MAIN_ATTRIBUTES.getAttributeByStar(star).get(slot);
        if (mainTable == null || !mainTable.containsKey(main)) {
            throw new IllegalArgumentException("main stat " + main + " is not valid for " + slot + " at "
                    + star + " stars");
        }

        JsonNode subNodes = entry.get("substats");
        if (subNodes == null || !subNodes.isArray()) {
            throw new IllegalArgumentException("substats is missing or not an array");
        }
        RelicSubAttribute.AttributeGroup subTable = Constant.RELIC_SUB_ATTRIBUTES.getAttributeGroupByStar(star);
        List<SubRequest> subs = new ArrayList<>(subNodes.size());
        Set<AttributeType> seen = EnumSet.noneOf(AttributeType.class);
        for (JsonNode subNode : subNodes) {
            String key = subNode == null ? null : text(subNode, "key");
            AttributeType type = key == null ? null : SUB_STATS.get(key);
            if (type == null) {
                throw new IllegalArgumentException("unknown sub stat " + key);
            }
            if (!seen.add(type)) {
                throw new IllegalArgumentException("sub stat " + type + " appears twice");
            }
            if (type == main) {
                throw new IllegalArgumentException("sub stat " + type + " repeats the main stat");
            }
            int count = integer(subNode, "count");
            double value = number(subNode, "value");
            RelicSubAttribute.Attribute table = subTable.getAttributeByName(type);
            double archived = type.isPercent ? value / 100.0 : value;
            double steps = (archived - table.base() * count) / table.bonus();
            long rounded = Math.round(steps);
            if (Math.abs(steps - rounded) > 1e-3) {
                throw new IllegalArgumentException(type + ": value " + archived + " is not " + count
                        + " rolls of the " + star + "-star sub-attribute table");
            }
            int promote = count - 1;
            int attribute = Math.toIntExact(rounded);
            double rebuilt = table.base() * (promote + 1) + table.bonus() * attribute;
            double tolerance = Math.max(1e-9, Math.abs(archived) * 2e-6);
            if (Math.abs(rebuilt - archived) > tolerance) {
                throw new IllegalArgumentException(type + ": rolled value " + archived + " does not round-trip");
            }
            subs.add(new SubRequest(type.name(), promote, attribute));
        }

        RelicRequest request = new RelicRequest(setId, slot.name(), star, level, main.name(), List.copyOf(subs));
        Loadouts.checkRelic(request, false);
        return request;
    }

    private static int integer(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        if (value == null || !value.isNumber()) {
            throw new IllegalArgumentException(field + " is missing or not a number");
        }
        return value.asInt();
    }

    private static double number(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        if (value == null || !value.isNumber()) {
            throw new IllegalArgumentException(field + " is missing or not a number");
        }
        return value.asDouble();
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() ? null : value.asString();
    }

    private static String requiredText(JsonNode node, String field) {
        String value = text(node, field);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " is missing");
        }
        return value;
    }

    private static String id(JsonNode node) {
        return node == null || !node.isObject() ? null : requiredText(node, "id");
    }

    private static String owner(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        String owner = value.asString();
        return owner == null || owner.isBlank() ? null : owner;
    }

    private static int parseInteger(String text, String field) {
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException(field + " is not an integer: " + text);
        }
    }
}

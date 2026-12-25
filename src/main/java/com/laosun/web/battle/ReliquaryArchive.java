package com.laosun.web.battle;

import com.laosun.aluminium.content.Constant;
import com.laosun.aluminium.enums.AttributeType;
import com.laosun.aluminium.enums.RelicType;
import com.laosun.aluminium.model.RelicSubAttribute;
import com.laosun.web.battle.Views.RelicRequest;
import com.laosun.web.battle.Views.SubRequest;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.EnumSet;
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
        JsonNode relics;
        if (archive.isArray()) {
            relics = archive;
        } else if (archive.isObject()) {
            String source = text(archive, "source");
            if (source != null && !source.isBlank() && !source.equals("reliquary_archiver")) {
                throw new IllegalArgumentException("unsupported archive source: " + source);
            }
            relics = archive.get("relics");
        } else {
            relics = null;
        }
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
}

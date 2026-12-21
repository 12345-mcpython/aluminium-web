package com.laosun.web.battle;

import com.laosun.aluminium.content.Constant;
import com.laosun.aluminium.data.RelicSets;
import com.laosun.aluminium.data.RelicTriggerTables;
import com.laosun.aluminium.enums.AttributeType;
import com.laosun.aluminium.enums.Path;
import com.laosun.aluminium.enums.RelicType;
import com.laosun.aluminium.equipment.Relic;
import com.laosun.aluminium.model.RelicMainAttribute;
import com.laosun.aluminium.model.RelicSet;
import com.laosun.aluminium.model.Translate;
import com.laosun.aluminium.model.WeaponData;
import com.laosun.web.battle.Views.EquipmentView;
import com.laosun.web.battle.Views.GrantView;
import com.laosun.web.battle.Views.SetCatalogView;
import com.laosun.web.battle.Views.SetEffectView;
import com.laosun.web.battle.Views.SetPartView;
import com.laosun.web.battle.Views.WeaponCatalogView;
import com.laosun.web.battle.Views.WeaponRankView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the equipment screen may offer, read from the engine's own tables.
 *
 * <p>Nothing here is a list written by hand: the light cones come from {@code Constant.WEAPONS}, the sets from
 * {@code RelicSets}, and the legal main attributes from the same table the relic builder checks against. A screen that
 * offered an attribute the builder would refuse would only push the refusal to the moment the player presses start.
 */
public final class EquipmentCatalog {

    private EquipmentCatalog() {
    }

    /**
     * The whole catalog.
     *
     * @return light cones, relic sets, slots, legal main attributes per star and slot, and the sub-attribute pool
     */
    public static EquipmentView build() {
        List<WeaponCatalogView> weapons = new ArrayList<>();
        for (Map.Entry<Integer, WeaponData> entry : Constant.WEAPONS.entrySet()) {
            WeaponData data = entry.getValue();
            if (data == null) {
                continue;
            }
            List<WeaponRankView> ranks = new ArrayList<>();
            for (WeaponData.SkillData row : data.weaponSkillData()) {
                ranks.add(new WeaponRankView(row.level(),
                        GameText.fill(chinese(data.skillDescription()), row.skillValue()),
                        weaponGrants(row)));
            }
            weapons.add(new WeaponCatalogView(entry.getKey(), english(data.name()), chinese(data.name()),
                    data.type(), data.rarity(), data.health(), data.attack(), data.defence(), ranks));
        }
        weapons.sort((left, right) -> {
            int byRarity = Integer.compare(right.rarity(), left.rarity());
            return byRarity != 0 ? byRarity : left.name().compareToIgnoreCase(right.name());
        });

        List<SetCatalogView> sets = new ArrayList<>();
        Map<String, String> slotNames = new LinkedHashMap<>();
        for (RelicSet set : RelicSets.table().values()) {
            List<SetPartView> parts = new ArrayList<>();
            for (RelicSet.Part part : set.parts()) {
                String slot = RelicType.fromSetPart(part.type()).name();
                parts.add(new SetPartView(slot, part.typeCn(), part.rarity(), part.maxLevel()));
                if (part.typeCn() != null && !part.typeCn().isBlank()) {
                    slotNames.putIfAbsent(slot, part.typeCn());
                }
            }
            List<SetEffectView> effects = new ArrayList<>();
            for (RelicSet.Effect effect : set.effects()) {
                effects.add(new SetEffectView(effect.require(),
                        GameText.fill(chinese(effect.desc()), effect.param()),
                        effect.hasAbility(),
                        unmodelledReason(set.setId(), effect.require()),
                        setGrants(effect)));
            }
            sets.add(new SetCatalogView(set.setId(), english(set.name()), chinese(set.name()), set.isPlanar(),
                    parts, effects));
        }
        sets.sort((left, right) -> left.name().compareToIgnoreCase(right.name()));

        List<String> slots = new ArrayList<>();
        for (RelicType slot : RelicType.values()) {
            slots.add(slot.name());
        }

        Map<Integer, Map<String, List<String>>> mainAttributes = new LinkedHashMap<>();
        for (int star = 2; star <= 5; star++) {
            Map<RelicType, Map<AttributeType, RelicMainAttribute.Attribute>> table =
                    Constant.RELIC_MAIN_ATTRIBUTES.getAttributeByStar(star);
            Map<String, List<String>> bySlot = new LinkedHashMap<>();
            for (RelicType slot : RelicType.values()) {
                Map<AttributeType, RelicMainAttribute.Attribute> available = table.get(slot);
                List<String> names = new ArrayList<>();
                if (available != null) {
                    for (AttributeType type : available.keySet()) {
                        names.add(type.name());
                    }
                }
                bySlot.put(slot.name(), names);
            }
            mainAttributes.put(star, bySlot);
        }

        List<String> subAttributes = new ArrayList<>();
        for (AttributeType type : Relic.SUB_ATTRIBUTE_LIST) {
            subAttributes.add(type.name());
        }

        Map<String, String> attributes = new LinkedHashMap<>();
        for (AttributeType type : AttributeType.values()) {
            attributes.put(type.name(), PlainText.attributeName(type));
        }

        // The engine's own Path table names the nine paths in Chinese, and `weapons.json` stores a light cone's
        // path in `type` using the very words `Path.fromMt` reads -- the same join `StageFactory` uses to pick a
        // cone for a path. So the label a screen shows is the engine's, not a second table written here.
        List<Map.Entry<String, String>> paths = new ArrayList<>();
        for (String name : Path.names()) {
            Path path = Path.fromNameOrNull(name);
            if (path != null && path != Path.OTHER) {
                paths.add(Map.entry(path.getMt(), name));
            }
        }
        java.text.Collator byName = java.text.Collator.getInstance(java.util.Locale.CHINA);
        paths.sort((left, right) -> byName.compare(left.getValue(), right.getValue()));
        Map<String, String> pathNames = new LinkedHashMap<>();
        paths.forEach(entry -> pathNames.put(entry.getKey(), entry.getValue()));

        return new EquipmentView(weapons, sets, slots, slotNames, mainAttributes, subAttributes, attributes,
                pathNames);
    }

    /**
     * One light cone's description at one rank, with that rank's numbers filled in.
     *
     * @param wid  the light cone
     * @param rank the superimposition rank
     * @return the readable description, or empty when the data has none
     */
    static String weaponDescription(int wid, int rank) {
        WeaponData data = Constant.WEAPONS.get(wid);
        if (data == null) {
            return "";
        }
        for (WeaponData.SkillData row : data.weaponSkillData()) {
            if (row.level() == rank) {
                return GameText.fill(chinese(data.skillDescription()), row.skillValue());
            }
        }
        return GameText.fill(chinese(data.skillDescription()), null);
    }

    /** What one rank of a light cone grants as attributes, exactly as {@code Weapon.build} reads the row. */
    private static List<GrantView> weaponGrants(WeaponData.SkillData row) {
        List<GrantView> grants = new ArrayList<>();
        for (WeaponData.SkillData.AbilityProperty property : row.abilityProperties()) {
            grants.add(grant(AttributeType.fromString(property.attribute()), property.value()));
        }
        return List.copyOf(grants);
    }

    /**
     * The engine's own reason when a set bonus is an ability its vocabulary cannot express, or null.
     *
     * <p>"This bonus does nothing" is a fact the screen may state, and the reason comes from the engine's registry
     * rather than from a judgement made here.
     *
     * @param setId   the set
     * @param require the piece count of the bonus
     * @return the reason, or null when the bonus is one the engine can express
     */
    static String unmodelledReason(int setId, int require) {
        for (RelicTriggerTables.Unmodelled gap : RelicTriggerTables.unmodelled()) {
            if (gap.setId() == setId && gap.require() == require) {
                return gap.reason();
            }
        }
        return null;
    }

    /** What a set bonus grants as attributes, resolved the way {@code RelicSuit} resolves it. */
    static List<GrantView> setGrants(RelicSet.Effect effect) {
        List<GrantView> grants = new ArrayList<>();
        for (RelicSet.Property property : effect.properties()) {
            grants.add(grant(AttributeType.fromGameProperty(property.type()), property.value()));
        }
        return List.copyOf(grants);
    }

    static GrantView grant(AttributeType type, double value) {
        return new GrantView(type.name(), PlainText.attributeName(type), value, type.isPercent());
    }

    private static String english(Translate text) {
        if (text == null) {
            return "";
        }
        return text.english() == null ? "" : text.english();
    }

    private static String chinese(Translate text) {
        if (text == null) {
            return "";
        }
        return text.chinese() == null ? "" : text.chinese();
    }
}

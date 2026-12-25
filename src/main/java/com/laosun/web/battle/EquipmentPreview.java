package com.laosun.web.battle;

import com.laosun.aluminium.content.Constant;
import com.laosun.aluminium.data.RelicSets;
import com.laosun.aluminium.entity.Character;
import com.laosun.aluminium.enums.AttributeType;
import com.laosun.aluminium.enums.RelicType;
import com.laosun.aluminium.equipment.Relic;
import com.laosun.aluminium.equipment.RelicSuit;
import com.laosun.aluminium.equipment.Weapon;
import com.laosun.aluminium.model.RelicSet;
import com.laosun.aluminium.model.Translate;
import com.laosun.aluminium.model.WeaponData;
import com.laosun.core.BattleSession;
import com.laosun.web.battle.Views.AffixView;
import com.laosun.web.battle.Views.EffectPreview;
import com.laosun.web.battle.Views.GrantView;
import com.laosun.web.battle.Views.LoadoutRequest;
import com.laosun.web.battle.Views.PreviewView;
import com.laosun.web.battle.Views.RelicPreview;
import com.laosun.web.battle.Views.RelicRequest;
import com.laosun.web.battle.Views.WeaponPreview;

import java.util.ArrayList;
import java.util.List;

/**
 * What a loadout comes to, built by the engine rather than recalculated here.
 *
 * <p>The character, its light cone and its relics are built by the same calls a battle uses
 * ({@link BattleSession#characterOf}), so a number shown on the equipment screen is the number the fight will
 * use. The alternative -- a second formula in this server, or in the page -- would be a copy that drifts the
 * first time the engine's maths changes.
 */
final class EquipmentPreview {

    private EquipmentPreview() {
    }

    /**
     * Builds one member and reads what it came to.
     *
     * @param request   who it is and its non-relic equipment
     * @param relicRequests the relics currently equipped on this character from the library
     * @param unbounded whether relics may break the game's own limits
     * @return the preview
     */
    static PreviewView of(LoadoutRequest request, List<RelicRequest> relicRequests, boolean unbounded) {
        BattleSession.Loadout member = Loadouts.of(request, relicRequests, unbounded);
        Character hero = BattleSession.characterOf(member, unbounded);

        List<RelicPreview> relics = new ArrayList<>();
        for (BattleSession.RelicSpec spec : member.relics()) {
            relics.add(relicPreview(spec, unbounded));
        }

        return new PreviewView(member.cid(), hero.getName(), member.level(), PlainText.stats(hero),
                weapon(member.weapon()), List.copyOf(relics), effects(member.relics(), unbounded));
    }

    /**
     * Builds one saved relic with the engine, independently of whether any character is wearing it. This is the
     * same single-piece construction the loadout preview uses, so an unequipped piece gets the same numbers as it
     * would once equipped.
     *
     * @param request   the relic's set, slot, star, level, main attribute and sub-attributes
     * @param unbounded whether relic main-attribute level caps are lifted
     * @return the engine's main and sub-attribute values
     */
    static RelicPreview previewRelic(RelicRequest request, boolean unbounded) {
        return relicPreview(Loadouts.relicSpec(request), unbounded);
    }

    private static RelicPreview relicPreview(BattleSession.RelicSpec spec, boolean unbounded) {
        Relic relic = BattleSession.relicOf(spec, RelicType.valueOf(spec.slot()), unbounded);
        List<AffixView> subs = new ArrayList<>();
        for (Relic.Attribute sub : relic.getSubAttributes()) {
            subs.add(affix(sub));
        }
        return new RelicPreview(spec.slot(), spec.setId(), spec.star(), spec.level(),
                affix(relic.getMainAttribute()), List.copyOf(subs));
    }

    private static WeaponPreview weapon(BattleSession.WeaponSpec spec) {
        if (spec == null) {
            return null;
        }
        Weapon built = BattleSession.weaponOf(spec);
        WeaponData data = Constant.WEAPONS.get(spec.wid());
        List<GrantView> grants = new ArrayList<>();
        for (Weapon.WeaponAttribute attribute : built.getWeaponAttribute()) {
            grants.add(EquipmentCatalog.grant(attribute.attribute(), attribute.value()));
        }
        return new WeaponPreview(spec.wid(), english(data.name()), chinese(data.name()),
                spec.level(), spec.promoted(), spec.rank(),
                built.getHealth(), built.getAttack(), built.getDefence(),
                EquipmentCatalog.weaponDescription(spec.wid(), spec.rank()), List.copyOf(grants));
    }

    /**
     * The set bonuses the worn pieces actually satisfy, counted by the engine's own {@code RelicSuit}.
     */
    private static List<EffectPreview> effects(List<BattleSession.RelicSpec> specs, boolean unbounded) {
        RelicSuit suit = BattleSession.suitOf(specs, unbounded);
        List<EffectPreview> effects = new ArrayList<>();
        if (suit == null) {
            return effects;
        }
        suit.piecesPerSet().forEach((setId, worn) -> {
            RelicSet set = RelicSets.require(setId);
            for (RelicSet.Effect effect : set.effects()) {
                if (worn < effect.require()) {
                    continue;
                }
                effects.add(new EffectPreview(setId, english(set.name()), chinese(set.name()), effect.require(),
                        GameText.fill(chinese(effect.desc()), effect.param()), effect.hasAbility(),
                        EquipmentCatalog.unmodelledReason(setId, effect.require()),
                        EquipmentCatalog.setGrants(effect)));
            }
        });
        effects.sort((left, right) -> left.setId() != right.setId()
                ? Integer.compare(left.setId(), right.setId())
                : Integer.compare(left.require(), right.require()));
        return List.copyOf(effects);
    }

    private static AffixView affix(Relic.Attribute attribute) {
        AttributeType type = attribute.type();
        return new AffixView(type.name(), PlainText.attributeName(type), attribute.value(), type.isPercent,
                attribute.promoteLevel());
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

package com.laosun.web.battle;

import com.laosun.aluminium.enums.RelicType;
import com.laosun.aluminium.enums.SkillType;
import com.laosun.core.BattleSession;
import com.laosun.web.battle.Views.RelicRequest;
import com.laosun.web.battle.Views.SubRequest;
import com.laosun.web.battle.Views.WeaponRequest;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The wire's loadouts, in the session's own shape.
 *
 * <p>One conversion, used by both the command that starts a battle and the preview that shows what a loadout
 * comes to: two conversions would be two readings of the same request, and a preview that disagreed with the
 * battle would be worse than no preview.
 */
final class Loadouts {

    /** How many times all sub-attributes of one relic may be promoted together. */
    static final int MAX_PROMOTE = 5;

    /** The highest level one sub-attribute may reach. */
    static final int MAX_SUB_LEVEL = 12;

    private Loadouts() {
    }

    /**
     * Converts one created character and the relics equipped on that exact copy into the session's own shape.
     */
    static BattleSession.Loadout of(StoredCharacter character, List<RelicRequest> relics, boolean unbounded) {
        WeaponRequest weapon = character.weapon();
        BattleSession.WeaponSpec spec = weapon == null ? null
                : new BattleSession.WeaponSpec(weapon.id(), weapon.level(), weapon.promoted(), weapon.rank());
        List<BattleSession.RelicSpec> pieces = new ArrayList<>();
        for (RelicRequest relic : relics == null ? List.<RelicRequest>of() : relics) {
            checkSubs(relic, unbounded);
            pieces.add(relicSpec(relic));
        }
        return new BattleSession.Loadout(character.cid(), character.level(), spec, pieces,
                character.exRank(), character.eidolonRank());
    }

    /** One wire relic in the session's own shape, without yet building it in the engine. */
    static BattleSession.RelicSpec relicSpec(RelicRequest relic) {
        if (relic == null) {
            throw new IllegalArgumentException("a relic is required");
        }
        List<BattleSession.SubSpec> subs = new ArrayList<>();
        if (relic.subs() != null) {
            for (SubRequest sub : relic.subs()) {
                subs.add(new BattleSession.SubSpec(sub.type(), sub.promoteLevel(), sub.attributeLevel()));
            }
        }
        return new BattleSession.RelicSpec(relic.setId(), relic.slot(), relic.star(), relic.level(),
                relic.main(), subs);
    }

    /**
     * Checks one relic through the same structures a loadout uses: the promotion and sub-level budget when the
     * limits are in force, and the engine's own builder for the set, slot, star, level, main and sub-attributes.
     */
    static void checkRelic(RelicRequest relic, boolean unbounded) {
        if (relic == null) {
            throw new IllegalArgumentException("a relic is required");
        }
        checkSubs(relic, unbounded);
        BattleSession.RelicSpec spec = relicSpec(relic);
        RelicType slot;
        try {
            slot = RelicType.valueOf(spec.slot());
        } catch (NullPointerException | IllegalArgumentException invalid) {
            throw new IllegalArgumentException("a relic slot must be HEAD, HAND, BODY, BOOT, BALL or LINE");
        }
        BattleSession.relicOf(spec, slot, unbounded);
    }

    /**
     * The game's own limits on a relic's sub-attributes, refused here so no screen can build a piece the game could
     * never roll. The five promotions are a budget for the whole relic, not a separate allowance for each line.
     * The engine's sub-attribute rule {@code level <= (promote + 1) * 2} (checked in
     * {@link BattleSession#relicOf}) still applies when these are lifted.
     */
    private static void checkSubs(RelicRequest relic, boolean unbounded) {
        if (unbounded || relic.subs() == null) {
            return;
        }
        int promotions = 0;
        for (SubRequest sub : relic.subs()) {
            if (sub.promoteLevel() > MAX_PROMOTE) {
                throw new IllegalArgumentException("sub attribute " + sub.type() + " can be promoted at most "
                        + MAX_PROMOTE + " times, not " + sub.promoteLevel());
            }
            if (sub.attributeLevel() > MAX_SUB_LEVEL) {
                throw new IllegalArgumentException("sub attribute " + sub.type() + " level must be 0-"
                        + MAX_SUB_LEVEL + ", not " + sub.attributeLevel());
            }
            promotions += sub.promoteLevel();
        }
        if (promotions > MAX_PROMOTE) {
            throw new IllegalArgumentException("a relic can be promoted at most " + MAX_PROMOTE
                    + " times across its sub attributes, not " + promotions);
        }
    }

    /** The wire's slot names, in the engine's own enum. */
    static Map<SkillType, Integer> levelsOf(Map<String, Integer> wire) {
        Map<SkillType, Integer> levels = new EnumMap<>(SkillType.class);
        if (wire != null) {
            wire.forEach((slot, level) -> levels.put(SkillType.valueOf(slot), level));
        }
        return levels;
    }
}

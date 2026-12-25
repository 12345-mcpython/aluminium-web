package com.laosun.web.battle;

import com.laosun.core.BattleSession;
import com.laosun.web.battle.Views.LoadoutRequest;
import com.laosun.web.battle.Views.RelicRequest;
import com.laosun.web.battle.Views.SubRequest;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * The five sub-attribute promotions are one budget for the whole relic, not five separate allowances for each line.
 * Separate relics keep separate budgets, and the unbounded setting still lifts the limit.
 */
public class RelicPromotionLimitTest {

    @Test
    public void fivePromotionsAreSharedByAllSubAttributesOfARelic() {
        BattleSession.Loadout loadout = Loadouts.of(
                member(relic("HEAD", sub("ATK", 3), sub("SPD", 2))), false);

        List<BattleSession.SubSpec> subs = loadout.relics().getFirst().subs();
        Assertions.assertEquals(3, subs.get(0).promoteLevel());
        Assertions.assertEquals(2, subs.get(1).promoteLevel());
    }

    @Test
    public void aRelicCannotSpendASixthPromotionAcrossItsSubAttributes() {
        IllegalArgumentException refused = Assertions.assertThrows(IllegalArgumentException.class,
                () -> Loadouts.of(member(relic("HEAD", sub("ATK", 3), sub("SPD", 3))), false));

        Assertions.assertTrue(refused.getMessage().contains("a relic can be promoted at most 5 times"),
                "the refusal names the per-relic promotion budget: " + refused.getMessage());
    }

    @Test
    public void separateRelicsKeepSeparateFivePromotionBudgets() {
        BattleSession.Loadout loadout = Loadouts.of(
                member(relic("HEAD", sub("ATK", 5)), relic("HAND", sub("ATK", 5))), false);

        Assertions.assertEquals(2, loadout.relics().size());
        Assertions.assertEquals(5, loadout.relics().get(0).subs().getFirst().promoteLevel());
        Assertions.assertEquals(5, loadout.relics().get(1).subs().getFirst().promoteLevel());
    }

    @Test
    public void unboundedRelicsLiftThePerRelicTotal() {
        BattleSession.Loadout loadout = Loadouts.of(
                member(relic("HEAD", sub("ATK", 6), sub("SPD", 6))), true);

        List<BattleSession.SubSpec> subs = loadout.relics().getFirst().subs();
        Assertions.assertEquals(6, subs.get(0).promoteLevel());
        Assertions.assertEquals(6, subs.get(1).promoteLevel());
    }

    private static LoadoutRequest member(RelicRequest... relics) {
        return new LoadoutRequest(1002, 80, null, List.of(relics), null, false);
    }

    private static RelicRequest relic(String slot, SubRequest... subs) {
        return new RelicRequest(0, slot, 5, 15, "HP", List.of(subs));
    }

    private static SubRequest sub(String type, int promoteLevel) {
        return new SubRequest(type, promoteLevel, 0);
    }
}

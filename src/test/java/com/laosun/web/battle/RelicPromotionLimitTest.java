package com.laosun.web.battle;

import com.laosun.web.battle.Views.AffixView;
import com.laosun.web.battle.Views.LoadoutRequest;
import com.laosun.web.battle.Views.PreviewView;
import com.laosun.web.battle.Views.RelicRequest;
import com.laosun.web.battle.Views.SubRequest;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

/**
 * The five sub-attribute promotions are one budget for the whole relic, not five separate allowances for each line.
 * Separate relics keep separate budgets, and the unbounded setting still lifts the limit. Every case enters through
 * the saved-relic library, the only route a relic can now take.
 */
public class RelicPromotionLimitTest {

    @Test
    public void fivePromotionsAreSharedByAllSubAttributesOfARelic() {
        BattleRuntime runtime = new BattleRuntime(new EventStream());
        try {
            int characterId = TestCharacters.createOne(runtime, 1204);
            runtime.party(List.of(characterId), List.of());
            runtime.addRelic(relic("HEAD", sub("CRIT_CHANCE", 3), sub("SPEED", 2)));
            runtime.equipRelic(1, characterId);

            PreviewView preview = runtime.preview(request(characterId));
            List<AffixView> subs = preview.relics().getFirst().subs();
            Assertions.assertEquals(3, subs.get(0).promoteLevel());
            Assertions.assertEquals(2, subs.get(1).promoteLevel());
        } finally {
            runtime.destroy();
        }
    }

    @Test
    public void aRelicCannotSpendASixthPromotionAcrossItsSubAttributes() {
        BattleRuntime runtime = new BattleRuntime(new EventStream());
        try {
            IllegalArgumentException refused = Assertions.assertThrows(IllegalArgumentException.class,
                    () -> runtime.addRelic(relic("HEAD", sub("CRIT_CHANCE", 3), sub("SPEED", 3))));

            Assertions.assertTrue(refused.getMessage().contains("a relic can be promoted at most 5 times"),
                    "the refusal names the per-relic promotion budget: " + refused.getMessage());
            Assertions.assertTrue(runtime.relics().isEmpty(), "the refused relic is not saved");
        } finally {
            runtime.destroy();
        }
    }

    @Test
    public void separateRelicsKeepSeparateFivePromotionBudgets() {
        BattleRuntime runtime = new BattleRuntime(new EventStream());
        try {
            int characterId = TestCharacters.createOne(runtime, 1204);
            runtime.party(List.of(characterId), List.of());
            runtime.addRelic(relic("HEAD", sub("CRIT_CHANCE", 5)));
            runtime.addRelic(relic("HAND", sub("SPEED", 5)));
            runtime.equipRelic(1, characterId);
            runtime.equipRelic(2, characterId);

            PreviewView preview = runtime.preview(request(characterId));
            Assertions.assertEquals(2, preview.relics().size());
            Assertions.assertEquals(5, preview.relics().get(0).subs().getFirst().promoteLevel());
            Assertions.assertEquals(5, preview.relics().get(1).subs().getFirst().promoteLevel());
        } finally {
            runtime.destroy();
        }
    }

    @Test
    public void unboundedRelicsLiftThePerRelicTotal() {
        BattleRuntime runtime = new BattleRuntime(new EventStream());
        try {
            int characterId = TestCharacters.createOne(runtime, 1204);
            runtime.party(List.of(characterId), List.of());
            runtime.settings(null, true);
            runtime.addRelic(relic("HEAD", sub("CRIT_CHANCE", 6), sub("SPEED", 6)));
            runtime.equipRelic(1, characterId);

            List<AffixView> subs = runtime.preview(request(characterId)).relics().getFirst().subs();
            Assertions.assertEquals(6, subs.get(0).promoteLevel());
            Assertions.assertEquals(6, subs.get(1).promoteLevel());
        } finally {
            runtime.destroy();
        }
    }

    private static RelicRequest relic(String slot, SubRequest... subs) {
        return new RelicRequest(101, slot, 5, 15, slot.equals("HEAD") ? "HEALTH" : "ATTACK",
                List.of(subs));
    }

    private static LoadoutRequest request(int characterId) {
        return new LoadoutRequest(characterId, 80, null, Map.of(), false, 0);
    }

    private static SubRequest sub(String type, int promoteLevel) {
        return new SubRequest(type, promoteLevel, 0);
    }
}

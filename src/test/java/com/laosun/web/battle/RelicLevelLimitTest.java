package com.laosun.web.battle;

import com.laosun.web.battle.Views.PreviewView;
import com.laosun.web.battle.Views.RelicRequest;
import com.laosun.web.battle.Views.Snapshot;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

/**
 * The unbounded switch lifts a relic's main-attribute level in both the preview and the battle armed from library
 * equipment.
 */
public class RelicLevelLimitTest {

    private static final StoredCharacter BARE =
            new StoredCharacter(1, 1204, 80, null, Map.of(), false, 0, false);

    @Test
    public void thePreviewAcceptsAnOverlevelledMainAttributeOnlyWhenUnbounded() {
        RelicRequest raised = relic(16);
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> EquipmentPreview.of(BARE, List.of(raised), false),
                "the default preview still enforces the relic's level cap");

        PreviewView high = EquipmentPreview.of(BARE, List.of(raised), true);
        PreviewView capped = EquipmentPreview.of(BARE, List.of(relic(15)), true);

        Assertions.assertEquals(16, high.relics().getFirst().level());
        Assertions.assertTrue(high.relics().getFirst().main().value() > capped.relics().getFirst().main().value(),
                "the preview's main attribute value follows the raised relic level");
    }

    @Test
    public void theUnboundedPreviewHasNoArbitraryLevelCap() {
        PreviewView raised = EquipmentPreview.of(BARE, List.of(relic(9_999_999)), true);

        Assertions.assertEquals(9_999_999, raised.relics().getFirst().level(),
                "lifting the cap leaves no smaller ceiling such as ninety-nine");
    }

    @Test
    public void theUnboundedSettingReachesTheBattleBuiltFromAnOverlevelledLibraryRelic() {
        BattleRuntime runtime = new BattleRuntime(new EventStream());
        try {
            runtime.open();
            int characterId = TestCharacters.createOne(runtime, 1204);
            runtime.party(List.of(characterId), List.of());
            runtime.settings(null, true);
            runtime.addRelic(relic(16));
            runtime.equipRelic(1, characterId);

            Views.Snapshot started = runtime.start();

            Assertions.assertEquals("RUNNING", started.phase());
            Assertions.assertEquals(List.of(1), started.loadouts().getFirst().relicIds());
            Assertions.assertEquals(16, started.relicLibrary().getFirst().level(),
                    "the started battle keeps the raised main-attribute level from its backpack item");
        } finally {
            runtime.destroy();
        }
    }

    @Test
    public void aBoundedBattleStillRefusesAnOverlevelledRelic() {
        BattleRuntime runtime = new BattleRuntime(new EventStream());
        try {
            runtime.open();
            int characterId = TestCharacters.createOne(runtime, 1204);
            runtime.party(List.of(characterId), List.of());
            runtime.settings(null, true);
            runtime.addRelic(relic(16));
            runtime.equipRelic(1, characterId);
            runtime.settings(null, false);

            IllegalArgumentException refused = Assertions.assertThrows(IllegalArgumentException.class,
                    runtime::start);
            Assertions.assertTrue(refused.getMessage().contains("a relic level must be 0-15"),
                    "the default setting refuses the level when the battle is built: " + refused.getMessage());
        } finally {
            runtime.destroy();
        }
    }

    private static RelicRequest relic(int relicLevel) {
        return new RelicRequest(101, "HEAD", 5, relicLevel, "HEALTH", List.of());
    }
}

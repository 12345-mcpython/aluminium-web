package com.laosun.web.battle;

import com.laosun.web.battle.Views.LoadoutRequest;
import com.laosun.web.battle.Views.RelicPreview;
import com.laosun.web.battle.Views.RelicRequest;
import com.laosun.web.battle.Views.Snapshot;
import com.laosun.web.battle.Views.SubRequest;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * A saved relic can be previewed through the engine on its own, without being equipped, writing the save, or
 * touching the fight on screen.
 */
public class RelicLibraryPreviewTest {

    private static final LoadoutRequest BARE = new LoadoutRequest(1204, 80, null, Map.of(), false, 0);
    private static final RelicRequest HEAD = new RelicRequest(101, "HEAD", 5, 15, "HEALTH",
            List.of(new SubRequest("CRIT_CHANCE", 1, 4)));
    private static final RelicRequest HAND = new RelicRequest(101, "HAND", 5, 14, "ATTACK", List.of());
    private static final RelicRequest BODY = new RelicRequest(101, "BODY", 5, 1, "HEALTH_PERCENT", List.of());

    @Test
    public void anUnequippedOrOtherwornRelicGetsTheSameEngineNumbersAsTheLoadoutPreview(@TempDir Path directory)
            throws Exception {
        Path file = directory.resolve("web-state.json");
        BattleRuntime runtime = new BattleRuntime(new EventStream(), new BattleStateStore(file));
        try {
            runtime.party(List.of(1204, 1002), List.of());
            runtime.addRelic(HEAD);
            runtime.addRelic(HAND);
            runtime.addRelic(BODY);
            runtime.equipRelic(1, 1204);
            runtime.equipRelic(2, 1002);
            Snapshot before = runtime.state();
            String savedBefore = Files.readString(file);

            RelicPreview wornBySelf = runtime.relicPreview(1);
            RelicPreview wornByOther = runtime.relicPreview(2);
            RelicPreview unequipped = runtime.relicPreview(3);

            Assertions.assertEquals(EquipmentPreview.of(BARE, List.of(HEAD), false).relics().getFirst(),
                    wornBySelf);
            Assertions.assertEquals(EquipmentPreview.of(BARE, List.of(HAND), false).relics().getFirst(),
                    wornByOther);
            Assertions.assertEquals(EquipmentPreview.of(BARE, List.of(BODY), false).relics().getFirst(),
                    unequipped);
            Assertions.assertTrue(wornBySelf.main().value() > 0, "the engine produced the main-attribute value");
            Assertions.assertTrue(wornBySelf.subs().getFirst().value() > 0,
                    "the engine produced the sub-attribute value");
            Assertions.assertTrue(unequipped.subs().isEmpty());

            Assertions.assertEquals(before, runtime.state(),
                    "previewing pieces changes neither the library nor any loadout");
            Assertions.assertEquals(savedBefore, Files.readString(file), "previewing writes no save");
        } finally {
            runtime.destroy();
        }
    }

    @Test
    public void theCurrentUnboundedSettingAppliesToTheSinglePiecePreview() {
        BattleRuntime runtime = new BattleRuntime(new EventStream());
        try {
            RelicRequest overLevelled = new RelicRequest(101, "HEAD", 5, 16, "HEALTH", List.of());
            runtime.settings(null, true);
            runtime.addRelic(overLevelled);

            RelicPreview raised = runtime.relicPreview(1);
            Assertions.assertEquals(EquipmentPreview.of(BARE, List.of(overLevelled), true).relics().getFirst(),
                    raised);
            Assertions.assertEquals(16, raised.level());

            runtime.settings(null, false);
            IllegalArgumentException refused = Assertions.assertThrows(IllegalArgumentException.class,
                    () -> runtime.relicPreview(1));
            Assertions.assertTrue(refused.getMessage().contains("a relic level must be 0-15"),
                    "with the switch off the same single-piece build enforces the cap: " + refused.getMessage());
        } finally {
            runtime.destroy();
        }
    }

    @Test
    public void previewingDuringABattleDoesNotTouchTheBattle(@TempDir Path directory) throws Exception {
        Path file = directory.resolve("web-state.json");
        BattleRuntime runtime = new BattleRuntime(new EventStream(), new BattleStateStore(file));
        try {
            runtime.party(List.of(1204), List.of());
            runtime.addRelic(HEAD);
            runtime.equipRelic(1, 1204);
            runtime.open();
            runtime.start();
            Snapshot before = runtime.state();
            String savedBefore = Files.readString(file);

            RelicPreview preview = runtime.relicPreview(1);

            Assertions.assertTrue(preview.main().value() > 0);
            Assertions.assertEquals("RUNNING", runtime.state().phase());
            Assertions.assertEquals(before, runtime.state(), "the running battle is unchanged");
            Assertions.assertEquals(savedBefore, Files.readString(file), "the save is unchanged");
        } finally {
            runtime.destroy();
        }
    }

    @Test
    public void aMissingSavedRelicCannotBePreviewed() {
        BattleRuntime runtime = new BattleRuntime(new EventStream());
        try {
            IllegalArgumentException refused = Assertions.assertThrows(IllegalArgumentException.class,
                    () -> runtime.relicPreview(999));
            Assertions.assertTrue(refused.getMessage().contains("no such saved relic: 999"));
        } finally {
            runtime.destroy();
        }
    }
}

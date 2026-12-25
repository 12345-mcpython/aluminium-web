package com.laosun.web.battle;

import com.laosun.core.BattleSession;
import com.laosun.web.battle.Views.LoadoutRequest;
import com.laosun.web.battle.Views.RelicRequest;
import com.laosun.web.battle.Views.SubRequest;
import com.laosun.web.battle.Views.WeaponRequest;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * The configuration for the next battle is written when it changes and rebuilt by a fresh runtime.
 */
public class BattleStatePersistenceTest {

    @Test
    public void everyNextBattleSettingSurvivesARestart(@TempDir Path directory) {
        Path file = directory.resolve("web-state.json");
        BattleStateStore store = new BattleStateStore(file);
        int stageId = EndgameCatalog.view().modes().stream()
                .flatMap(mode -> mode.seasons().stream())
                .flatMap(season -> season.entries().stream())
                .flatMap(entry -> entry.nodes().stream())
                .findFirst()
                .orElseThrow();
        int enemyLevel = BattleSession.enemyLevels().getLast();

        BattleRuntime first = new BattleRuntime(new EventStream(), store);
        Views.Snapshot expected;
        try {
            first.open();
            first.party(List.of(1204, 1002), List.of(1204, 1002));
            first.settings(enemyLevel, true);
            first.addRelic(new RelicRequest(101, "HEAD", 5, 16, "HEALTH",
                    List.of(new SubRequest("CRIT_CHANCE", 1, 4))));
            first.equipRelic(1, 1204);
            first.loadouts(List.of(
                    new LoadoutRequest(1204, 80, new WeaponRequest(20000, 70, true, 2),
                            Map.of("COMMON", 2), true, 4),
                    new LoadoutRequest(1002, 80, null, Map.of("COMMON", 3), false, 0)));
            first.levels(Map.of(1204, Map.of("SKILL", 2)));
            first.technique(1204);
            first.entrant(1002, "MAP_ATTACK");
            first.stage(stageId);
            expected = first.close();
            Assertions.assertTrue(Files.isRegularFile(file), "changing a setting writes the file");
        } finally {
            first.destroy();
        }

        BattleRuntime second = new BattleRuntime(new EventStream(), store);
        try {
            Views.Snapshot restored = second.state();
            Assertions.assertEquals(expected, restored);
            Assertions.assertEquals(List.of(1204, 1002), restored.partyIds());
            Assertions.assertEquals(enemyLevel, restored.enemyLevel());
            Assertions.assertEquals(stageId, restored.stageId());
            Assertions.assertTrue(restored.unboundedRelics());
            Assertions.assertEquals(1002, restored.entrant());
            Assertions.assertEquals("MAP_ATTACK", restored.entryMethod());
            Assertions.assertFalse(restored.techniques().stream()
                    .filter(technique -> technique.cid() == 1204)
                    .findFirst().orElseThrow().on());
            Assertions.assertTrue(restored.loadouts().getFirst().exRank());
            Assertions.assertEquals(4, restored.loadouts().getFirst().eidolonRank());
            Assertions.assertEquals(List.of(1), restored.loadouts().getFirst().relicIds());
            Assertions.assertEquals(16, restored.relicLibrary().getFirst().level());
            Assertions.assertEquals(1204, restored.relicLibrary().getFirst().equippedBy());
            Assertions.assertTrue(restored.loadouts().getLast().relicIds().isEmpty());
            Assertions.assertEquals(20000, restored.loadouts().getFirst().weaponId());
            Assertions.assertEquals(2, restored.loadouts().getFirst().weaponRank());
            Assertions.assertEquals(Map.of("SKILL", 2), restored.loadouts().getFirst().skillLevels());
            Assertions.assertEquals(Map.of("COMMON", 3), restored.loadouts().getLast().skillLevels());

            second.open();
            Views.Snapshot started = second.start();
            Assertions.assertEquals("RUNNING", started.phase(), "the restored settings can build the next battle");
            Assertions.assertEquals(stageId, started.stageId());
            Assertions.assertEquals(enemyLevel, started.enemyLevel());
            Assertions.assertEquals("MAP_ATTACK", started.entryMethod());
        } finally {
            second.destroy();
        }
    }

    @Test
    public void aBrokenFileFallsBackToTheDemoAndIsReplacedByTheNextChange(@TempDir Path directory)
            throws Exception {
        Path file = directory.resolve("web-state.json");
        Files.writeString(file, "{ not json");
        BattleStateStore store = new BattleStateStore(file);

        BattleRuntime broken = new BattleRuntime(new EventStream(), store);
        try {
            Views.Snapshot demo = broken.open();
            Assertions.assertFalse(demo.partyIds().isEmpty(), "a broken file does not stop the server from starting");
            Assertions.assertTrue(demo.partyIds().stream().anyMatch(cid -> cid != 1204));
        } finally {
            broken.destroy();
        }

        BattleRuntime changed = new BattleRuntime(new EventStream(), store);
        try {
            changed.party(List.of(1204), List.of());
        } finally {
            changed.destroy();
        }

        BattleRuntime next = new BattleRuntime(new EventStream(), store);
        try {
            Assertions.assertEquals(List.of(1204), next.state().partyIds(),
                    "a successful change writes a fresh valid file over the broken one");
        } finally {
            next.destroy();
        }
    }

    @Test
    public void anOldSavedShapeIsNotLoaded(@TempDir Path directory)
            throws Exception {
        Path file = directory.resolve("web-state.json");
        Files.writeString(file, """
                {"version":1,"loadouts":[{"cid":1204,"level":80,"weapon":null,
                "skillLevels":{},"exRank":true,"eidolonRank":0}],"techniques":[],
                "entrant":null,"entryMethod":"TECHNIQUE","enemyLevel":90,"stageId":null,
                "unboundedRelics":false,"relicLibrary":[],"nextRelicId":1}
                """);
        BattleRuntime runtime = new BattleRuntime(new EventStream(), new BattleStateStore(file));
        try {
            Views.Snapshot restored = runtime.state();
            Assertions.assertNotEquals(List.of(1204), restored.partyIds(),
                    "the previous saved shape is not migrated or loaded");
            Assertions.assertTrue(restored.relicLibrary().isEmpty(),
                    "the rejected file cannot bring its old presets into the library");
            Assertions.assertTrue(restored.loadouts().stream()
                    .allMatch(member -> member.relicIds().isEmpty()));
        } finally {
            runtime.destroy();
        }
    }
}

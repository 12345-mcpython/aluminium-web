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
        int a = -1;
        int b = -1;
        try {
            first.open();
            List<Integer> ids = TestCharacters.create(first, 1204, 1002);
            a = ids.get(0);
            b = ids.get(1);
            first.party(ids, ids);
            first.settings(enemyLevel, true);
            first.addRelic(new RelicRequest(101, "HEAD", 5, 16, "HEALTH",
                    List.of(new SubRequest("CRIT_CHANCE", 1, 4))));
            first.equipRelic(1, a);
            first.loadouts(List.of(
                    new LoadoutRequest(a, 80, new WeaponRequest(20000, 70, true, 2),
                            Map.of("COMMON", 2), true, 4),
                    new LoadoutRequest(b, 80, null, Map.of("COMMON", 3), false, 0)));
            first.levels(Map.of(a, Map.of("SKILL", 2)));
            first.technique(a);
            first.entrant(b, "MAP_ATTACK");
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
            Assertions.assertEquals(List.of(a, b), restored.partyIds());
            Assertions.assertEquals(enemyLevel, restored.enemyLevel());
            Assertions.assertEquals(stageId, restored.stageId());
            Assertions.assertTrue(restored.unboundedRelics());
            Assertions.assertEquals(b, restored.entrant());
            Assertions.assertEquals("MAP_ATTACK", restored.entryMethod());
            Assertions.assertFalse(restored.techniques().stream()
                    .filter(technique -> technique.cid() == 1204)
                    .findFirst().orElseThrow().on());
            Assertions.assertTrue(restored.loadouts().getFirst().exRank());
            Assertions.assertEquals(4, restored.loadouts().getFirst().eidolonRank());
            Assertions.assertEquals(List.of(1), restored.loadouts().getFirst().relicIds());
            Assertions.assertEquals(16, restored.relicLibrary().getFirst().level());
            Assertions.assertEquals(a, restored.relicLibrary().getFirst().equippedBy());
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
        int chosen = -1;
        try {
            chosen = TestCharacters.createOne(changed, 1204);
            changed.party(List.of(chosen), List.of());
        } finally {
            changed.destroy();
        }

        BattleRuntime next = new BattleRuntime(new EventStream(), store);
        try {
            Assertions.assertEquals(List.of(chosen), next.state().partyIds(),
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

    @Test
    public void thePreviousCidKeyedPartyShapeIsNotLoaded(@TempDir Path directory) throws Exception {
        Path file = directory.resolve("web-state.json");
        Files.writeString(file, """
                {"version":2,"loadouts":[{"cid":1204,"level":80,"weapon":null,
                "skillLevels":{},"exRank":true,"eidolonRank":0}],"techniques":[1204],
                "entrant":1204,"entryMethod":"TECHNIQUE","enemyLevel":90,"stageId":null,
                "unboundedRelics":false,"relicLibrary":[],"nextRelicId":1}
                """);
        BattleRuntime runtime = new BattleRuntime(new EventStream(), new BattleStateStore(file));
        try {
            Views.Snapshot restored = runtime.state();
            Assertions.assertTrue(restored.characters().stream().noneMatch(copy -> copy.cid() == 1204),
                    "the previous cid-keyed save is not migrated into character copies");
            Assertions.assertNotEquals(List.of(1204), restored.partyIds());
        } finally {
            runtime.destroy();
        }
    }
}

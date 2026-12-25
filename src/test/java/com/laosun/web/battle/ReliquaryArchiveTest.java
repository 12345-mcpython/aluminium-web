package com.laosun.web.battle;

import com.laosun.web.battle.Views.RelicLibraryItemView;
import com.laosun.web.battle.Views.RelicRequest;
import com.laosun.web.battle.Views.Snapshot;
import com.laosun.web.battle.Views.SubRequest;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

/** Reliquary-archiver exports convert into library pieces and can replace or append to the existing library. */
public class ReliquaryArchiveTest {

    private static final String ARCHIVE = """
            {
              "source": "reliquary_archiver",
              "relics": [
                {
                  "set_id": "302", "slot": "Link Rope", "rarity": 5, "level": 15,
                  "mainstat": "Energy Regeneration Rate", "location": "",
                  "substats": [
                    {"key": "HP_", "value": 6.9120007, "count": 2},
                    {"key": "ATK_", "value": 7.344001, "count": 2},
                    {"key": "Effect Hit Rate_", "value": 4.32, "count": 1},
                    {"key": "Effect RES_", "value": 11.6640005, "count": 3}
                  ]
                },
                {
                  "set_id": "114", "slot": "Hands", "rarity": 5, "level": 15,
                  "mainstat": "ATK", "location": "1306",
                  "substats": [
                    {"key": "DEF", "value": 38.10379, "count": 2},
                    {"key": "SPD", "value": 8.9, "count": 4},
                    {"key": "CRIT DMG_", "value": 5.184, "count": 1},
                    {"key": "Effect Hit Rate_", "value": 3.8880002, "count": 1}
                  ]
                }
              ]
            }
            """;

    private static final RelicRequest EXISTING = new RelicRequest(101, "HEAD", 5, 15, "HEALTH", List.of());

    @Test
    public void archivedMainAndSubStatsAreConvertedToTheEngineFields() {
        List<RelicRequest> converted = archive(ARCHIVE);

        Assertions.assertEquals(2, converted.size());
        RelicRequest rope = converted.getFirst();
        Assertions.assertEquals(302, rope.setId());
        Assertions.assertEquals("LINE", rope.slot());
        Assertions.assertEquals("ENERGY_REGENERATION_RATE", rope.main());
        Assertions.assertEquals(5, rope.star());
        Assertions.assertEquals(15, rope.level());
        Assertions.assertEquals(List.of(
                new SubRequest("HEALTH_PERCENT", 1, 0),
                new SubRequest("ATTACK_PERCENT", 1, 1),
                new SubRequest("EFFECT_HIT_RATE", 0,2),
                new SubRequest("EFFECT_RESISTANCE", 2, 3)), rope.subs());

        RelicRequest hands = converted.getLast();
        Assertions.assertEquals("HAND", hands.slot());
        Assertions.assertEquals("ATTACK", hands.main(), "the archiver's ATK label is the engine's flat attack here");
        Assertions.assertEquals(List.of(
                new SubRequest("DEFENCE", 1, 2),
                new SubRequest("SPEED", 3, 3),
                new SubRequest("CRIT_ATTACK", 0, 0),
                new SubRequest("EFFECT_HIT_RATE", 0, 1)), hands.subs());
    }

    @Test
    public void appendKeepsExistingEquipmentAndAddsAnotherCopyEachTime() {
        BattleRuntime runtime = new BattleRuntime(new EventStream());
        try {
            int characterId = TestCharacters.createOne(runtime, 1204);
            runtime.addRelic(EXISTING);
            runtime.equipRelic(1, characterId);
            List<RelicRequest> converted = archive(ARCHIVE);

            Snapshot first = runtime.importRelics(converted, "append");
            Assertions.assertEquals(List.of(1, 2, 3), first.relicLibrary().stream()
                    .map(RelicLibraryItemView::id).toList());
            Assertions.assertEquals(characterId, first.relicLibrary().getFirst().equippedBy(),
                    "an append leaves the existing piece and its wearer alone");
            Assertions.assertNull(first.relicLibrary().get(1).equippedBy());
            Assertions.assertNull(first.relicLibrary().getLast().equippedBy());
            Assertions.assertEquals(101, first.relicLibrary().getFirst().setId());

            Snapshot second = runtime.importRelics(converted, "append");
            Assertions.assertEquals(List.of(1, 2, 3, 4, 5), second.relicLibrary().stream()
                    .map(RelicLibraryItemView::id).toList());
            Assertions.assertEquals(List.of(1, 2, 3), runtime.state().relicLibrary().stream()
                    .map(RelicLibraryItemView::id).limit(3).toList());
            Assertions.assertEquals(302, second.relicLibrary().get(3).setId(),
                    "a repeated append keeps a fresh coexisting copy of the first archived relic");
            Assertions.assertEquals(114, second.relicLibrary().get(4).setId());
        } finally {
            runtime.destroy();
        }
    }

    @Test
    public void overwriteReplacesTheWholeLibraryAndReleasesItsPreviousEquipment() {
        BattleRuntime runtime = new BattleRuntime(new EventStream());
        try {
            int characterId = TestCharacters.createOne(runtime, 1204);
            runtime.addRelic(EXISTING);
            runtime.equipRelic(1, characterId);

            Snapshot overwritten = runtime.importRelics(archive(ARCHIVE), "overwrite");
            Assertions.assertEquals(List.of(2, 3), overwritten.relicLibrary().stream()
                    .map(RelicLibraryItemView::id).toList());
            Assertions.assertTrue(overwritten.relicLibrary().stream().allMatch(item -> item.equippedBy() == null));
            Assertions.assertTrue(TestCharacters.byId(overwritten, characterId).relicIds().isEmpty(),
                    "the overwritten library no longer equips its removed piece");

            Assertions.assertThrows(IllegalArgumentException.class,
                    () -> runtime.importRelics(archive(ARCHIVE), "merge"));
            Assertions.assertEquals(List.of(2, 3), runtime.state().relicLibrary().stream()
                    .map(RelicLibraryItemView::id).toList(), "an unknown mode changes nothing");
        } finally {
            runtime.destroy();
        }
    }

    @Test
    public void malformedArchiveValuesAreRefusedWithTheirRelicIndex() {
        JsonMapper mapper = JsonMapper.builder().build();
        JsonNode badMain = mapper.readTree(ARCHIVE.replace("Energy Regeneration Rate", "Imaginary Main"));
        IllegalArgumentException refused = Assertions.assertThrows(IllegalArgumentException.class,
                () -> ReliquaryArchive.relics(badMain));
        Assertions.assertTrue(refused.getMessage().startsWith("relics[0]:"), refused.getMessage());
        Assertions.assertTrue(refused.getMessage().contains("unknown main stat"), refused.getMessage());

        Assertions.assertThrows(IllegalArgumentException.class,
                () -> ReliquaryArchive.relics(mapper.readTree("{\"source\":\"other\"}")));
    }

    private static List<RelicRequest> archive(String json) {
        try {
            JsonNode root = JsonMapper.builder().build().readTree(json);
            return ReliquaryArchive.relics(root);
        } catch (RuntimeException invalid) {
            throw invalid;
        }
    }
}

package com.laosun.web.battle;

import com.laosun.web.battle.Views.RelicLibraryItemView;
import com.laosun.web.battle.Views.RelicRequest;
import com.laosun.web.battle.Views.LoadoutRequest;
import com.laosun.web.battle.Views.Snapshot;
import com.laosun.web.battle.Views.SubRequest;
import com.laosun.web.battle.Views.WeaponRequest;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

/** Reliquary-archiver exports convert into library pieces and can replace or append to the existing library. */
public class ReliquaryArchiveTest {

    private static final String ARCHIVE = """
            {
              "source": "reliquary_archiver",
              "characters": [
                {
                  "id": "1002", "level": 70, "eidolon": 6,
                  "skills": {"basic": 3, "skill": 4, "ult": 5, "talent": 4}
                },
                {
                  "id": "1204", "level": 60, "eidolon": 0,
                  "skills": {"basic": 1, "skill": 1, "ult": 1, "talent": 1},
                  "affinitive_eidolons": [120401]
                },
                {
                  "id": "1306", "level": 80, "eidolon": 2,
                  "skills": {"basic": 4, "skill": 8, "ult": 8, "talent": 8}
                }
              ],
              "light_cones": [
                {
                  "id": "21003", "level": 60, "ascension": 5,
                  "superimposition": 2, "location": "1002"
                }
              ],
              "relics": [
                {
                  "set_id": "302", "slot": "Link Rope", "rarity": 5, "level": 15,
                  "mainstat": "Energy Regeneration Rate", "location": "1204",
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
    public void appendAddsArchivedCharactersWithTheirOwnLightConesSkillsAndWornRelics() {
        BattleRuntime runtime = new BattleRuntime(new EventStream());
        try {
            int oldCharacter = TestCharacters.createOne(runtime, 1003);
            runtime.party(List.of(oldCharacter), List.of());
            runtime.addRelic(EXISTING);
            runtime.equipRelic(1, oldCharacter);

            Snapshot imported = runtime.importAccount(account(ARCHIVE), "append");
            Assertions.assertEquals(7, imported.characters().size(), "the three default copies plus three imported");
            Assertions.assertEquals(List.of(oldCharacter), imported.partyIds(), "append leaves the party unchanged");
            Assertions.assertEquals(oldCharacter, imported.relicLibrary().getFirst().equippedBy());
            Assertions.assertEquals(List.of(1, 2, 3), imported.relicLibrary().stream()
                    .map(RelicLibraryItemView::id).toList());

            Views.CharacterView danHeng = imported.characters().stream()
                    .filter(copy -> copy.cid() == 1002).findFirst().orElseThrow();
            Assertions.assertTrue(danHeng.id() > 3);
            Assertions.assertFalse(danHeng.inParty());
            Assertions.assertEquals("Hunt", danHeng.path());
            Assertions.assertEquals(70, danHeng.level());
            Assertions.assertEquals(6, danHeng.eidolonRank());
            Assertions.assertEquals(Map.of("COMMON", 3, "SKILL", 4, "ULTRA", 5, "TALENT", 4),
                    danHeng.skillLevels());
            Assertions.assertEquals(21003, danHeng.weaponId());
            Assertions.assertEquals(60, danHeng.weaponLevel());
            Assertions.assertTrue(danHeng.weaponPromoted());
            Assertions.assertEquals(2, danHeng.weaponRank());
            Assertions.assertTrue(danHeng.relicIds().isEmpty());

            Views.CharacterView jingYuan = imported.characters().stream()
                    .filter(copy -> copy.cid() == 1204).findFirst().orElseThrow();
            Assertions.assertEquals(60, jingYuan.level());
            Assertions.assertEquals("Erudition", jingYuan.path());
            Assertions.assertTrue(jingYuan.exRank(), "the archived affinitive Eidolon becomes the EX-rank switch");
            Assertions.assertEquals(List.of(2), jingYuan.relicIds());
            Assertions.assertEquals(jingYuan.id(), imported.relicLibrary().get(1).equippedBy());

            Views.CharacterView silverWolf = imported.characters().stream()
                    .filter(copy -> copy.cid() == 1306).findFirst().orElseThrow();
            Assertions.assertEquals(2, silverWolf.eidolonRank());
            Assertions.assertEquals("Harmony", silverWolf.path());
            Assertions.assertEquals(Map.of("COMMON", 4, "SKILL", 8, "ULTRA", 8, "TALENT", 8),
                    silverWolf.skillLevels());
            Assertions.assertEquals(List.of(3), silverWolf.relicIds());
            Assertions.assertEquals(silverWolf.id(), imported.relicLibrary().get(2).equippedBy());

            Views.PreviewView built = runtime.preview(requestOf(jingYuan));
            Assertions.assertTrue(built.relics().size() == 1);
            Assertions.assertEquals("ENERGY_REGENERATION_RATE", built.relics().getFirst().main().attribute());
            Views.PreviewView cone = runtime.preview(requestOf(danHeng));
            Assertions.assertEquals(21003, cone.weapon().id(), "the imported light cone is part of the built character");
        } finally {
            runtime.destroy();
        }
    }

    @Test
    public void overwriteReplacesTheRosterAndMapsThePreviousPartyToImportedCopies() {
        BattleRuntime runtime = new BattleRuntime(new EventStream());
        try {
            int oldJingYuan = TestCharacters.createOne(runtime, 1204);
            runtime.party(List.of(oldJingYuan), List.of());
            runtime.addRelic(EXISTING);
            runtime.equipRelic(1, oldJingYuan);

            Snapshot overwritten = runtime.importAccount(account(ARCHIVE), "overwrite");
            Assertions.assertEquals(List.of(1002, 1204, 1306), overwritten.characters().stream()
                    .map(Views.CharacterView::cid).toList());
            Assertions.assertEquals(3, overwritten.characters().size());
            Views.CharacterView importedJingYuan = overwritten.characters().stream()
                    .filter(copy -> copy.cid() == 1204).findFirst().orElseThrow();
            Assertions.assertNotEquals(oldJingYuan, importedJingYuan.id(),
                    "the overwritten roster has fresh copy ids and never reuses the deleted ones");
            Assertions.assertEquals(List.of(importedJingYuan.id()), overwritten.partyIds(),
                    "the previous party template maps to its imported copy");
            Assertions.assertEquals(List.of(2, 3), overwritten.relicLibrary().stream()
                    .map(RelicLibraryItemView::id).toList());
            Assertions.assertTrue(overwritten.relicLibrary().getLast().equippedBy() > 0);
            Assertions.assertEquals(List.of(2), importedJingYuan.relicIds());
            Assertions.assertEquals(1204, overwritten.techniques().getFirst().cid());
            Assertions.assertEquals(importedJingYuan.id(), overwritten.entrant());
        } finally {
            runtime.destroy();
        }
    }

    @Test
    public void archivedMemospriteLevelsImportIntoTheCharacterAndExposeEditableSkillRows() {
        String archive = """
                {
                  "source": "reliquary_archiver",
                  "characters": [{
                    "id": "1409", "level": 80, "eidolon": 0,
                    "skills": {"basic": 1, "skill": 1, "ult": 1, "talent": 1},
                    "memosprite": {"skill": 7, "talent": 8}
                  }],
                  "light_cones": [],
                  "relics": []
                }
                """;
        BattleRuntime runtime = new BattleRuntime(new EventStream());
        try {
            Snapshot imported = runtime.importAccount(account(archive), "append");
            Views.CharacterView hyacine = imported.characters().stream()
                    .filter(copy -> copy.cid() == 1409).findFirst().orElseThrow();
            Assertions.assertEquals(7, hyacine.skillLevels().get("SUMMON_SKILL"));
            Assertions.assertEquals(8, hyacine.skillLevels().get("SUMMON_TALENT"));
            Assertions.assertEquals(1, hyacine.skillLevels().get("COMMON"));

            Views.SkillBookView book = runtime.skills(1409, hyacine.skillLevels());
            Views.SkillRowView skill = book.skills().stream()
                    .filter(row -> "SUMMON_SKILL".equals(row.slot())).findFirst().orElseThrow();
            Views.SkillRowView talent = book.skills().stream()
                    .filter(row -> "SUMMON_TALENT".equals(row.slot())).findFirst().orElseThrow();
            Assertions.assertEquals(7, skill.level());
            Assertions.assertEquals(8, talent.level());
            Assertions.assertEquals(10, skill.maxLevel());
            Assertions.assertEquals(10, talent.maxLevel());
            Assertions.assertEquals("忆灵技", skill.slotLabel());
            Assertions.assertEquals("忆灵天赋", talent.slotLabel());
            Assertions.assertTrue(skill.equipped());
            Assertions.assertTrue(talent.equipped());
            Assertions.assertNotEquals(skill.dataSlot(), talent.dataSlot());

            Snapshot refusedBefore = runtime.state();
            String outOfRange = archive.replace("\"skill\": 7", "\"skill\": 11");
            IllegalArgumentException refused = Assertions.assertThrows(IllegalArgumentException.class,
                    () -> runtime.importAccount(account(outOfRange), "append"));
            Assertions.assertTrue(refused.getMessage().contains("SUMMON_SKILL level must be 1-10"));
            Assertions.assertEquals(refusedBefore, runtime.state(), "a refused archive changes nothing");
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

    private static ReliquaryArchive.ArchivedAccount account(String json) {
        JsonNode root = JsonMapper.builder().build().readTree(json);
        return ReliquaryArchive.account(root);
    }

    private static LoadoutRequest requestOf(Views.CharacterView member) {
        WeaponRequest weapon = member.weaponId() == null ? null
                : new WeaponRequest(member.weaponId(), member.weaponLevel(), member.weaponPromoted(),
                member.weaponRank());
        return new LoadoutRequest(member.id(), member.level(), weapon, member.skillLevels(),
                member.exRank(), member.eidolonRank());
    }
}

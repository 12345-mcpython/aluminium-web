package com.laosun.web.battle;

import com.laosun.web.battle.Views.CharacterView;
import com.laosun.web.battle.Views.CreateCharacterRequest;
import com.laosun.web.battle.Views.LoadoutRequest;
import com.laosun.web.battle.Views.PreviewView;
import com.laosun.web.battle.Views.RelicRequest;
import com.laosun.web.battle.Views.Snapshot;
import com.laosun.web.battle.Views.SubRequest;
import com.laosun.web.battle.Views.WeaponRequest;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** Created characters are independent copies: duplicates are allowed and never share equipment. */
public class CharacterRosterTest {

    private static final RelicRequest HEAD_15 = new RelicRequest(101, "HEAD", 5, 15, "HEALTH",
            List.of(new SubRequest("CRIT_CHANCE", 1, 4)));
    private static final RelicRequest HEAD_13 = new RelicRequest(101, "HEAD", 5, 13, "HEALTH", List.of());

    @Test
    public void twoCopiesOfOneTemplateKeepTheirOwnLevelsWeaponsSkillsAndRelics() {
        BattleRuntime runtime = new BattleRuntime(new EventStream());
        try {
            int a = TestCharacters.createOne(runtime, 1204);
            int b = TestCharacters.createOne(runtime, 1204, 70);
            Snapshot created = runtime.state();
            Assertions.assertNotEquals(a, b, "each created copy has its own stable id");
            Assertions.assertEquals(2, created.characters().stream()
                    .filter(copy -> copy.cid() == 1204).count());
            Assertions.assertFalse(TestCharacters.byId(created, a).inParty());
            Assertions.assertFalse(TestCharacters.byId(created, b).inParty(),
                    "creating a character does not put it in the party by itself");

            runtime.party(List.of(a), List.of());
            runtime.loadouts(List.of(
                    new LoadoutRequest(a, 80, new WeaponRequest(20000, 70, true, 2),
                            Map.of("COMMON", 2), true, 4),
                    new LoadoutRequest(b, 70, new WeaponRequest(23018, 80, true, 1),
                            Map.of("SKILL", 1), false, 2)));
            runtime.addRelic(HEAD_15);
            runtime.addRelic(HEAD_13);
            runtime.equipRelic(1, a);
            runtime.equipRelic(2, b);

            Snapshot state = runtime.state();
            CharacterView first = TestCharacters.byId(state, a);
            CharacterView second = TestCharacters.byId(state, b);
            Assertions.assertEquals(80, first.level());
            Assertions.assertEquals(70, second.level(), "the two copies keep separate levels");
            Assertions.assertEquals(20000, first.weaponId());
            Assertions.assertEquals(23018, second.weaponId(), "the light cones do not leak between copies");
            Assertions.assertEquals(Map.of("COMMON", 2), first.skillLevels());
            Assertions.assertEquals(Map.of("SKILL", 1), second.skillLevels());
            Assertions.assertTrue(first.exRank());
            Assertions.assertFalse(second.exRank());
            Assertions.assertEquals(4, first.eidolonRank());
            Assertions.assertEquals(2, second.eidolonRank());
            Assertions.assertEquals(List.of(1), first.relicIds());
            Assertions.assertEquals(List.of(2), second.relicIds(),
                    "two copies of the same template wear different saved relics");
            Assertions.assertTrue(first.inParty());
            Assertions.assertFalse(second.inParty());
            Assertions.assertEquals(List.of(a, b), state.relicLibrary().stream()
                    .map(Views.RelicLibraryItemView::equippedBy).toList());

            PreviewView firstPreview = runtime.preview(requestOf(first));
            PreviewView secondPreview = runtime.preview(requestOf(second));
            Assertions.assertEquals(15, firstPreview.relics().getFirst().level());
            Assertions.assertEquals(13, secondPreview.relics().getFirst().level());
            Assertions.assertEquals(20000, firstPreview.weapon().id());
            Assertions.assertEquals(23018, secondPreview.weapon().id());

            Snapshot switched = runtime.party(List.of(b), List.of());
            Assertions.assertTrue(TestCharacters.byId(switched, b).inParty());
            Assertions.assertFalse(TestCharacters.byId(switched, a).inParty());
            Assertions.assertEquals(List.of(1), TestCharacters.byId(switched, a).relicIds());
            Assertions.assertEquals(List.of(2), TestCharacters.byId(switched, b).relicIds());
            Assertions.assertEquals(a, switched.relicLibrary().getFirst().equippedBy(),
                    "leaving the party kept the first copy's relic on that copy");
            Assertions.assertEquals(b, switched.relicLibrary().getLast().equippedBy());

            IllegalArgumentException doubled = Assertions.assertThrows(IllegalArgumentException.class,
                    () -> runtime.party(List.of(a, b), List.of()),
                    "one battle party still takes at most one copy of a template");
            Assertions.assertTrue(doubled.getMessage().contains("the same character twice"));
            Assertions.assertEquals(List.of(b), runtime.state().partyIds(),
                    "the refused party leaves the previous choice alone");

            runtime.open();
            Snapshot started = runtime.start();
            Assertions.assertEquals("RUNNING", started.phase());
            Assertions.assertEquals(List.of(b), started.partyIds());
            Assertions.assertEquals(70, started.loadouts().getFirst().level());
            Assertions.assertEquals(List.of(2), started.loadouts().getFirst().relicIds());
        } finally {
            runtime.destroy();
        }
    }

    @Test
    public void deletingOneCopyReleasesOnlyItsRelicsAndNeverReusesItsId() {
        BattleRuntime runtime = new BattleRuntime(new EventStream());
        try {
            int a = TestCharacters.createOne(runtime, 1204);
            int b = TestCharacters.createOne(runtime, 1204);
            runtime.party(List.of(a), List.of());
            runtime.addRelic(HEAD_15);
            runtime.addRelic(HEAD_13);
            runtime.equipRelic(1, a);
            runtime.equipRelic(2, b);

            Snapshot deleted = runtime.deleteCharacter(a);
            Assertions.assertTrue(deleted.characters().stream().noneMatch(copy -> copy.id() == a));
            Assertions.assertEquals(List.of(), deleted.partyIds(),
                    "the deleted character also leaves the party");
            Assertions.assertNull(deleted.relicLibrary().getFirst().equippedBy(),
                    "the deleted copy's relic returns to the library unequipped");
            Assertions.assertEquals(b, deleted.relicLibrary().getLast().equippedBy(),
                    "the other copy keeps its own relic");
            Assertions.assertEquals(List.of(2), TestCharacters.byId(deleted, b).relicIds());
            Assertions.assertEquals(80, TestCharacters.byId(deleted, b).level(),
                    "the surviving copy is still present");
            Assertions.assertThrows(IllegalArgumentException.class, () -> runtime.deleteCharacter(a));

            int c = TestCharacters.createOne(runtime, 1204);
            Assertions.assertTrue(c > b, "a deleted character id is never reused for a new copy");
            Assertions.assertTrue(runtime.state().characters().stream().anyMatch(copy -> copy.id() == c));
        } finally {
            runtime.destroy();
        }
    }

    @Test
    public void duplicateCopiesAndTheirOwnEquipmentSurviveARestart(@TempDir Path directory) {
        BattleStateStore store = new BattleStateStore(directory.resolve("web-state.json"));
        int a;
        int b;
        Snapshot expected;
        BattleRuntime first = new BattleRuntime(new EventStream(), store);
        try {
            a = TestCharacters.createOne(first, 1204);
            b = TestCharacters.createOne(first, 1204, 70);
            first.party(List.of(a), List.of());
            first.loadouts(List.of(
                    new LoadoutRequest(a, 80, new WeaponRequest(20000, 70, true, 2),
                            Map.of("COMMON", 2), true, 4),
                    new LoadoutRequest(b, 70, new WeaponRequest(23018, 80, true, 1),
                            Map.of("SKILL", 1), false, 2)));
            first.addRelic(HEAD_15);
            first.addRelic(HEAD_13);
            first.equipRelic(1, a);
            first.equipRelic(2, b);
            expected = first.state();
        } finally {
            first.destroy();
        }

        BattleRuntime second = new BattleRuntime(new EventStream(), store);
        try {
            Snapshot restored = second.state();
            Assertions.assertEquals(expected, restored);
            Assertions.assertEquals(List.of(a, b), restored.relicLibrary().stream()
                    .map(Views.RelicLibraryItemView::equippedBy).toList());
            Assertions.assertEquals(20000, TestCharacters.byId(restored, a).weaponId());
            Assertions.assertEquals(23018, TestCharacters.byId(restored, b).weaponId());
            Assertions.assertEquals(Map.of("COMMON", 2), TestCharacters.byId(restored, a).skillLevels());
            Assertions.assertEquals(Map.of("SKILL", 1), TestCharacters.byId(restored, b).skillLevels());
            Assertions.assertEquals(List.of(1), TestCharacters.byId(restored, a).relicIds());
            Assertions.assertEquals(List.of(2), TestCharacters.byId(restored, b).relicIds());

            Snapshot fresh = second.createCharacter(new CreateCharacterRequest(1204, null));
            Assertions.assertTrue(fresh.characters().getLast().id() > b,
                    "the persisted character id counter continues after restart");
        } finally {
            second.destroy();
        }
    }

    private static LoadoutRequest requestOf(CharacterView member) {
        WeaponRequest weapon = member.weaponId() == null ? null
                : new WeaponRequest(member.weaponId(), member.weaponLevel(), member.weaponPromoted(),
                member.weaponRank());
        return new LoadoutRequest(member.id(), member.level(), weapon, member.skillLevels(),
                member.exRank(), member.eidolonRank());
    }
}

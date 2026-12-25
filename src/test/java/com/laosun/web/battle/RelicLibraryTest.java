package com.laosun.web.battle;

import com.laosun.web.battle.Views.LoadoutRequest;
import com.laosun.web.battle.Views.LoadoutView;
import com.laosun.web.battle.Views.RelicLibraryItemView;
import com.laosun.web.battle.Views.RelicRequest;
import com.laosun.web.battle.Views.RelicView;
import com.laosun.web.battle.Views.SubRequest;
import com.laosun.web.battle.Views.SubView;
import com.laosun.web.battle.Views.Snapshot;
import com.laosun.web.battle.Views.WeaponRequest;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

/**
 * The saved relic library holds concrete pieces with stable identities, can be edited, and can put a piece on a
 * party member without losing the rest of that member's loadout.
 */
public class RelicLibraryTest {

    private static final RelicRequest HEAD_15 = new RelicRequest(101, "HEAD", 5, 15, "HEALTH",
            List.of(new SubRequest("CRIT_CHANCE", 1, 4)));
    private static final RelicRequest HEAD_14 = new RelicRequest(101, "HEAD", 5, 14, "HEALTH", List.of());
    private static final RelicRequest HEAD_13 = new RelicRequest(101, "HEAD", 5, 13, "HEALTH", List.of());

    @Test
    public void savedRelicsCanBeListedCreatedEditedAndDeleted() {
        BattleRuntime runtime = new BattleRuntime(new EventStream());
        try {
            Assertions.assertTrue(runtime.relics().isEmpty());

            Snapshot one = runtime.addRelic(HEAD_15);
            Assertions.assertEquals(1, one.relicLibrary().size());
            RelicLibraryItemView first = one.relicLibrary().getFirst();
            Assertions.assertEquals(1, first.id());
            Assertions.assertNull(first.equippedBy());
            Assertions.assertEquals(101, first.setId());
            Assertions.assertEquals("HEAD", first.slot());
            Assertions.assertEquals(15, first.level());
            Assertions.assertEquals(List.of(new SubView("CRIT_CHANCE", 1, 4)), first.subs());

            Snapshot two = runtime.addRelic(HEAD_14);
            Assertions.assertEquals(List.of(1, 2), two.relicLibrary().stream().map(RelicLibraryItemView::id).toList());
            Assertions.assertEquals(two.relicLibrary(), runtime.relics());
            Assertions.assertEquals(two.relicLibrary(), runtime.state().relicLibrary());

            Snapshot edited = runtime.updateRelic(1, new RelicRequest(101, "HEAD", 5, 13, "HEALTH",
                    List.of(new SubRequest("ATTACK_PERCENT", 0, 2))));
            RelicLibraryItemView updated = edited.relicLibrary().getFirst();
            Assertions.assertEquals(13, updated.level());
            Assertions.assertEquals("ATTACK_PERCENT", updated.subs().getFirst().type());
            Assertions.assertEquals(14, edited.relicLibrary().getLast().level(),
                    "editing one saved piece leaves the other unchanged");

            Assertions.assertThrows(IllegalArgumentException.class, () -> runtime.updateRelic(1,
                            new RelicRequest(101, "BODY", 5, 14, "HEALTH_PERCENT", List.of())),
                    "a saved relic's slot is its identity and cannot be changed");
            Assertions.assertThrows(IllegalArgumentException.class, () -> runtime.updateRelic(999, HEAD_13));
            Assertions.assertEquals(List.of(1, 2), runtime.state().relicLibrary().stream()
                    .map(RelicLibraryItemView::id).toList(), "a refused edit leaves the library alone");

            Snapshot deleted = runtime.deleteRelic(1);
            Assertions.assertEquals(List.of(2), deleted.relicLibrary().stream()
                    .map(RelicLibraryItemView::id).toList());
            Snapshot third = runtime.addRelic(HEAD_13);
            Assertions.assertEquals(3, third.relicLibrary().getLast().id(),
                    "a deleted identity is not handed out again for a different piece");
        } finally {
            runtime.destroy();
        }
    }

    @Test
    public void invalidPiecesAndMissingOperationsAreRefused() {
        BattleRuntime runtime = new BattleRuntime(new EventStream());
        try {
            Assertions.assertThrows(IllegalArgumentException.class,
                    () -> runtime.addRelic(new RelicRequest(101, "HEAD", 6, 0, "HEALTH", List.of())));
            Assertions.assertThrows(IllegalArgumentException.class,
                    () -> runtime.addRelic(new RelicRequest(101, "HEAD", 5, 15, "HEALTH",
                            List.of(new SubRequest("CRIT_CHANCE", 5, 12),
                                    new SubRequest("ATTACK_PERCENT", 1, 2)))),
                    "the six-point promotion budget still applies to the library");
            Assertions.assertThrows(IllegalArgumentException.class, () -> runtime.addRelic(null));
            Assertions.assertTrue(runtime.relics().isEmpty(), "a refused add changes nothing");
            Assertions.assertThrows(IllegalArgumentException.class, () -> runtime.deleteRelic(1));
            Assertions.assertThrows(IllegalArgumentException.class, () -> runtime.equipRelic(1, 1204));
            Assertions.assertThrows(IllegalArgumentException.class, () -> runtime.unequipRelic(1));
        } finally {
            runtime.destroy();
        }
    }

    @Test
    public void aSavedRelicCanBeEquippedEditedReplacedAndUnequipped() {
        BattleRuntime runtime = new BattleRuntime(new EventStream());
        try {
            runtime.party(List.of(1204), List.of());
            runtime.addRelic(HEAD_15);
            Snapshot equipped = runtime.equipRelic(1, 1204);
            RelicLibraryItemView first = equipped.relicLibrary().getFirst();
            Assertions.assertEquals(1204, first.equippedBy());
            LoadoutView wearer = member(equipped, 1204);
            Assertions.assertEquals(1, wearer.relics().size());
            Assertions.assertEquals(15, wearer.relics().getFirst().level());
            Assertions.assertEquals(101, wearer.relics().getFirst().setId());

            // The equipment editor can round-trip this loadout without knowing about the library.
            Snapshot roundTripped = runtime.loadouts(List.of(requestOf(wearer)));
            Assertions.assertEquals(1204, roundTripped.relicLibrary().getFirst().equippedBy(),
                    "an unchanged whole-loadout update keeps the saved relic linked");

            Snapshot edited = runtime.updateRelic(1, HEAD_14);
            Assertions.assertEquals(14, edited.relicLibrary().getFirst().level());
            Assertions.assertEquals(14, member(edited, 1204).relics().getFirst().level(),
                    "editing an equipped relic updates the piece the member wears");

            runtime.addRelic(HEAD_13);
            Snapshot replaced = runtime.equipRelic(2, 1204);
            Assertions.assertNull(replaced.relicLibrary().getFirst().equippedBy(),
                    "the old piece stays in the library but is no longer equipped");
            Assertions.assertEquals(1204, replaced.relicLibrary().getLast().equippedBy());
            Assertions.assertEquals(13, member(replaced, 1204).relics().getFirst().level());
            Assertions.assertThrows(IllegalArgumentException.class, () -> runtime.equipRelic(2, 999),
                    "equipping to a character outside the party is refused");
            Assertions.assertThrows(IllegalArgumentException.class, () -> runtime.deleteRelic(2),
                    "an equipped relic must be unequipped before deletion");

            Snapshot unequipped = runtime.unequipRelic(2);
            Assertions.assertNull(unequipped.relicLibrary().getLast().equippedBy());
            Assertions.assertTrue(member(unequipped, 1204).relics().isEmpty());
            Assertions.assertTrue(unequipped.relicLibrary().stream().anyMatch(item -> item.id() == 2),
                    "unequipping keeps the piece in the library");
            Snapshot deletedSecond = runtime.deleteRelic(2);
            Assertions.assertEquals(List.of(1), deletedSecond.relicLibrary().stream()
                    .map(RelicLibraryItemView::id).toList());

            runtime.equipRelic(1, 1204);
            Snapshot editedGear = runtime.loadouts(List.of(new LoadoutRequest(1204, 80, null,
                    List.of(new RelicRequest(101, "HEAD", 5, 12, "HEALTH", List.of())), Map.of(), false, 0)));
            Assertions.assertNull(editedGear.relicLibrary().getFirst().equippedBy(),
                    "rewriting the worn piece by hand leaves the library item saved but detached");
        } finally {
            runtime.destroy();
        }
    }

    @Test
    public void theLibraryIsLockedWhileABattleIsOnScreen() {
        BattleRuntime runtime = new BattleRuntime(new EventStream());
        try {
            runtime.addRelic(HEAD_15);
            runtime.open();
            runtime.start();
            Assertions.assertEquals("RUNNING", runtime.state().phase());
            Assertions.assertThrows(IllegalArgumentException.class, () -> runtime.addRelic(HEAD_14));
            Assertions.assertThrows(IllegalArgumentException.class, () -> runtime.updateRelic(1, HEAD_14));
            Assertions.assertThrows(IllegalArgumentException.class, () -> runtime.equipRelic(1, 1204));
            Assertions.assertThrows(IllegalArgumentException.class, () -> runtime.deleteRelic(1));
            Assertions.assertEquals(15, runtime.state().relicLibrary().getFirst().level());
        } finally {
            runtime.destroy();
        }
    }

    private static LoadoutView member(Snapshot snapshot, int cid) {
        return snapshot.loadouts().stream().filter(one -> one.cid() == cid).findFirst().orElseThrow();
    }

    private static LoadoutRequest requestOf(LoadoutView member) {
        WeaponRequest weapon = member.weaponId() == null ? null
                : new WeaponRequest(member.weaponId(), member.weaponLevel(), member.weaponPromoted(),
                member.weaponRank());
        List<RelicRequest> relics = member.relics().stream()
                .map(RelicLibraryTest::requestOf)
                .toList();
        return new LoadoutRequest(member.cid(), member.level(), weapon, relics, member.skillLevels(),
                member.exRank(), member.eidolonRank());
    }

    private static RelicRequest requestOf(RelicView relic) {
        return new RelicRequest(relic.setId(), relic.slot(), relic.star(), relic.level(), relic.main(),
                relic.subs().stream()
                        .map(sub -> new SubRequest(sub.type(), sub.promoteLevel(), sub.attributeLevel()))
                        .toList());
    }
}

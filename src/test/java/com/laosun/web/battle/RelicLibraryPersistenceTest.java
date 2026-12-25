package com.laosun.web.battle;

import com.laosun.web.battle.Views.RelicLibraryItemView;
import com.laosun.web.battle.Views.RelicRequest;
import com.laosun.web.battle.Views.LoadoutRequest;
import com.laosun.web.battle.Views.Snapshot;
import com.laosun.web.battle.Views.SubRequest;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** Saved relic pieces, their identities and their equipped links survive a fresh runtime. */
public class RelicLibraryPersistenceTest {

    @Test
    public void savedRelicsAndEquippedPiecesSurviveARestart(@TempDir Path directory) {
        BattleStateStore store = new BattleStateStore(directory.resolve("web-state.json"));
        RelicRequest head = new RelicRequest(101, "HEAD", 5, 15, "HEALTH",
                List.of(new SubRequest("CRIT_CHANCE", 1, 4)));
        RelicRequest hand = new RelicRequest(101, "HAND", 5, 14, "ATTACK", List.of());
        Snapshot expected;

        BattleRuntime first = new BattleRuntime(new EventStream(), store);
        try {
            List<Integer> ids = TestCharacters.create(first, 1204, 1002);
            int a = ids.get(0);
            first.party(ids, List.of());
            first.addRelic(head);
            first.addRelic(hand);
            expected = first.equipRelic(1, a);
        } finally {
            first.destroy();
        }

        BattleRuntime second = new BattleRuntime(new EventStream(), store);
        try {
            Snapshot restored = second.state();
            Assertions.assertEquals(expected.relicLibrary(), restored.relicLibrary());
            Assertions.assertEquals(expected.relicLibrary(), second.relics());
            Assertions.assertEquals(List.of(1, 2), restored.relicLibrary().stream()
                    .map(RelicLibraryItemView::id).toList());
            Assertions.assertEquals(expected.loadouts().getFirst().id(),
                    restored.relicLibrary().getFirst().equippedBy());
            Assertions.assertNull(restored.relicLibrary().getLast().equippedBy());
            Assertions.assertEquals(List.of(1), restored.loadouts().getFirst().relicIds(),
                    "the member's loadout is restored with an id reference to the worn library piece");

            Snapshot added = second.addRelic(new RelicRequest(101, "BODY", 5, 1, "HEALTH_PERCENT", List.of()));
            Assertions.assertEquals(3, added.relicLibrary().getLast().id(),
                    "the persisted id counter continues after the restart");
            Snapshot edited = second.updateRelic(1, new RelicRequest(101, "HEAD", 5, 13, "HEALTH", List.of()));
            Assertions.assertEquals(13, edited.relicLibrary().getFirst().level(),
                    "editing the restored equipped piece still writes through to its wearer");
            Assertions.assertEquals(13, second.preview(new LoadoutRequest(expected.loadouts().getFirst().id(),
                                    80, null, Map.of(), false, 0))
                            .relics().getFirst().level(),
                    "the preview after the edit uses the restored library equipment");
            Snapshot unequipped = second.unequipRelic(1);
            Assertions.assertNull(unequipped.relicLibrary().getFirst().equippedBy());
            Assertions.assertTrue(unequipped.loadouts().getFirst().relicIds().isEmpty());
        } finally {
            second.destroy();
        }
    }
}

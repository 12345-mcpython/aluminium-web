package com.laosun.web.battle;

import com.laosun.aluminium.content.Constant;
import com.laosun.aluminium.data.EndgameModes;
import com.laosun.aluminium.model.StageBean;
import com.laosun.aluminium.utils.StageFactory;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * The endgame stage picker: the catalog reaches the wire, a chosen stage reaches the started battle, and
 * the normal / Starward variants of one entry can be switched freely and survive close.
 */
public class EndgameSelectionTest {

    @Test
    public void theCatalogListsTheFourModesAndTheirStarwardVariants() {
        Views.EndgameView view = EndgameCatalog.view();
        Assertions.assertEquals(
                List.of("混沌回忆", "虚构叙事", "末日幻影", "异相仲裁"),
                view.modes().stream().map(Views.EndgameModeView::name).toList());
        Assertions.assertEquals(
                List.of(true, true, true, false),
                view.modes().stream().map(Views.EndgameModeView::starward).toList(),
                "the three seasonal modes offer Starward, Anomaly Arbitration does not");
        long starwardEntries = view.modes().stream()
                .flatMap(m -> m.seasons().stream())
                .flatMap(s -> s.entries().stream())
                .filter(e -> e.starward() != null)
                .count();
        Assertions.assertTrue(starwardEntries > 0, "Starward entries are exposed to the picker");

        Views.EndgameModeView memory = view.modes().get(0);
        Views.EndgameSeasonView lastSeason = memory.seasons().get(memory.seasons().size() - 1);
        Views.EndgameEntryView lastEntry = lastSeason.entries().get(lastSeason.entries().size() - 1);
        Assertions.assertEquals(30, lastEntry.rounds(), "the round limit reaches the picker");
        Assertions.assertEquals(45, lastEntry.starward().rounds(), "the Starward round limit does too");
        Assertions.assertFalse(lastEntry.effects().isEmpty(), "the stage's effect text reaches the picker");
        Assertions.assertEquals("记忆紊流", lastEntry.effects().get(0).name());
        Assertions.assertFalse(lastEntry.effects().get(0).desc().isBlank());
        boolean hasModelled = view.modes().stream()
                .flatMap(m -> m.seasons().stream())
                .flatMap(s -> s.entries().stream())
                .flatMap(e -> e.effects().stream())
                .anyMatch(Views.EffectView::modelled);
        Assertions.assertTrue(hasModelled, "the modelled stage effects are marked for the screen");
    }

    @Test
    public void choosingAStageReachesTheStartedBattleAndStarwardSwitchesBack() {
        Assumptions.assumeFalse(Constant.stages().isEmpty(), "missing stage.json");
        EndgameModes.Mode memory = EndgameModes.mode("memory");
        EndgameModes.Entry entry = null;
        int seasonId = -1;
        for (EndgameModes.Season season : memory.seasons()) {
            for (EndgameModes.Entry candidate : season.entries()) {
                if (candidate.hasStarward()) {
                    entry = candidate;
                    seasonId = season.id();
                }
            }
        }
        Assertions.assertNotNull(entry);
        int normalStage = EndgameModes.stageId("memory", seasonId, entry.id(), false, 0);
        int starwardStage = EndgameModes.stageId("memory", seasonId, entry.id(), true, 0);
        StageBean stage = StageFactory.requireStage(starwardStage);

        BattleRuntime runtime = new BattleRuntime(new EventStream());
        try {
            runtime.open();
            runtime.party(List.of(TestCharacters.createOne(runtime, 1002)), List.of());

            Views.Snapshot normal = runtime.stage(normalStage);
            Assertions.assertEquals(normalStage, normal.stageId());
            Views.Snapshot starward = runtime.stage(starwardStage);
            Assertions.assertEquals(starwardStage, starward.stageId(),
                    "the Starward variant is selectable with no clear recorded");

            Views.Snapshot started = runtime.start();
            Assertions.assertEquals("RUNNING", started.phase());
            Assertions.assertEquals(starwardStage, started.stageId(), "the started screen reports the chosen stage");
            Assertions.assertEquals(stage.waveCount(), started.waveCount());
            Assertions.assertEquals(1, started.wave());
            Assertions.assertEquals(45, started.roundLimit(), "the Starward round limit reaches the snapshot");
            Assertions.assertEquals(45, started.roundsLeft());
            Assertions.assertEquals(stage.monsterIds(0).size(), started.enemies().size(),
                    "the field holds the stage's first wave");
            Assertions.assertTrue(started.enemies().stream()
                            .allMatch(e -> !e.name().isBlank() && e.maxHp() > 0),
                    "the stage's monsters are the engine's real enemy builds");
            Assertions.assertThrows(IllegalArgumentException.class, () -> runtime.stage(normalStage),
                    "the stage cannot change while the battle is on screen");

            runtime.close();
            Views.Snapshot back = runtime.stage(normalStage);
            Assertions.assertEquals(normalStage, back.stageId(), "switching back to normal is always allowed");
            Assertions.assertNull(runtime.stage(null).stageId(), "null restores the demo battle");
            Assertions.assertThrows(IllegalArgumentException.class, () -> runtime.stage(99_999_999),
                    "a stage outside the endgame catalog is refused");
        } finally {
            runtime.destroy();
        }
    }
}

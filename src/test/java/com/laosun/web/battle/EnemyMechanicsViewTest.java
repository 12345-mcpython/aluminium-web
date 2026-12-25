package com.laosun.web.battle;

import com.laosun.aluminium.content.Constant;
import com.laosun.aluminium.data.EndgameModes;
import com.laosun.aluminium.data.GluttonyRules;
import com.laosun.aluminium.utils.StageFactory;
import com.laosun.web.battle.Views.Snapshot;
import com.laosun.web.battle.Views.UnitView;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * The three enemy mechanics the engine already runs, as the screen is told about them: a monster's HP bars, its
 * 贪饕 lock, and its own extra-action allowance.
 *
 * <p>The demo battle's monsters carry none of them, so it is the control: everything must read as the plain
 * default there. The stage case reads real content -- an invasion stage whose monsters have bar data and a
 * 贪饕 rule installed -- so the numbers on the wire are the engine's, not this server's.
 */
public class EnemyMechanicsViewTest {

    /** An invasion stage: level 4, with three monsters, two of which have three HP bars. */
    private static final int INVASION_STAGE = 30511021;

    @Test
    public void theDemoBattleSaysEveryMonsterIsPlain() {
        BattleRuntime runtime = new BattleRuntime(new EventStream());
        try {
            runtime.open();
            runtime.party(List.of(TestCharacters.createOne(runtime, 1002)), List.of());
            Snapshot started = runtime.start();

            Assertions.assertEquals("RUNNING", started.phase());
            Assertions.assertFalse(started.freeTurn(), "nothing is waiting for a free turn when a battle opens");
            Assertions.assertFalse(started.extraTurn(), "and nothing is waiting for an extra turn either");
            Assertions.assertFalse(started.enemies().isEmpty(), "the demo battle has monsters on the field");
            for (UnitView foe : started.enemies()) {
                Assertions.assertEquals(1, foe.hpBars(), foe.name() + " has a single HP bar");
                Assertions.assertEquals(0, foe.hpBarIndex(), foe.name() + " is on that bar");
                Assertions.assertFalse(foe.gluttony(), foe.name() + " carries no 贪饕 rule");
                Assertions.assertEquals("", foe.gluttonyState(), foe.name() + " has no 贪饕 state to report");
                Assertions.assertFalse(foe.gluttonyArmed(), foe.name() + " has no 贪饕 rule to be armed for");
                Assertions.assertEquals(0, foe.killMarkRatio(), foe.name() + " has no suppression progress");
                Assertions.assertEquals(0, foe.killThreshold(), foe.name() + " has no suppression threshold");
                Assertions.assertEquals(0, foe.extraActions(), foe.name() + " has no extra-action allowance");
                Assertions.assertEquals(0, foe.extraActionsLeft(), foe.name() + " has nothing unspent");
            }
            // Our own side is never a monster, so it reads as the plain default too.
            for (UnitView ours : started.party()) {
                Assertions.assertEquals(1, ours.hpBars());
                Assertions.assertEquals(0, ours.hpBarIndex());
                Assertions.assertFalse(ours.gluttony());
                Assertions.assertEquals("", ours.gluttonyState());
                Assertions.assertEquals(0, ours.extraActions());
            }
        } finally {
            runtime.destroy();
        }
    }

    @Test
    public void anInvasionStageShowsItsBarsAndItsGluttonyLock() {
        Assumptions.assumeFalse(Constant.stages().isEmpty(), "missing stage.json");
        Assumptions.assumeTrue(StageFactory.hasStage(INVASION_STAGE), "the content no longer has this stage");
        Assumptions.assumeTrue(EndgameModes.hasStage(INVASION_STAGE), "the stage left the endgame catalog");
        Assumptions.assumeTrue(GluttonyRules.stage(INVASION_STAGE) != null, "the stage lost its invasion binding");

        BattleRuntime runtime = new BattleRuntime(new EventStream());
        try {
            runtime.open();
            runtime.party(List.of(TestCharacters.createOne(runtime, 1002)), List.of());
            runtime.stage(INVASION_STAGE);
            Snapshot started = runtime.start();

            Assertions.assertEquals("RUNNING", started.phase());
            Assertions.assertFalse(started.enemies().isEmpty(), "the stage's first wave is on the field");
            Assertions.assertTrue(started.enemies().stream().anyMatch(foe -> foe.hpBars() > 1),
                    "the stage's monsters carry more than one HP bar");
            for (UnitView foe : started.enemies()) {
                Assertions.assertTrue(foe.hpBars() >= 1, foe.name() + " has at least one bar");
                Assertions.assertTrue(foe.hpBarIndex() >= 0 && foe.hpBarIndex() < foe.hpBars(),
                        foe.name() + " is on one of its own bars");
            }

            List<UnitView> locked = started.enemies().stream().filter(UnitView::gluttony).toList();
            Assertions.assertFalse(locked.isEmpty(), "the invasion installed a 贪饕 rule on the field");
            for (UnitView foe : locked) {
                Assertions.assertEquals("NORMAL", foe.gluttonyState(),
                        foe.name() + " has not yet survived a mortal hit");
                Assertions.assertEquals(0, foe.killMarkRatio(), foe.name() + " has suppressed nothing yet");
                Assertions.assertTrue(foe.killThreshold() > 0, foe.name() + " has a suppression threshold to reach");
            }
        } finally {
            runtime.destroy();
        }
    }
}

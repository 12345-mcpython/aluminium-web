package com.laosun.web.battle;

import com.laosun.web.battle.Views.Snapshot;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/** A created battle reports its seed, and an explicit seed reproduces the same engine run. */
public class BattleSeedTest {

    @Test
    public void anExplicitSeedIsReturnedAsTextAndReproducesTheBattle() {
        BattleRuntime first = new BattleRuntime(new EventStream());
        BattleRuntime second = new BattleRuntime(new EventStream());
        try {
            first.open();
            second.open();
            Snapshot a = first.start(Long.MIN_VALUE);
            Snapshot b = second.start(Long.MIN_VALUE);

            Assertions.assertEquals(Long.toString(Long.MIN_VALUE), a.seed(),
                    "the full signed 64-bit seed reaches the frontend without JavaScript rounding");
            Assertions.assertEquals(a, b, "the same seed and same party build the same battle");

            for (int turn = 0; turn < 12 && !a.over(); turn++) {
                a = first.advance(true);
                b = second.advance(true);
            }
            Assertions.assertFalse(a.log().isEmpty());
            Assertions.assertEquals(a, b, "the same seed also follows the same random rolls during the fight");
            Assertions.assertEquals(a.seed(), b.seed());
        } finally {
            first.destroy();
            second.destroy();
        }
    }

    @Test
    public void noSeedMeansAFreshRandomLongAndClosingClearsTheReportedSeed() {
        BattleRuntime runtime = new BattleRuntime(new EventStream());
        try {
            runtime.open();
            Snapshot first = runtime.start();
            Assertions.assertNotNull(first.seed());
            long parsed = Long.parseLong(first.seed());
            Assertions.assertEquals(first.seed(), Long.toString(parsed), "the reported seed is an exact long");

            runtime.close();
            Assertions.assertNull(runtime.state().seed(), "no battle is on screen after close");
            runtime.open();
            Snapshot second = runtime.start();
            Assertions.assertNotNull(second.seed());
            Assertions.assertNotEquals(first.seed(), second.seed(),
                    "the default asks for a new random seed for each created battle");
        } finally {
            runtime.destroy();
        }
    }
}

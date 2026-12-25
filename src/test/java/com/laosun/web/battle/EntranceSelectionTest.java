package com.laosun.web.battle;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * The entrance controls: the runtime keeps who enters and how, refuses an impossible choice, and
 * reports the active entrance in its snapshot before and after the fight starts.
 */
public class EntranceSelectionTest {

    @Test
    public void theChosenEntranceIsRefusedWhenImpossibleAndReportedWhenStarted() {
        BattleRuntime runtime = new BattleRuntime(new EventStream());
        try {
            runtime.open();
            List<Integer> ids = TestCharacters.create(runtime, 1414, 1002);
            int a = ids.get(0);
            int b = ids.get(1);
            runtime.party(ids, List.of(a));
            // 1002's technique is switched off in this setup: entering by technique is impossible until it is on.
            Assertions.assertThrows(IllegalArgumentException.class, () -> runtime.entrant(b, "TECHNIQUE"));

            Views.Snapshot armed = runtime.entrant(b, "MAP_ATTACK");
            Assertions.assertEquals(b, armed.entrant(), "the chosen entrant is in the snapshot before start");
            Assertions.assertEquals("MAP_ATTACK", armed.entryMethod(), "so is the chosen entrance method");

            Views.Snapshot running = runtime.start();
            Assertions.assertEquals("RUNNING", running.phase(), "the battle started");
            Assertions.assertEquals(b, running.entrant(), "the active snapshot still reports the actual entrant");
            Assertions.assertEquals("MAP_ATTACK", running.entryMethod(), "and how they entered");
        } finally {
            runtime.destroy();
        }
    }
}

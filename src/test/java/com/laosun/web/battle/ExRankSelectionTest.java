package com.laosun.web.battle;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * The 奇缘星魂 switch is exposed per eligible party member and reaches the started battle character.
 */
public class ExRankSelectionTest {

    @Test
    public void theExRankSwitchReachesTheStartedCharacter() {
        BattleRuntime runtime = new BattleRuntime(new EventStream());
        try {
            runtime.open();
            runtime.party(List.of(1204, 1002), List.of());
            Views.Snapshot before = runtime.state();
            Assertions.assertEquals(1, before.exRanks().size(), "only Jing Yuan has an equippable EX rank here");
            Assertions.assertEquals(1204, before.exRanks().getFirst().cid());
            Assertions.assertFalse(before.exRanks().getFirst().on());

            Views.Snapshot armed = runtime.exRank(1204, true);
            Assertions.assertTrue(armed.exRanks().getFirst().on());
            Assertions.assertTrue(armed.loadouts().stream().anyMatch(m -> m.cid() == 1204 && m.exRank()));
            Assertions.assertThrows(IllegalArgumentException.class, () -> runtime.exRank(1002, true),
                    "a character without an EX rank row cannot equip one");

            Views.Snapshot running = runtime.start();
            Assertions.assertEquals("RUNNING", running.phase());
            Assertions.assertTrue(running.exRanks().getFirst().on(),
                    "the running screen still reports the equipped EX rank");
            Assertions.assertThrows(IllegalArgumentException.class, () -> runtime.exRank(1204, false),
                    "the switch is locked while the battle is on screen");
        } finally {
            runtime.destroy();
        }
    }
}

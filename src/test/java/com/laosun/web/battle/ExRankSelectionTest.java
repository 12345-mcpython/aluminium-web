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
            List<Integer> ids = TestCharacters.create(runtime, 1204, 1002);
            int a = ids.get(0);
            int b = ids.get(1);
            runtime.party(ids, List.of());
            Views.Snapshot before = runtime.state();
            Assertions.assertEquals(1, before.exRanks().size(), "only Jing Yuan has an equippable EX rank here");
            Assertions.assertEquals(a, before.exRanks().getFirst().characterId());
            Assertions.assertEquals(1204, before.exRanks().getFirst().cid());
            Assertions.assertFalse(before.exRanks().getFirst().on());

            Views.Snapshot armed = runtime.exRank(a, true);
            Assertions.assertTrue(armed.exRanks().getFirst().on());
            Assertions.assertTrue(armed.loadouts().stream().anyMatch(m -> m.cid() == 1204 && m.exRank()));
            Assertions.assertThrows(IllegalArgumentException.class, () -> runtime.exRank(b, true),
                    "a character without an EX rank row cannot equip one");

            Views.Snapshot running = runtime.start();
            Assertions.assertEquals("RUNNING", running.phase());
            Assertions.assertTrue(running.exRanks().getFirst().on(),
                    "the running screen still reports the equipped EX rank");
            Assertions.assertThrows(IllegalArgumentException.class, () -> runtime.exRank(a, false),
                    "the switch is locked while the battle is on screen");
        } finally {
            runtime.destroy();
        }
    }
}

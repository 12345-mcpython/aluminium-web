package com.laosun.web.battle;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * The ordinary Eidolon rank is a per-member next-battle setting, separate from the 奇缘星魂 switch and the rest
 * of the loadout.
 */
public class EidolonSelectionTest {

    @Test
    public void theEidolonSettingReachesTheNextBattleLoadoutAndStaysIndependent() {
        BattleRuntime runtime = new BattleRuntime(new EventStream());
        try {
            runtime.open();
            List<Integer> ids = TestCharacters.create(runtime, 1204, 1002);
            int a = ids.get(0);
            int b = ids.get(1);
            runtime.party(ids, List.of());
            Assertions.assertTrue(runtime.state().loadouts().stream().allMatch(member -> member.eidolonRank() == 0),
                    "a newly picked party starts with no ordinary Eidolons");

            Views.Snapshot raised = runtime.eidolon(a, 6);
            Assertions.assertEquals(6, raised.loadouts().getFirst().eidolonRank());
            Assertions.assertEquals(0, raised.loadouts().getLast().eidolonRank(),
                    "one member's rank does not leak into another member");

            raised = runtime.exRank(a, true);
            Assertions.assertEquals(6, raised.loadouts().getFirst().eidolonRank(),
                    "switching the separate EX rank keeps the ordinary Eidolon rank");
            raised = runtime.eidolon(a, 4);
            Assertions.assertTrue(raised.loadouts().getFirst().exRank(),
                    "changing ordinary Eidolons keeps the separate EX rank");
            Assertions.assertEquals(4, raised.loadouts().getFirst().eidolonRank());

            Assertions.assertThrows(IllegalArgumentException.class, () -> runtime.eidolon(a, -1));
            Assertions.assertThrows(IllegalArgumentException.class, () -> runtime.eidolon(a, 7));
            Assertions.assertThrows(IllegalArgumentException.class, () -> runtime.eidolon(9999, 1),
                    "an unknown character id has no loadout to set");
            Assertions.assertEquals(4, runtime.state().loadouts().getFirst().eidolonRank(),
                    "a refused rank leaves the saved choice alone");

            Views.Snapshot started = runtime.start();
            Assertions.assertEquals("RUNNING", started.phase());
            Assertions.assertEquals(4, started.loadouts().getFirst().eidolonRank(),
                    "the started battle reports the Eidolon rank it was built with");
            Assertions.assertThrows(IllegalArgumentException.class, () -> runtime.eidolon(a, 5),
                    "the setting is locked while a battle is on screen");
        } finally {
            runtime.destroy();
        }
    }
}

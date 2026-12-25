package com.laosun.web.battle;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * A friendly summon is a visible, targetable unit on the screen, not only a name on the action axis.
 */
public class SummonVisibilityTest {

    @Test
    public void aFriendlySummonHasACardOnOurAxisAndCanBeChosenAsATarget() {
        BattleRuntime runtime = new BattleRuntime(new EventStream());
        try {
            runtime.open();
            Views.Snapshot armed = runtime.party(TestCharacters.create(runtime, 1203, 1204), List.of());
            Assertions.assertTrue(armed.summons().isEmpty(), "nothing is summoned before the battle starts");

            Views.Snapshot snap = runtime.start();
            Assertions.assertEquals(1, snap.summons().size(), "Jing Yuan's Lightning Lord has a card of its own");
            Views.UnitView lord = snap.summons().getFirst();
            Assertions.assertEquals("summon", lord.camp(), "the card names the addressable camp");
            Assertions.assertEquals("神君", lord.name(), "the card uses the summon's own name");
            Assertions.assertTrue(snap.party().stream().noneMatch(unit -> unit.name().equals(lord.name())),
                    "the summon is not hidden among the character cards");
            Assertions.assertTrue(snap.axis().stream().anyMatch(place -> place.name().equals(lord.name()) && place.ours()),
                    "the friendly summon on the action axis uses our colour");

            boolean offered = false;
            for (int turn = 0; turn < 12 && !snap.over() && !offered; turn++) {
                String id = "summon:" + lord.index();
                offered = snap.skills().stream()
                        .flatMap(skill -> skill.targets().stream())
                        .anyMatch(target -> target.id().equals(id));
                if (!offered && !snap.awaitingOrders()) {
                    snap = runtime.advance(true);
                } else if (!offered) {
                    snap = runtime.advance(true);
                }
            }
            Assertions.assertTrue(offered, "a friendly-targeted skill must offer the summon under its addressable id");
        } finally {
            runtime.destroy();
        }
    }
}

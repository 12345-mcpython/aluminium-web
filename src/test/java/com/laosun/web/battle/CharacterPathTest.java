package com.laosun.web.battle;

import com.laosun.web.battle.Views.CharacterView;
import com.laosun.web.battle.Views.Snapshot;
import com.laosun.web.battle.Views.UnitView;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/** A form variant keeps its familiar name and Path tells the copies apart in roster, party and battle views. */
public class CharacterPathTest {

    @Test
    public void formVariantsCarryDistinctPathsThroughRosterPartyAndBattle() {
        BattleRuntime runtime = new BattleRuntime(new EventStream());
        try {
            List<Integer> ids = TestCharacters.create(runtime, 1001, 1224);
            int preservation = ids.get(0);
            int hunt = ids.get(1);
            Snapshot state = runtime.state();
            CharacterView march7th = TestCharacters.byId(state, preservation);
            CharacterView huntMarch = TestCharacters.byId(state, hunt);

            Assertions.assertEquals("March 7th", march7th.name());
            Assertions.assertEquals("March 7th", huntMarch.name());
            Assertions.assertEquals("Preservation", march7th.path());
            Assertions.assertEquals("Hunt", huntMarch.path());
            Assertions.assertEquals(1224, huntMarch.cid());
            Assertions.assertEquals("Hunt", runtime.state().characters().stream()
                    .filter(copy -> copy.cid() == 1224).findFirst().orElseThrow().path());

            runtime.party(ids, List.of());
            Snapshot armed = runtime.state();
            Assertions.assertEquals(List.of("Preservation", "Hunt"), armed.techniques().stream()
                    .map(Views.TechniqueView::path).toList());

            runtime.open();
            Snapshot started = runtime.start();
            Assertions.assertEquals("RUNNING", started.phase());
            Assertions.assertEquals(List.of("Preservation", "Hunt"), started.party().stream()
                    .map(UnitView::path).toList());
        } finally {
            runtime.destroy();
        }
    }
}

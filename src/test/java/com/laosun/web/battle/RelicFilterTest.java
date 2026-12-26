package com.laosun.web.battle;

import com.laosun.web.battle.Views.RelicFilterRequest;
import com.laosun.web.battle.Views.RelicLibraryItemView;
import com.laosun.web.battle.Views.RelicRequest;
import com.laosun.web.battle.Views.SubRequest;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/** Set, slot, main stat, sub-attribute count, and worn state filter the library together. */
public class RelicFilterTest {

    @Test
    public void eachCriterionFiltersAndAllActiveCriteriaIntersect() {
        BattleRuntime runtime = new BattleRuntime(new EventStream());
        try {
            int characterId = TestCharacters.createOne(runtime, 1204);
            loadLibrary(runtime);
            runtime.equipRelic(1, characterId);

            Assertions.assertEquals(List.of(1, 2, 3, 4, 5, 6), ids(runtime.filterRelics(null)));
            Assertions.assertEquals(List.of(1, 2, 3, 4, 5, 6), ids(runtime.filterRelics(empty())));

            Assertions.assertEquals(List.of(1, 2, 3), ids(filter(runtime, List.of(101), null, null, null, null)));
            Assertions.assertEquals(List.of(4, 5, 6), ids(filter(runtime, List.of(114, 302), null, null, null, null)));
            Assertions.assertEquals(List.of(3, 6), ids(filter(runtime, null, List.of("HAND", "LINE"), null, null, null)));
            Assertions.assertEquals(List.of(1, 2, 4),
                    ids(filter(runtime, null, null, null, List.of("HEALTH", "CRIT_CHANCE"), null)));
            Assertions.assertEquals(List.of(1, 4, 6), ids(filter(runtime, null, null, List.of(4), null, null)));
            Assertions.assertEquals(List.of(1), ids(filter(runtime, null, null, null, null, "worn")));
            Assertions.assertEquals(List.of(2, 3, 4, 5, 6),
                    ids(filter(runtime, null, null, null, null, "free")));

            RelicFilterRequest combined = new RelicFilterRequest(
                    List.of(114, 302), List.of("BODY", "LINE"), List.of(3),
                    List.of("HEALTH_PERCENT", "ENERGY_REGENERATION_RATE"), "free");
            Assertions.assertEquals(List.of(5), ids(runtime.filterRelics(combined)),
                    "set, slot, main stat, sub-count and worn state all intersect");
            Assertions.assertEquals(List.of(), ids(runtime.filterRelics(new RelicFilterRequest(
                    List.of(114, 302), List.of("BODY", "LINE"), List.of(3),
                    List.of("HEALTH_PERCENT", "ENERGY_REGENERATION_RATE"), "worn"))));

            List<RelicLibraryItemView> before = runtime.relics();
            Assertions.assertThrows(IllegalArgumentException.class,
                    () -> filter(runtime, null, List.of("HAT"), null, null, null));
            Assertions.assertThrows(IllegalArgumentException.class,
                    () -> filter(runtime, null, null, null, List.of("MADE_UP"), null));
            Assertions.assertThrows(IllegalArgumentException.class,
                    () -> filter(runtime, null, null, List.of(5), null, null));
            Assertions.assertThrows(IllegalArgumentException.class,
                    () -> filter(runtime, null, null, null, null, "broken"));
            Assertions.assertEquals(before, runtime.relics(), "filtering, valid or refused, changes nothing");
        } finally {
            runtime.destroy();
        }
    }

    private static void loadLibrary(BattleRuntime runtime) {
        runtime.addRelic(relic(101, "HEAD", "HEALTH",
                sub("CRIT_CHANCE"), sub("SPEED"), sub("ATTACK_PERCENT"), sub("BREAKING_EFFECT")));
        runtime.addRelic(relic(101, "HEAD", "HEALTH",
                sub("CRIT_CHANCE"), sub("SPEED"), sub("ATTACK_PERCENT")));
        runtime.addRelic(relic(101, "HAND", "ATTACK",
                sub("CRIT_CHANCE"), sub("SPEED"), sub("ATTACK_PERCENT")));
        runtime.addRelic(relic(114, "BODY", "CRIT_CHANCE",
                sub("CRIT_ATTACK"), sub("EFFECT_HIT_RATE"), sub("EFFECT_RESISTANCE"), sub("BREAKING_EFFECT")));
        runtime.addRelic(relic(114, "BODY", "HEALTH_PERCENT",
                sub("CRIT_CHANCE"), sub("SPEED"), sub("ATTACK_PERCENT")));
        runtime.addRelic(relic(302, "LINE", "ENERGY_REGENERATION_RATE",
                sub("SPEED"), sub("ATTACK_PERCENT"), sub("CRIT_CHANCE"), sub("BREAKING_EFFECT")));
    }

    private static RelicRequest relic(int setId, String slot, String main, SubRequest... subs) {
        return new RelicRequest(setId, slot, 5, 15, main, List.of(subs));
    }

    private static SubRequest sub(String type) {
        return new SubRequest(type, 0, 0);
    }

    private static List<RelicLibraryItemView> filter(BattleRuntime runtime, List<Integer> setIds,
                                                      List<String> slots, List<Integer> counts,
                                                      List<String> mains, String worn) {
        return runtime.filterRelics(new RelicFilterRequest(setIds, slots, counts, mains, worn));
    }

    private static RelicFilterRequest empty() {
        return new RelicFilterRequest(List.of(), List.of(), List.of(), List.of(), null);
    }

    private static List<Integer> ids(List<RelicLibraryItemView> items) {
        return items.stream().map(RelicLibraryItemView::id).toList();
    }
}

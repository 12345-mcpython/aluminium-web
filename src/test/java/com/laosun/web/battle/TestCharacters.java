package com.laosun.web.battle;

import com.laosun.web.battle.Views.CharacterView;
import com.laosun.web.battle.Views.CreateCharacterRequest;

import java.util.ArrayList;
import java.util.List;

/** Test-side shortcuts for creating independent character copies and finding them by id or template. */
final class TestCharacters {

    private TestCharacters() {
    }

    /** Creates one copy per template at the default level, returning the new character ids in the same order. */
    static List<Integer> create(BattleRuntime runtime, int... cids) {
        List<Integer> ids = new ArrayList<>();
        for (int cid : cids) {
            Views.Snapshot after = runtime.createCharacter(new CreateCharacterRequest(cid, null));
            ids.add(after.characters().getLast().id());
        }
        return List.copyOf(ids);
    }

    static int createOne(BattleRuntime runtime, int cid) {
        return create(runtime, cid).getFirst();
    }

    static int createOne(BattleRuntime runtime, int cid, int level) {
        Views.Snapshot after = runtime.createCharacter(new CreateCharacterRequest(cid, level));
        return after.characters().getLast().id();
    }

    static CharacterView byId(Views.Snapshot snapshot, int characterId) {
        return snapshot.characters().stream().filter(copy -> copy.id() == characterId).findFirst().orElseThrow();
    }

    static CharacterView partyMember(Views.Snapshot snapshot, int characterId) {
        return snapshot.loadouts().stream().filter(copy -> copy.id() == characterId).findFirst().orElseThrow();
    }
}

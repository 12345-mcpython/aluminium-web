package com.laosun.web.battle;

import com.laosun.web.battle.Views.RelicLibraryItemView;

import java.util.List;

/**
 * The settings that outlive the server: the created characters and what each wears, the party and its entrance,
 * and the enemy level, stage and relic-limit switch for the next battle.
 *
 * <p>The battle itself is not saved. A running fight belongs to the engine process that built it; this file only
 * keeps the configuration the next battle is built from and the saved relic library (including which created
 * character wears each saved piece). Characters are independent records named by their own id, not by their
 * game-data cid; the library remains the only place relic pieces live.
 */
public record PersistedBattleState(int version, List<StoredCharacter> characters, List<Integer> partyIds,
                                   Integer entrant, String entryMethod, int enemyLevel, Integer stageId,
                                   boolean unboundedRelics, List<RelicLibraryItemView> relicLibrary,
                                   int nextRelicId, int nextCharacterId) {

    /** The on-disk shape this server writes and reads. */
    public static final int CURRENT_VERSION = 3;
}

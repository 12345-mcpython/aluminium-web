package com.laosun.web.battle;

import com.laosun.web.battle.Views.LoadoutRequest;

import java.util.List;

/**
 * The settings that outlive the server: the party and what it wears, its skill levels, techniques and entrance,
 * and the enemy level, stage and relic-limit switch for the next battle.
 *
 * <p>The battle itself is not saved. A running fight belongs to the engine process that built it; this file only
 * keeps the configuration the next battle is built from.
 */
public record PersistedBattleState(int version, List<LoadoutRequest> loadouts, List<Integer> techniques,
                                   Integer entrant, String entryMethod, int enemyLevel, Integer stageId,
                                   boolean unboundedRelics) {

    /** The on-disk shape this server writes and reads. */
    public static final int CURRENT_VERSION = 1;
}

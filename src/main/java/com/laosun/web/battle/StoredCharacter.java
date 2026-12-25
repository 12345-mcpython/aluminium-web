package com.laosun.web.battle;

import com.laosun.web.battle.Views.WeaponRequest;

import java.util.Map;

/**
 * One created character. The id names this copy; cid names the game-data template it was created from, so two
 * saved characters may share a cid while keeping separate levels, light cones, relics, skills and ranks.
 *
 * @param id          this copy's stable, never-reused character id
 * @param cid         the game-data character template
 * @param level       the level it enters at
 * @param weapon      its light cone, or null for none
 * @param skillLevels skill slot name to level; the engine's declared levels are used when empty
 * @param exRank      whether its 奇缘星魂 is equipped
 * @param eidolonRank how many ordinary Eidolon ranks are active, 0-6
 * @param techniqueOn whether its technique is declared for the next battle
 */
public record StoredCharacter(int id, int cid, int level, WeaponRequest weapon,
                              Map<String, Integer> skillLevels, boolean exRank, int eidolonRank,
                              boolean techniqueOn) {
}

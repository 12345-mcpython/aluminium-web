package com.laosun.web.battle;

import java.util.List;
import java.util.Map;

/**
 * The wire shapes this front end sends. Plain records, so a snapshot is exactly what the engine said.
 */
public final class Views {

    private Views() {
    }

    /**
     * One unit, as a card.
     *
     * <p>{@code element} is a character's own element (empty for an enemy, which has none: its element is its
     * toughness type, {@code toughnessElement}). {@code weaknesses} lists what an enemy is weak to, data weaknesses
     * and effect-inserted ones together, and is empty for our own side. {@code states} and {@code stats} are already
     * worded for a reader (see {@link PlainText}).
     *
     * <p>{@code hpBars} / {@code hpBarIndex} are the monster's HP bars: only the current bar's ceiling is
     * {@code maxHp}, so a bar change reads as a full bar rather than as a heal. {@code gluttony} says whether the
     * monster carries a 贪饕 rule at all; {@code gluttonyState} is {@code NORMAL} before the first mortal hit,
     * {@code ACTIVATED} while the lock holds, and {@code DISABLED} once the suppression reached
     * {@code killThreshold} and released it. {@code gluttonyArmed} is false while the monster is in a phase the rule
     * is not armed for. {@code killMarkRatio} is the suppression progress the engine holds, in [0, 1].
     * {@code extraActions} is the monster's own per-turn allowance and {@code extraActionsLeft} what is still
     * unspent in the current turn chain.
     */
    public record UnitView(String camp, int index, String name, String nameCn, boolean dead,
                           double hp, double maxHp, double shield,
                           int hpBars, int hpBarIndex,
                           boolean gluttony, String gluttonyState, boolean gluttonyArmed,
                           double killMarkRatio, double killThreshold,
                           int extraActions, int extraActionsLeft,
                           double energy, double maxEnergy,
                           double speed, double attack, double defence,
                           int brokenTurns, boolean ultReady, List<StateView> states,
                           double toughness, double maxToughness, int toughnessBars, boolean broken,
                           String element, String toughnessElement, List<String> weaknesses,
                           List<StatView> stats, String path) {
    }

    /**
     * One row of a unit's attribute panel.
     *
     * @param key     a stable name for the row
     * @param label   the attribute, as a player would say it
     * @param value   the number; a ratio when {@code percent} is set
     * @param percent whether the value is a ratio (0.05 = 5%)
     */
    public record StatView(String key, String label, double value, boolean percent) {
    }

    /**
     * One state on a unit, in words.
     *
     * @param text   the line, already carrying its amount and how long it lasts
     * @param count  how many identical instances it stands for
     * @param debuff whether it is a negative effect
     * @param from   who put it there ("from Luocha", "itself", "battle rules")
     * @param effect what this kind of state does, in one sentence
     * @param quotes the game's own text for the rules that apply it or check for it, possibly empty
     */
    public record StateView(String text, int count, boolean debuff,
                            String from, String effect, List<String> quotes) {
    }

    /** Something a skill may be aimed at. The id is what comes back on an order. */
    public record TargetView(String id, String name) {
    }

    /**
     * One skill the acting character could use, and what it may be aimed at.
     *
     * <p>{@code element} is the skill's damage element, empty for a skill that deals none (a heal or a buff).
     */
    public record SkillView(String slot, boolean usable, String why, List<TargetView> targets,
                            String element) {
    }

    /** One place on the action axis. */
    public record AxisView(String name, boolean ours, double actionValue, double gauge) {
    }

    /** One line of the battle log. */
    public record LogView(int turn, String actor, String side, String action) {
    }

    /**
     * One party member's technique switch, for the settings screen.
     *
     * @param cid  the character's id
     * @param name its name, as the camps draw it
     * @param on   whether its technique is declared for the next battle
     */
    public record TechniqueView(int characterId, int cid, String name, String nameCn, boolean on, String path) {
    }

    /**
     * One stage of an endgame entry, or of its Starward variant.
     *
     * @param name   the display name
     * @param nodes  the stage ids, in node order
     * @param rounds the game's round limit, or {@code null}
     * @param buffs  the stage's MazeBuff texts
     */
    public record StarwardView(String name, List<Integer> nodes, Integer rounds, List<EffectView> effects) {
    }

    /**
     * One stage effect the catalog attaches to a stage.
     *
     * @param key      the project-internal effect key (also the rule file's name)
     * @param name     its Chinese name, possibly empty when the game's text table has none
     * @param desc     its effect text
     * @param modelled whether the project's trigger DSL models this effect
     */
    public record EffectView(String key, String name, String desc, boolean modelled) {
    }

    /**
     * One difficulty / floor of an endgame mode.
     *
     * @param id       the entry id
     * @param name     its display name
     * @param nodes    stage ids of its normal nodes
     * @param starward its Starward variant, or {@code null} when it has none
     * @param rounds   the round limit, or {@code null}
     * @param effects  the stage's effect texts
     */
    public record EndgameEntryView(int id, String name, List<Integer> nodes, StarwardView starward,
                                   Integer rounds, List<EffectView> effects) {
    }

    /** One season / period of an endgame mode. */
    public record EndgameSeasonView(int id, List<EndgameEntryView> entries) {
    }

    /** One endgame mode: Chaos Memory, Pure Fiction, Apocalyptic Shadow or Anomaly Arbitration. */
    public record EndgameModeView(String id, String name, String english, boolean starward,
                                  List<EndgameSeasonView> seasons) {
    }

    /** The whole endgame catalog the stage picker reads. */
    public record EndgameView(List<EndgameModeView> modes) {
    }

    /** Chooses the stage for the next battle, or {@code null} for the demo battle. */
    public record StageRequest(Integer stageId) {
    }

    /**
     * One stat a light cone or a set bonus grants, as the engine applies it.
     *
     * @param attribute the attribute, by enum name
     * @param label     the attribute, as a player would say it
     * @param value     the amount; a ratio when {@code percent} is set
     * @param percent   whether the value is a ratio (0.12 = 12%)
     */
    public record GrantView(String attribute, String label, double value, boolean percent) {
    }

    /** One superimposition rank of a light cone: its own description, with that rank's numbers filled in. */
    public record WeaponRankView(int rank, String description, List<GrantView> grants) {
    }

    /**
     * A light cone in the catalog.
     *
     * <p>{@code health} / {@code attack} / {@code defence} are the level-1 base values; the level scaling is the
     * engine's, so a screen that wants the worn numbers asks for a preview instead of repeating the formula.
     */
    public record WeaponCatalogView(int id, String name, String nameCn, String type, int rarity,
                                    double health, double attack, double defence, List<WeaponRankView> ranks) {
    }

    /**
     * One piece a relic set comes in.
     *
     * @param slot     the slot it occupies, by enum name
     * @param slotCn   the data's own Chinese label for the part
     * @param rarity   the highest star rating this piece comes in
     * @param maxLevel the highest upgrade level this piece comes in
     */
    public record SetPartView(String slot, String slotCn, Integer rarity, Integer maxLevel) {
    }

    /**
     * One bonus of a relic set.
     *
     * @param require    how many pieces it needs
     * @param desc       the bonus, with the data's own parameters filled in
     * @param ability    whether it is (also) a named ability rather than plain stats
     * @param unmodelled the engine's own reason when that ability is one its vocabulary cannot express, else null
     * @param grants     the stats the bonus grants
     */
    public record SetEffectView(int require, String desc, boolean ability, String unmodelled,
                                List<GrantView> grants) {
    }

    /** A relic set in the catalog. */
    public record SetCatalogView(int id, String name, String nameCn, boolean planar,
                                 List<SetPartView> parts, List<SetEffectView> effects) {
    }

    /**
     * Everything the equipment screen offers.
     *
     * @param weapons        every light cone the engine knows
     * @param sets           every relic set the engine knows
     * @param slots          the six slots, by enum name
     * @param slotNames      the data's own Chinese label per slot
     * @param mainAttributes star to slot to the main attributes that slot may carry at that star
     * @param subAttributes  the sub-attribute pool
     * @param attributes     attribute enum name to the word a player would use
     * @param pathNames      a light cone's `type` to the path's Chinese name, as the engine's own Path table
     *                       spells it; a type the table does not name is left out
     */
    public record EquipmentView(List<WeaponCatalogView> weapons, List<SetCatalogView> sets,
                                List<String> slots, Map<String, String> slotNames,
                                Map<Integer, Map<String, List<String>>> mainAttributes,
                                List<String> subAttributes, Map<String, String> attributes,
                                Map<String, String> pathNames) {
    }

    /** One affix of a built relic, with the value the engine computed for it. */
    public record AffixView(String attribute, String label, double value, boolean percent, int promoteLevel) {
    }

    /** One relic piece as the engine built it. */
    public record RelicPreview(String slot, int setId, int star, int level, AffixView main,
                               List<AffixView> subs) {
    }

    /** The light cone as the engine built it. */
    public record WeaponPreview(int id, String name, String nameCn, int level, boolean promoted, int rank,
                                double health, double attack, double defence, String description,
                                List<GrantView> grants) {
    }

    /** One set bonus the worn pieces actually satisfy. */
    public record EffectPreview(int setId, String setName, String setNameCn, int require, String desc,
                                boolean ability, String unmodelled, List<GrantView> grants) {
    }

    /**
     * What a loadout comes to, built by the engine itself.
     *
     * <p>Nothing here is recalculated by this server: the character, its light cone and its relics are built by
     * the same calls a battle uses, so the numbers on the equipment screen are the numbers the fight will use.
     */
    public record PreviewView(int cid, String name, int level, List<StatView> stats,
                              WeaponPreview weapon, List<RelicPreview> relics, List<EffectPreview> effects) {
    }

    /** One sub-attribute of a relic, as it comes back on a snapshot. */
    public record SubView(String type, int promoteLevel, int attributeLevel) {
    }

    /**
     * One saved relic in the library. The engine fields keep their own names and units; the library adds only
     * an identity and the party member currently wearing it.
     *
     * @param id         the library's stable identity for this piece
     * @param equippedBy the character id wearing it, or null when it is not equipped
     */
    public record RelicLibraryItemView(int id, int setId, String slot, int star, int level, String main,
                                      List<SubView> subs, Integer equippedBy) {
    }

    /**
     * One created character, whether or not it is currently in the party. The id names this saved copy; the cid
     * names only the game-data template, which several independent copies may share.
     */
    public record CharacterView(int id, int cid, int level, Integer weaponId, Integer weaponLevel,
                                boolean weaponPromoted, Integer weaponRank, List<Integer> relicIds,
                                Map<String, Integer> skillLevels, boolean exRank, int eidolonRank,
                                String name, String nameCn, boolean inParty, boolean techniqueOn, String path) {
    }

    /** One party member's equippable 奇缘星魂, for the settings screen. */
    public record ExRankChoiceView(int characterId, int cid, String name, String nameCn, String rankName,
                                   String rankDesc, boolean on, String path) {
    }

    /**
     * One character that can be picked, with the Chinese name its data states.
     *
     * @param id      the engine's character id
     * @param name    its English name, the one the camps and the battle log draw
     * @param nameCn  its Chinese name, or an empty string when the data states none
     * @param element its element, upper-cased for the row
     * @param rarity  4 or 5 stars, as the content states
     */
    public record RosterView(int id, String name, String nameCn, String element, int rarity, String path) {
    }

    /**
     * The whole screen, in one piece.
     *
     * <p>{@code phase} says where the fight stands: {@code IDLE} (no battle is open), {@code ARMED} (a battle is
     * open but not started, so nothing has been built yet), {@code RUNNING}, or {@code OVER} (finished, and about to
     * be destroyed). {@code locked} is the same thing said as a rule: the party, the equipment, the skill levels
     * and the settings may not change while a battle is running or finished.
     *
     * <p>{@code freeTurn} says the turn {@code nextActor} is about to take spends no action value -- an extra turn or
     * an inserted action -- and {@code extraTurn} narrows that to the extra turn the game names, so a screen can
     * word the two apart instead of calling both the same thing.
     */
    public record Snapshot(String status, boolean over, boolean started,
                           boolean awaitingOrders, boolean hasOrders,
                           int round, int turnsTaken, int skillPoints, int maxSkillPoints,
                           String nextActor, String lastActor, String lastAction, String notice,
                           List<UnitView> party, List<UnitView> enemies, List<UnitView> summons,
                           List<AxisView> axis, List<SkillView> skills, List<Integer> ultReady,
                           List<LogView> log, List<LogView> opening, int trimmed, String filter,
                           List<Integer> partyIds, int maxMembers,
                           List<TechniqueView> techniques, Integer entrant, String entryMethod,
                           int enemyLevel, List<Integer> enemyLevels,
                           List<CharacterView> loadouts, boolean unboundedRelics,
                           List<CharacterView> characters,
                           List<ExRankChoiceView> exRanks,
                           String phase, boolean locked,
                           Integer stageId, int wave, int waveCount,
                           Integer roundLimit, Integer roundsLeft, boolean freeTurn, boolean extraTurn,
                           List<RelicLibraryItemView> relicLibrary, String seed) {
    }

    /**
     * One skill of a character, as the engine's own skill table states it.
     *
     * @param slot      the slot it fills, by enum name, or null for a data row no slot names
     * @param slotLabel the slot, as a player would say it
     * @param dataSlot  the row's own key in {@code skills.json}
     * @param equipped  whether the built character carries it (a technique is attached when a battle starts)
     * @param name      the data's English name
     * @param nameCn    the data's Chinese name
     * @param attackType the data's own {@code attack_type}
     * @param category  the engine's reading of that attack type
     * @param effect    the engine's effect classification
     * @param element   the damage element, or empty for a skill that deals none
     * @param level     the level the row is read at
     * @param maxLevel  how many parameter rows the data has
     * @param description the data's own description, with that level's numbers filled in
     * @param params    that level's parameter row
     * @param stanceSingle toughness one hit removes from the main target
     * @param stanceAll    toughness one hit removes from every target
     * @param stanceSpread toughness one hit removes from the neighbours
     * @param spNeed    the ultimate's activation threshold, when the row states one
     * @param spBase    the energy the row says the skill grants, when it states one
     * @param bpAdd     the skill points the row says the skill adds, when it states one
     */
    public record SkillRowView(String slot, String slotLabel, int dataSlot, boolean equipped,
                               String name, String nameCn, String attackType, String category,
                               String effect, String element,
                               int level, int maxLevel, String description, List<Double> params,
                               int stanceSingle, int stanceAll, int stanceSpread,
                               Double spNeed, Double spBase, Double bpAdd) {
    }

    /** Every skill one character has, read from the engine's own skill table. */
    public record SkillBookView(int cid, String name, int level, List<SkillRowView> skills) {
    }

    /** One character's kit at stated skill levels; a null or empty map means the levels the content declares. */
    public record SkillLevelsRequest(int cid, Map<String, Integer> skillLevels) {
    }

    public record AdvanceRequest(Boolean auto) {
    }

    public record OrderRequest(String slot, String target) {
    }

    public record MemberRequest(int member) {
    }

    public record TechniqueRequest(int characterId) {
    }

    /** Switches one party member's 奇缘星魂 for the next battle. */
    public record ExRankRequest(int characterId, boolean on) {
    }

    /** Sets one party member's ordinary Eidolon rank (0-6) for the next battle. */
    public record EidolonRequest(int characterId, int rank) {
    }

    /** Chooses the teammate who actually enters and whether by technique or map basic attack. */
    public record EntryRequest(Integer characterId, String method) {
    }

    /**
     * A new party for the NEXT battle.
     *
     * @param ids        the party, in slot order
     * @param techniques the ids whose technique is declared, or null for every member
     */
    public record PartyRequest(List<Integer> ids, List<Integer> techniques) {
    }

    /**
     * The skill levels the NEXT battle is built at.
     *
     * @param levels character id to slot to level; a character left out keeps the levels it already has
     */
    public record LevelsRequest(Map<Integer, Map<String, Integer>> levels) {
    }

    /** A light cone, as a request. */
    public record WeaponRequest(int id, int level, boolean promoted, int rank) {
    }

    /** One sub-attribute, as a request. */
    public record SubRequest(String type, int promoteLevel, int attributeLevel) {
    }

    /** One relic piece, as a request. */
    public record RelicRequest(int setId, String slot, int star, int level, String main, List<SubRequest> subs) {
    }

    /**
     * A combined relic-library filter. Values in one list are alternatives; non-empty lists all apply
     * together. Null or empty means no restriction for that criterion.
     *
     * @param setIds    matching set ids
     * @param slots     matching engine slot names, e.g. HEAD, HAND, BODY, BOOT, BALL, LINE
     * @param subCounts matching exact counts of sub-attributes, 0-4
     * @param mainStats matching main-attribute enum names, e.g. HEALTH, ATTACK_PERCENT
     * @param worn      {@code worn}, {@code free}, or null/{@code all} for either
     */
    public record RelicFilterRequest(List<Integer> setIds, List<String> slots, List<Integer> subCounts,
                                     List<String> mainStats, String worn) {
    }

    /** The saved relics a page wants engine previews for in one batch. */
    public record RelicPreviewsRequest(List<Integer> ids) {
    }

    /**
     * One created character and its non-relic fields, as a request; a null level means the picked level.
     * Relics are not accepted here: they exist only in the relic library and are equipped through its commands.
     *
     * @param characterId the created character to update
     * @param eidolonRank how many ordinary Eidolon ranks are active, 0-6; null means none
     */
    public record LoadoutRequest(int characterId, Integer level, WeaponRequest weapon,
                                  Map<String, Integer> skillLevels, Boolean exRank, Integer eidolonRank) {
    }

    /** Equips a saved relic on one created character for the next battle. */
    public record EquipRelicRequest(Integer characterId) {
    }

    /**
     * Creates one independent copy of a game-data character. A null level uses the engine's picked level.
     *
     * @param cid   the game-data character template
     * @param level the new copy's level, or null for the picked level
     */
    public record CreateCharacterRequest(int cid, Integer level) {
    }

    /**
     * A setting; a null field leaves that setting alone.
     *
     * @param enemyLevel      the level the next battle's enemies are built at
     * @param unboundedRelics whether a relic may break the game's own limits (its main attribute levelled past
     *                        the relic's cap, its sub-attributes promoted more than five times in total, or a
     *                        sub-attribute levelled past twelve); off by default
     */
    public record SettingsRequest(Integer enemyLevel, Boolean unboundedRelics) {
    }
}

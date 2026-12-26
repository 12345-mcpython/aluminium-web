package com.laosun.web.battle;

import com.laosun.aluminium.content.Constant;
import com.laosun.aluminium.content.GameData;
import com.laosun.aluminium.data.TriggerTables;
import com.laosun.aluminium.entity.Character;
import com.laosun.aluminium.enums.SkillCategory;
import com.laosun.aluminium.enums.SkillEffectType;
import com.laosun.aluminium.enums.SkillType;
import com.laosun.aluminium.model.Translate;
import com.laosun.core.BattleSession;
import com.laosun.core.MemospriteLevels;
import com.laosun.web.battle.Views.SkillBookView;
import com.laosun.web.battle.Views.SkillRowView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One character's whole kit, read from the engine's own skill table.
 *
 * <p>The rows come from {@code GameData.skills()} -- the same table the battle reads its multipliers from -- and
 * the level each row is shown at is the one the built character resolves through
 * {@link com.laosun.aluminium.entity.CanHit#skillLevel}. A screen that listed the data's raw text and let the reader
 * guess the numbers would be a second, weaker copy of what the engine already answers.
 */
final class SkillBook {

    private SkillBook() {
    }

    /**
     * The kit of one character.
     *
     * @param cid the character
     * @return every data row the character has, in slot order
     */
    static SkillBookView of(int cid) {
        return of(cid, null);
    }

    /**
     * The kit of one character built at the stated skill levels.
     *
     * @param cid    the character
     * @param levels slot to level, or {@code null} for the levels the content declares
     * @return every data row the character has, in slot order
     */
    static SkillBookView of(int cid, Map<SkillType, Integer> levels) {
        Character hero = BattleSession.characterOf(
                new BattleSession.Loadout(cid, BattleSession.pickedLevel(), null, List.of()), levels);
        boolean enhanced = GameData.DEFAULT.triggerTables().of(cid).isEnhancedSkills();
        Map<Integer, com.laosun.aluminium.model.Skill> rows =
                GameData.DEFAULT.skillsFor(cid, enhanced).get(cid);
        Map<SkillType, Integer> declared = TriggerTables.skillLevels(cid);
        Map<SkillType, com.laosun.aluminium.skill.Skill> carried = hero.getSkills();

        Map<Integer, SkillType> slotOf = new LinkedHashMap<>();
        Constant.SKILL_SLOT.forEach((type, dataSlot) -> slotOf.put(dataSlot, type));

        List<SkillRowView> skills = new ArrayList<>();
        if (rows != null) {
            rows.keySet().stream().sorted().forEach(dataSlot -> {
                com.laosun.aluminium.model.Skill row = rows.get(dataSlot);
                if (row == null) {
                    return;
                }
                SkillType type = slotOf.get(dataSlot);
                SkillType sharedSlot = sharedSlot(type, row);
                com.laosun.aluminium.skill.Skill installed = sharedSlot == null ? null : carried.get(sharedSlot);
                int rowsCount = row.paramList() == null ? 0 : row.paramList().size();
                boolean enhancedForm = type == SkillType.ENHANCED_BASIC || (type == null && sharedSlot != null);
                int level = installed != null
                        ? hero.skillLevel(installed)
                        : requestedLevel(levels, sharedSlot, declared);
                if (!enhancedForm && rowsCount > 0) {
                    level = Math.max(1, Math.min(level, rowsCount));
                }
                int paramLevel = rowsCount == 0 ? 1 : Math.max(1, Math.min(level, rowsCount));
                List<Double> params = rowsCount == 0 ? List.of() : row.paramList().get(paramLevel - 1);
                int maxLevel = rowsCount;
                if (enhancedForm && installed != null && installed.getData() != null
                        && installed.getData().getSkills() != null) {
                    maxLevel = installed.getData().getSkills().size();
                }
                SkillEffectType effect = row.skillEffect() == null ? null
                        : SkillEffectType.fromString(row.skillEffect());
                skills.add(new SkillRowView(
                        sharedSlot == null ? null : sharedSlot.name(),
                        type == null ? "" : PlainText.skillName(type),
                        dataSlot,
                        installed != null,
                        english(row.name()), chinese(row.name()),
                        row.attackType() == null ? "" : row.attackType(),
                        SkillCategory.fromString(row.attackType()).name(),
                        effect == null ? (row.skillEffect() == null ? "" : row.skillEffect()) : effect.name(),
                        row.element() == null ? "" : row.element().getElementName(),
                        level, maxLevel,
                        GameText.fill(chinese(row.skillIntroduction()), params),
                        params == null ? List.of() : List.copyOf(params),
                        row.stanceList() == null ? 0 : row.stanceList().single(),
                        row.stanceList() == null ? 0 : row.stanceList().all(),
                        row.stanceList() == null ? 0 : row.stanceList().spread(),
                        row.spNeed(), row.spBase(), row.bpAdd()));
            });
        }
        Map<SkillType, Integer> memospriteBases = MemospriteLevels.baseLevels(cid);
        Map<SkillType, Integer> memospriteMaximums = MemospriteLevels.maxLevels(cid);
        for (SkillType kind : List.of(SkillType.SUMMON_SKILL, SkillType.SUMMON_TALENT)) {
            Integer base = memospriteBases.get(kind);
            if (base == null) {
                continue;
            }
            int top = memospriteMaximums.getOrDefault(kind, 0);
            int level = levels == null || levels.get(kind) == null ? base : levels.get(kind);
            boolean art = kind == SkillType.SUMMON_SKILL;
            skills.add(new SkillRowView(
                    kind.name(),
                    PlainText.skillName(kind),
                    art ? -1 : -2,
                    true,
                    "",
                    art ? "忆灵技等级" : "忆灵天赋等级",
                    "", kind.name(), "", "",
                    level, top,
                    art ? "作用于该角色忆灵的主动技能（忆灵技）等级。"
                            : "作用于该角色忆灵的被动技能（忆灵天赋）等级。",
                    List.of(), 0, 0, 0, null, null, null));
        }
        return new SkillBookView(cid, hero.getName(), hero.getLevel(), List.copyOf(skills));
    }

    /**
     * The character slot whose level a row shares. Enhanced forms keep the level of the slot they replace;
     * rows the engine addresses only by data slot still name their base kind through their data attack type.
     */
    private static SkillType sharedSlot(SkillType type, com.laosun.aluminium.model.Skill row) {
        if (type == SkillType.ENHANCED_BASIC) {
            return SkillType.COMMON;
        }
        if (type != null) {
            return type;
        }
        if (row.attackType() == null) {
            return null;
        }
        return switch (row.attackType()) {
            case "Normal" -> SkillType.COMMON;
            case "BPSkill" -> SkillType.SKILL;
            case "Ultra" -> SkillType.ULTRA;
            default -> null;
        };
    }

    private static int requestedLevel(Map<SkillType, Integer> levels, SkillType slot,
                                      Map<SkillType, Integer> declared) {
        if (slot == null) {
            return 1;
        }
        if (levels != null) {
            Integer stated = levels.get(slot);
            if (stated != null) {
                return stated;
            }
            if (slot == SkillType.COMMON) {
                stated = levels.get(SkillType.ENHANCED_BASIC);
                if (stated != null) {
                    return stated;
                }
            }
        }
        return declared.getOrDefault(slot, 1);
    }

    private static String english(Translate text) {
        if (text == null) {
            return "";
        }
        return text.english() == null ? "" : text.english();
    }

    private static String chinese(Translate text) {
        if (text == null) {
            return "";
        }
        return text.chinese() == null ? "" : text.chinese();
    }
}

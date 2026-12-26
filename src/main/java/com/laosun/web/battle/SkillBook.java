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
        Map<Integer, com.laosun.aluminium.model.Skill> rows = GameData.DEFAULT.skills().get(cid);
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
                com.laosun.aluminium.skill.Skill installed = type == null ? null : carried.get(type);
                int rowsCount = row.paramList() == null ? 0 : row.paramList().size();
                int level = installed != null
                        ? hero.skillLevel(installed)
                        : type == null ? 1 : declared.getOrDefault(type, 1);
                if (rowsCount > 0) {
                    level = Math.max(1, Math.min(level, rowsCount));
                }
                List<Double> params = rowsCount == 0 ? List.of() : row.paramList().get(level - 1);
                SkillEffectType effect = row.skillEffect() == null ? null
                        : SkillEffectType.fromString(row.skillEffect());
                skills.add(new SkillRowView(
                        type == null ? null : type.name(),
                        type == null ? "" : PlainText.skillName(type),
                        dataSlot,
                        installed != null,
                        english(row.name()), chinese(row.name()),
                        row.attackType() == null ? "" : row.attackType(),
                        SkillCategory.fromString(row.attackType()).name(),
                        effect == null ? (row.skillEffect() == null ? "" : row.skillEffect()) : effect.name(),
                        row.element() == null ? "" : row.element().getElementName(),
                        level, rowsCount,
                        GameText.fill(chinese(row.skillIntroduction()), params),
                        params == null ? List.of() : List.copyOf(params),
                        row.stanceList() == null ? 0 : row.stanceList().single(),
                        row.stanceList() == null ? 0 : row.stanceList().all(),
                        row.stanceList() == null ? 0 : row.stanceList().spread(),
                        row.spNeed(), row.spBase(), row.bpAdd()));
            });
        }
        return new SkillBookView(cid, hero.getName(), hero.getLevel(), List.copyOf(skills));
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

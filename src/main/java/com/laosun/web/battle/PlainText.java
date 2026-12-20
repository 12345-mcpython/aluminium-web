package com.laosun.web.battle;

import com.laosun.aluminium.buff.AbsorbBuff;
import com.laosun.aluminium.buff.AbstractBuff;
import com.laosun.aluminium.buff.BoostDamageBuff;
import com.laosun.aluminium.buff.ClassResistBuff;
import com.laosun.aluminium.buff.ControlBuff;
import com.laosun.aluminium.buff.DebuffShieldBuff;
import com.laosun.aluminium.buff.DeferredDeathBuff;
import com.laosun.aluminium.buff.DotBuff;
import com.laosun.aluminium.buff.ReductionBuff;
import com.laosun.aluminium.buff.RegenBuff;
import com.laosun.aluminium.buff.ShieldBuff;
import com.laosun.aluminium.buff.SkillSwapBuff;
import com.laosun.aluminium.buff.SpeedBoostBuff;
import com.laosun.aluminium.buff.StackBuff;
import com.laosun.aluminium.buff.StateBuff;
import com.laosun.aluminium.buff.StatModifierBuff;
import com.laosun.aluminium.buff.StunBuff;
import com.laosun.aluminium.buff.SuperBreakBuff;
import com.laosun.aluminium.buff.TauntBuff;
import com.laosun.aluminium.buff.ToughnessBoostBuff;
import com.laosun.aluminium.buff.VulnerabilityBuff;
import com.laosun.aluminium.content.Constant;
import com.laosun.aluminium.entity.CanHit;
import com.laosun.aluminium.entity.Character;
import com.laosun.aluminium.enums.AttributeType;
import com.laosun.aluminium.enums.DamageElement;
import com.laosun.aluminium.enums.DebuffClass;
import com.laosun.aluminium.enums.SkillType;
import com.laosun.aluminium.model.DoubleValue;
import com.laosun.web.battle.Views.StateView;
import com.laosun.web.battle.Views.StatView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The screen's own words for what the engine holds: the attribute names, and one readable line per state with
 * where it came from and what it does.
 *
 * <p>The engine speaks in identities ({@code char:1203/barrier}, {@code sys:technique}) and class names
 * ({@code VulnerabilityBuff}). A reader wants the game's words, so every state name comes from {@link StateBook},
 * which reads the engine's own declaration table and the rule files' quoted game text. Nothing here invents a
 * translation: an identity the table does not declare is shown as it is, and an {@code internal:} one (the
 * project's own bookkeeping counters, which the table itself says carry no display meaning) is left out.
 */
final class PlainText {

    private PlainText() {
    }

    /**
     * The battle model's own states, which no rule file explains because the engine itself puts them on.
     * A character's states are explained by the rules quoted around them instead.
     */
    private static final Map<String, String> BATTLE_STATES = Map.of(
            "sys:technique", "战斗开始前施放的秘技已生效，开局时由技能检查",
            "sys:shield", "护盾，优先抵消受到的伤害",
            "break:weakness", "韧性被击破，处于击破状态");

    private static final Map<AttributeType, String> ATTRIBUTES = Map.ofEntries(
            Map.entry(AttributeType.HEALTH, "生命上限"),
            Map.entry(AttributeType.DEFENCE, "防御"),
            Map.entry(AttributeType.ATTACK, "攻击"),
            Map.entry(AttributeType.SPEED, "速度"),
            Map.entry(AttributeType.HEALTH_PERCENT, "生命百分比"),
            Map.entry(AttributeType.DEFENCE_PERCENT, "防御百分比"),
            Map.entry(AttributeType.ATTACK_PERCENT, "攻击百分比"),
            Map.entry(AttributeType.SPEED_PERCENT, "速度百分比"),
            Map.entry(AttributeType.CRIT_CHANCE, "暴击率"),
            Map.entry(AttributeType.CRIT_ATTACK, "暴击伤害"),
            Map.entry(AttributeType.CRIT_DAMAGE_TAKEN, "承受暴击伤害"),
            Map.entry(AttributeType.EFFECT_HIT_RATE, "效果命中"),
            Map.entry(AttributeType.EFFECT_RESISTANCE, "效果抵抗"),
            Map.entry(AttributeType.FATIGUE_RATIO, "虚弱"),
            Map.entry(AttributeType.MINIMUM_FATIGUE_RATIO, "虚弱下限"),
            Map.entry(AttributeType.OUTGOING_HEALING_BOOST, "治疗量加成"),
            Map.entry(AttributeType.HEAL_TAKEN_RATIO, "受治疗加成"),
            Map.entry(AttributeType.BREAKING_EFFECT, "击破特攻"),
            Map.entry(AttributeType.BREAK_DAMAGE_BOOST, "击破伤害提高"),
            Map.entry(AttributeType.ALL_TYPE_RESISTANCE, "全属性抗性"),
            Map.entry(AttributeType.ENERGY_REGENERATION_RATE, "能量恢复效率"),
            Map.entry(AttributeType.PHYSICAL_DAMAGE_BOOST, "物理属性伤害提高"),
            Map.entry(AttributeType.FIRE_DAMAGE_BOOST, "火属性伤害提高"),
            Map.entry(AttributeType.ICE_DAMAGE_BOOST, "冰属性伤害提高"),
            Map.entry(AttributeType.THUNDER_DAMAGE_BOOST, "雷属性伤害提高"),
            Map.entry(AttributeType.WIND_DAMAGE_BOOST, "风属性伤害提高"),
            Map.entry(AttributeType.QUANTUM_DAMAGE_BOOST, "量子属性伤害提高"),
            Map.entry(AttributeType.IMAGINARY_DAMAGE_BOOST, "虚数属性伤害提高"),
            Map.entry(AttributeType.DAMAGE_PENETRATION, "全属性抗性穿透"),
            Map.entry(AttributeType.DEFENCE_IGNORE, "无视防御"),
            Map.entry(AttributeType.ALL_DAMAGE_TYPE_BOOST, "全属性伤害提高"),
            Map.entry(AttributeType.FINAL_DAMAGE_BOOST, "最终伤害提高"),
            Map.entry(AttributeType.COMBO_DAMAGE_BOOST, "连携伤害提高"),
            Map.entry(AttributeType.BASE_DAMAGE_MULTI_RATIO, "基础伤害倍率"),
            Map.entry(AttributeType.MONSTER_DAMAGE_TAKEN, "承受伤害提高"),
            Map.entry(AttributeType.PHYSICAL_DAMAGE_ABSORB, "物理伤害吸收"),
            Map.entry(AttributeType.FIRE_DAMAGE_ABSORB, "火属性伤害吸收"),
            Map.entry(AttributeType.ICE_DAMAGE_ABSORB, "冰属性伤害吸收"),
            Map.entry(AttributeType.THUNDER_DAMAGE_ABSORB, "雷属性伤害吸收"),
            Map.entry(AttributeType.WIND_DAMAGE_ABSORB, "风属性伤害吸收"),
            Map.entry(AttributeType.QUANTUM_DAMAGE_ABSORB, "量子属性伤害吸收"),
            Map.entry(AttributeType.IMAGINARY_DAMAGE_ABSORB, "虚数属性伤害吸收"),
            Map.entry(AttributeType.FOLLOW_UP_DAMAGE_BOOST, "追加攻击伤害提高"),
            Map.entry(AttributeType.MEMOSPRITE_DAMAGE_BOOST, "忆灵伤害提高"),
            Map.entry(AttributeType.ELATION_DAMAGE_BOOST, "欢愉度"),
            Map.entry(AttributeType.ELATION_DAMAGE_AMP, "增笑"),
            Map.entry(AttributeType.BASIC_ATTACK_DAMAGE_BOOST, "普攻伤害提高"),
            Map.entry(AttributeType.SKILL_DAMAGE_BOOST, "战技伤害提高"),
            Map.entry(AttributeType.ULTIMATE_DAMAGE_BOOST, "终结技伤害提高"),
            Map.entry(AttributeType.DOT_DAMAGE_BOOST, "持续伤害提高"),
            Map.entry(AttributeType.SHIELD_BOOST, "护盾量提高"),
            Map.entry(AttributeType.AGGRO_ADDED_RATIO, "受击概率提高"),
            Map.entry(AttributeType.RESISTANCE_REDUCTION, "全属性抗性降低"),
            Map.entry(AttributeType.RESISTANCE_REDUCTION_PHYSICAL, "物理属性抗性降低"),
            Map.entry(AttributeType.RESISTANCE_REDUCTION_FIRE, "火属性抗性降低"),
            Map.entry(AttributeType.RESISTANCE_REDUCTION_ICE, "冰属性抗性降低"),
            Map.entry(AttributeType.RESISTANCE_REDUCTION_THUNDER, "雷属性抗性降低"),
            Map.entry(AttributeType.RESISTANCE_REDUCTION_WIND, "风属性抗性降低"),
            Map.entry(AttributeType.RESISTANCE_REDUCTION_QUANTUM, "量子属性抗性降低"),
            Map.entry(AttributeType.RESISTANCE_REDUCTION_IMAGINARY, "虚数属性抗性降低"),
            Map.entry(AttributeType.DAMAGE_PENETRATION_PHYSICAL, "物理属性抗性穿透"),
            Map.entry(AttributeType.DAMAGE_PENETRATION_FIRE, "火属性抗性穿透"),
            Map.entry(AttributeType.DAMAGE_PENETRATION_ICE, "冰属性抗性穿透"),
            Map.entry(AttributeType.DAMAGE_PENETRATION_THUNDER, "雷属性抗性穿透"),
            Map.entry(AttributeType.DAMAGE_PENETRATION_WIND, "风属性抗性穿透"),
            Map.entry(AttributeType.DAMAGE_PENETRATION_QUANTUM, "量子属性抗性穿透"),
            Map.entry(AttributeType.DAMAGE_PENETRATION_IMAGINARY, "虚数属性抗性穿透"),
            Map.entry(AttributeType.WEAKNESS_BREAK_EFFICIENCY, "弱点击破效率"),
            Map.entry(AttributeType.ELATION_SKILL_DAMAGE_BOOST, "欢愉技伤害倍率"),
            Map.entry(AttributeType.ELATION_CONVERTED_DAMAGE_BOOST, "欢愉转化伤害倍率"));

    /**
     * The panel every unit shows: the attributes a player reads before deciding, in a fixed order.
     *
     * @param unit the unit
     * @return the rows, never empty
     */
    static List<StatView> stats(CanHit unit) {
        List<StatView> rows = new ArrayList<>();
        rows.add(new StatView("health", attribute(AttributeType.HEALTH), value(unit, AttributeType.HEALTH), false));
        rows.add(new StatView("attack", attribute(AttributeType.ATTACK), value(unit, AttributeType.ATTACK), false));
        rows.add(new StatView("defence", attribute(AttributeType.DEFENCE), value(unit, AttributeType.DEFENCE), false));
        rows.add(new StatView("speed", attribute(AttributeType.SPEED), value(unit, AttributeType.SPEED), false));
        rows.add(new StatView("crit_chance", attribute(AttributeType.CRIT_CHANCE), value(unit, AttributeType.CRIT_CHANCE), true));
        rows.add(new StatView("crit_attack", attribute(AttributeType.CRIT_ATTACK), value(unit, AttributeType.CRIT_ATTACK), true));
        rows.add(new StatView("effect_hit_rate", attribute(AttributeType.EFFECT_HIT_RATE), value(unit, AttributeType.EFFECT_HIT_RATE), true));
        rows.add(new StatView("effect_resistance", attribute(AttributeType.EFFECT_RESISTANCE), value(unit, AttributeType.EFFECT_RESISTANCE), true));
        rows.add(new StatView("breaking_effect", attribute(AttributeType.BREAKING_EFFECT), value(unit, AttributeType.BREAKING_EFFECT), true));
        rows.add(new StatView("energy_regeneration_rate", attribute(AttributeType.ENERGY_REGENERATION_RATE), value(unit, AttributeType.ENERGY_REGENERATION_RATE), true));
        return List.copyOf(rows);
    }

    /**
     * What is on a unit, one readable line per distinct state, identical lines merged with a count.
     *
     * <p>Identical lines are merged because this engine keeps one instance per layer: six layers of one counter are
     * six buffs, and six identical rows say less than one row that says how many.
     *
     * @param unit the unit
     * @return the rows in first-appearance order
     */
    static List<StateView> states(CanHit unit) {
        Map<String, StateView> rows = new LinkedHashMap<>();
        for (AbstractBuff buff : unit.getBuffManager().activeBuffs()) {
            String text = line(buff);
            if (text == null) {
                continue;
            }
            String identity = identityOf(buff);
            StateView seen = rows.get(text);
            if (seen != null) {
                rows.put(text, new StateView(text, seen.count() + 1, seen.debuff(),
                        seen.from(), seen.effect(), seen.quotes()));
                continue;
            }
            CanHit applier = buff.getSource() == null ? unit : buff.getSource();
            rows.put(text, new StateView(text, 1, buff.isDebuff(),
                    from(buff, unit, identity), effect(buff, identity),
                    StateBook.quotes(identity, cidOf(applier))));
        }
        return List.copyOf(rows.values());
    }

    /**
     * One state as a reader would say it, or {@code null} when it is bookkeeping that has no display meaning.
     *
     * <p>Every amount printed here comes from the engine's own getter. The few classes that expose no getter for
     * their magnitude (a speed boost, a damage boost, a vulnerability) are named without a number rather than
     * guessed at.
     *
     * @param buff the state
     * @return the line, or null to leave it out
     */
    private static String line(AbstractBuff buff) {
        StringBuilder out = new StringBuilder();
        if (buff instanceof ShieldBuff shield) {
            out.append("护盾 ").append(whole(shield.getAmount()));
        } else if (buff instanceof DebuffShieldBuff guard) {
            out.append("抵挡负面效果 ").append(guard.charges()).append(" 次");
        } else if (buff instanceof ControlBuff control) {
            out.append(control.getControl().display());
            if (control.getDotDamage() > 0) {
                out.append("，每回合伤害 ").append(whole(control.getDotDamage()));
            }
        } else if (buff instanceof ClassResistBuff resist) {
            out.append("抵抗").append(debuffClass(resist.getKind())).append("负面状态 ").append(percent(resist.getPercent()));
        } else if (buff instanceof StatModifierBuff modifier) {
            out.append(attribute(modifier.getAttribute())).append(' ').append(delta(modifier));
        } else if (buff instanceof DotBuff dot) {
            out.append(element(dot.getElement())).append("持续伤害 ").append(whole(dot.getBaseDamage()));
        } else if (buff instanceof AbsorbBuff absorb) {
            out.append("伤害吸收 ").append(percent(absorb.getPercent()));
            String resource = name(absorb.getResource());
            if (resource != null) {
                out.append("（").append(resource).append("）");
            }
        } else if (buff instanceof RegenBuff regen) {
            out.append("每回合回复 ").append(whole(regen.getBaseHeal()));
        } else if (buff instanceof ToughnessBoostBuff toughness) {
            out.append("削韧提高 ").append(percent(toughness.getPercent()));
        } else if (buff instanceof SkillSwapBuff swap) {
            out.append(skill(swap.getSlot())).append("已替换");
        } else if (buff instanceof DeferredDeathBuff) {
            out.append("延缓死亡");
        } else if (buff instanceof StackBuff stack) {
            String shown = name(stack.getBuffName());
            if (shown == null) {
                return null;
            }
            out.append(shown).append(" 层数");
        } else if (buff instanceof StateBuff state) {
            String shown = name(state.getState());
            if (shown == null) {
                return null;
            }
            out.append(shown);
        } else if (buff instanceof VulnerabilityBuff) {
            out.append("受到伤害提高");
        } else if (buff instanceof ReductionBuff) {
            out.append("受到伤害降低");
        } else if (buff instanceof SpeedBoostBuff) {
            out.append("速度提高");
        } else if (buff instanceof BoostDamageBuff) {
            out.append("造成伤害提高");
        } else if (buff instanceof TauntBuff) {
            out.append("嘲讽");
        } else if (buff instanceof StunBuff) {
            out.append("无法行动");
        } else if (buff instanceof SuperBreakBuff) {
            out.append("超击破");
        } else {
            out.append("其他效果");
        }
        if (buff.isStackable() && buff.maxStacks() > 1) {
            out.append("，最多 ").append(buff.maxStacks()).append(" 层");
        }
        if (buff.isPermanent()) {
            out.append("，永久");
        } else if (buff.duration() > 0) {
            out.append("，剩余 ").append(buff.duration()).append(" 回合");
        }
        return out.toString();
    }

    /**
     * What the engine calls this state, when it names it: a named state, a stack counter, or a buff that carries a
     * name of its own. A class with no name has no identity to look up, and gets no quote.
     *
     * @param buff the state
     * @return the identity, or null
     */
    private static String identityOf(AbstractBuff buff) {
        if (buff instanceof StateBuff state) {
            String declared = state.getState();
            if (declared != null && !declared.isBlank()) {
                return declared;
            }
        }
        if (buff instanceof StackBuff stack) {
            String declared = stack.getBuffName();
            if (declared != null && !declared.isBlank()) {
                return declared;
            }
        }
        String named = buff.getBuffName();
        return named == null || named.isBlank() ? null : named;
    }

    /**
     * Who put this state on the unit: the engine records the applier, and falls back to the character the state
     * belongs to when it recorded none.
     *
     * @param buff     the state
     * @param holder   the unit carrying it
     * @param identity what the engine calls it
     * @return the source, as a reader would say it
     */
    private static String from(AbstractBuff buff, CanHit holder, String identity) {
        CanHit source = buff.getSource();
        if (source != null) {
            return source == holder ? "自身" : "来自 " + source.getName();
        }
        String owner = StateBook.ownerName(identity);
        return owner.isEmpty() ? "战场规则" : "来自 " + owner;
    }

    /**
     * What this kind of state does, in one sentence. A class states its own kind; a named state is explained by
     * the battle model's own table when it has one, and otherwise by the rules quoted next to it.
     *
     * @param buff     the state
     * @param identity what the engine calls it
     * @return the sentence
     */
    private static String effect(AbstractBuff buff, String identity) {
        String known = identity == null ? null : BATTLE_STATES.get(identity);
        if (known != null) {
            return known;
        }
        if (buff instanceof ShieldBuff) {
            return "抵消受到的伤害，耗尽后失效";
        }
        if (buff instanceof DebuffShieldBuff) {
            return "抵挡若干次负面效果";
        }
        if (buff instanceof ControlBuff control) {
            Constant.ControlEffect held = control.getControl();
            if (held.blocksAct()) {
                return "无法行动";
            }
            return held.slowPercent() > 0 ? "行动延后" : "控制类负面状态";
        }
        if (buff instanceof ClassResistBuff) {
            return "提高抵抗这类负面状态的概率，100% 即免疫";
        }
        if (buff instanceof DotBuff) {
            return "每回合开始时造成一次伤害";
        }
        if (buff instanceof AbsorbBuff) {
            return "按比例吸收伤害，由指定资源支付";
        }
        if (buff instanceof RegenBuff) {
            return "每回合回复生命";
        }
        if (buff instanceof ToughnessBoostBuff) {
            return "攻击削韧时额外削减韧性";
        }
        if (buff instanceof SkillSwapBuff) {
            return "该槽位的技能被替换成另一个";
        }
        if (buff instanceof StatModifierBuff) {
            return "修正一项属性";
        }
        if (buff instanceof StackBuff) {
            return "累积层数，技能条件会读取它";
        }
        if (buff instanceof VulnerabilityBuff) {
            return "受到的攻击伤害提高";
        }
        if (buff instanceof ReductionBuff) {
            return "受到的攻击伤害降低";
        }
        if (buff instanceof SpeedBoostBuff) {
            return "速度提高，行动提前";
        }
        if (buff instanceof BoostDamageBuff) {
            return "造成的伤害提高";
        }
        if (buff instanceof TauntBuff) {
            return "敌方单体攻击优先指向它";
        }
        if (buff instanceof StunBuff) {
            return "无法行动";
        }
        if (buff instanceof SuperBreakBuff) {
            return "击破伤害按超击破结算";
        }
        if (buff instanceof DeferredDeathBuff) {
            return "致命伤害不会立即倒下";
        }
        if (buff instanceof StateBuff) {
            return "状态标记：技能条件会检查它是否在场";
        }
        return "引擎未提供说明";
    }

    /**
     * The character id behind a unit, which names the rule file that explains it.
     *
     * @param unit the unit
     * @return the id, or null for anything that is not a character
     */
    private static Integer cidOf(CanHit unit) {
        return unit instanceof Character hero ? hero.getCid() : null;
    }

    /**
     * The word for an identity, from the engine's own table.
     *
     * @param identity what the engine calls it
     * @return the word to draw, null for an internal counter (left out), or the identity itself when undeclared
     */
    private static String name(String identity) {
        if (identity == null || identity.isBlank()) {
            return null;
        }
        if (identity.startsWith("internal:")) {
            return null;
        }
        String declared = StateBook.word(identity);
        return declared != null ? declared : identity;
    }

    private static String attribute(AttributeType type) {
        String word = ATTRIBUTES.get(type);
        return word != null ? word : type.name();
    }

    /**
     * The word for an attribute, for a caller outside the battle screen (the equipment catalog).
     *
     * @param type the attribute
     * @return the word a player would use, or the enum name when the table has none
     */
    static String attributeName(AttributeType type) {
        return attribute(type);
    }

    private static String debuffClass(DebuffClass kind) {
        if (kind == null) {
            return "全部";
        }
        return kind == DebuffClass.CONTROL ? "控制类" : "持续伤害类";
    }

    /**
     * The word for a skill slot, for a caller outside the battle screen (the skill book).
     *
     * @param slot the slot
     * @return the word a player would use
     */
    static String skillName(SkillType slot) {
        return skill(slot);
    }

    private static String element(DamageElement element) {
        if (element == null) {
            return "";
        }
        return switch (element) {
            case PHYSICAL -> "物理";
            case FIRE -> "火";
            case ICE -> "冰";
            case THUNDER -> "雷";
            case WIND -> "风";
            case QUANTUM -> "量子";
            case IMAGINARY -> "虚数";
        };
    }

    private static String skill(SkillType slot) {
        if (slot == null) {
            return "技能";
        }
        return switch (slot) {
            case COMMON -> "普攻";
            case SKILL -> "战技";
            case ULTRA -> "终结技";
            case TALENT -> "天赋";
            case MAZE -> "地图普攻";
            case TECHNIQUE -> "秘技";
            case ENHANCED_BASIC -> "强化普攻";
            case SUMMON_SKILL -> "召唤物技能";
            case SUMMON_TALENT -> "召唤物天赋";
            case ELATION_SKILL -> "欢愉技";
            case ELATION_EXTRA -> "欢愉额外技";
        };
    }

    /** How much a stat modifier moves its attribute, as a reader would say it. */
    private static String delta(StatModifierBuff modifier) {
        double value = modifier.getValue();
        boolean ratio = modifier.getAttribute().isPercent()
                || modifier.getModifierType() != DoubleValue.Modifier.ModifierType.PURE_VALUE;
        if (ratio) {
            return signed(value * 100) + "%";
        }
        return signed(value);
    }

    private static double value(CanHit unit, AttributeType type) {
        DoubleValue held = unit.getAttribute(type);
        return held == null ? 0 : held.get();
    }

    private static String whole(double value) {
        return String.valueOf(Math.round(value));
    }

    private static String signed(double value) {
        return (value >= 0 ? "+" : "") + trimmed(value);
    }

    private static String percent(double ratio) {
        return trimmed(ratio * 100) + "%";
    }

    /** A number without a trailing {@code .0}: 12 rather than 12.0, 12.5 kept. */
    private static String trimmed(double value) {
        double rounded = Math.round(value * 10) / 10.0;
        return rounded == Math.floor(rounded) ? String.valueOf((long) rounded) : String.valueOf(rounded);
    }
}

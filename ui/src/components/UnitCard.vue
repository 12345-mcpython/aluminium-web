<script setup>
import { computed } from 'vue'
import { elLabel, elStyle, keyOf, pct, ratio, whole } from '../utils/format'

const props = defineProps({
  unit: { type: Object, required: true },
  // foe | ally | summon: which side of the field the card stands on.
  variant: { type: String, default: 'ally' },
  index: { type: Number, default: 0 },
  now: { type: Boolean, default: false },
  targetable: { type: Boolean, default: false },
  dimmed: { type: Boolean, default: false },
  shaking: { type: Boolean, default: false },
  acting: { type: Boolean, default: false },
  losing: { type: Boolean, default: false },
  losingT: { type: Boolean, default: false },
  // The element of the skill that is chosen, so a weakness it would shave lights up.
  chosenElement: { type: String, default: '' },
  floats: { type: Array, default: () => [] },
  busy: { type: Boolean, default: false }
})

defineEmits(['pick', 'open', 'ultra'])

const key = computed(() => keyOf(props.unit))
const isFoe = computed(() => props.variant === 'foe')
const weakHit = computed(
  () => Boolean(props.chosenElement) && (props.unit.weaknesses || []).includes(props.chosenElement)
)
</script>

<template>
  <article
    class="unit"
    :class="[
      variant,
      {
        dead: unit.dead,
        now,
        shaking,
        acting,
        targetable,
        dimmed
      }
    ]"
    :style="{ '--i': index }"
    :data-key="key"
    @click="$emit('pick', unit)"
  >
    <div class="unit-head">
      <span class="name">{{ unit.nameCn || unit.name }}</span>
      <span v-if="unit.toughnessElement" class="el" :style="elStyle(unit.toughnessElement)">
        {{ elLabel(unit.toughnessElement) }}
      </span>
      <span v-else-if="unit.element" class="el" :style="elStyle(unit.element)">{{ elLabel(unit.element) }}</span>
      <span v-if="unit.dead" class="tag foe">倒下</span>
      <span v-if="variant === 'summon'" class="tag">忆灵</span>
      <span v-if="unit.brokenTurns" class="tag foe">破韧 {{ unit.brokenTurns }}</span>
      <span v-if="unit.toughnessBars > 1" class="tag">韧性 ×{{ unit.toughnessBars }}</span>
      <span v-if="unit.hpBars > 1" class="tag">血条 {{ unit.hpBarIndex + 1 }}/{{ unit.hpBars }}</span>
      <span
        v-if="unit.gluttony"
        class="tag"
        :class="{
          warn: unit.gluttonyState === 'ACTIVATED',
          solid: unit.gluttonyState === 'ACTIVATED',
          dimmed: unit.gluttonyState === 'DISABLED'
        }"
      >
        贪饕侵蚀 {{ unit.gluttonyState }}
      </span>
      <span v-if="unit.extraActions > 0" class="tag ours">
        额外回合 ×{{ unit.extraActions }}
        <template v-if="unit.extraActionsLeft > 0"> · 剩 {{ unit.extraActionsLeft }}</template>
      </span>
      <span v-if="weakHit" class="tag warn">克制</span>
      <span v-if="unit.ultReady" class="tag gold">终结技就绪</span>
      <button class="btn sm ghost more" @click.stop="$emit('open', unit)">属性</button>
    </div>

    <div v-if="isFoe && unit.weaknesses.length" class="weak">
      <span class="weak-label">弱点</span>
      <span
        v-for="w in unit.weaknesses"
        :key="w"
        class="el weak-el"
        :class="{ hit: chosenElement && chosenElement === w }"
        :style="elStyle(w)"
        >{{ elLabel(w) }}</span
      >
    </div>

    <div
      v-if="unit.maxToughness > 0"
      class="bar tough"
      :class="{ losing: losingT, broken: unit.broken }"
    >
      <i class="ghost" :style="{ width: ratio(unit.toughness, unit.maxToughness) * 100 + '%' }"></i>
      <i class="fill" :style="{ width: ratio(unit.toughness, unit.maxToughness) * 100 + '%' }"></i>
      <span>韧性 {{ whole(unit.toughness) }} / {{ whole(unit.maxToughness) }}</span>
    </div>

    <div class="bar hp" :class="{ losing, foe: isFoe }">
      <i class="ghost" :style="{ width: ratio(unit.hp, unit.maxHp) * 100 + '%' }"></i>
      <i class="fill" :style="{ width: ratio(unit.hp, unit.maxHp) * 100 + '%' }"></i>
      <span>{{ whole(unit.hp) }} / {{ whole(unit.maxHp) }}</span>
    </div>

    <!-- The 贪饕 lock's suppression: how far the monster's life ceiling has been pressed down, against the
         point at which the next mortal hit kills it for good. Only a monster carrying the rule has one. -->
    <div v-if="unit.gluttony" class="bar gluttony">
      <i class="fill" :style="{ width: ratio(unit.killMarkRatio, 1) * 100 + '%' }"></i>
      <i class="mark" :style="{ left: ratio(unit.killThreshold, 1) * 100 + '%' }"></i>
      <span>压制 {{ pct(unit.killMarkRatio) }} / {{ pct(unit.killThreshold) }}</span>
    </div>

    <div v-if="!isFoe && unit.maxEnergy > 0" class="bar energy" :class="{ full: unit.ultReady }">
      <i class="fill" :style="{ width: ratio(unit.energy, unit.maxEnergy) * 100 + '%' }"></i>
      <span>能量 {{ whole(unit.energy) }} / {{ whole(unit.maxEnergy) }}</span>
    </div>

    <p class="meta">
      护盾 {{ whole(unit.shield) }} · 速度 {{ whole(unit.speed) }} · 攻击 {{ whole(unit.attack) }}
    </p>

    <ul v-if="unit.states.length" class="states">
      <li v-for="s in unit.states" :key="s.text" :class="{ bad: s.debuff }">
        {{ s.text }}<b v-if="s.count > 1"> ×{{ s.count }}</b>
        <small class="why">{{ s.effect }} · {{ s.from }}</small>
      </li>
    </ul>

    <button
      v-if="!isFoe && unit.ultReady"
      class="btn sm ult"
      :disabled="busy"
      @click.stop="$emit('ultra', unit.index)"
    >
      插入终结技
    </button>

    <div class="floats">
      <span
        v-for="f in floats"
        :key="f.id"
        class="float"
        :class="f.kind"
        :style="{ left: 'calc(50% + ' + f.offset + 'px)' }"
        >{{ f.text }}</span
      >
    </div>
  </article>
</template>

<style scoped>
.unit {
  --accent: var(--ours);
  position: relative;
  display: grid;
  gap: 7px;
  min-width: 0;
  padding: 12px 14px;
  border: 1px solid var(--line);
  border-radius: var(--r);
  background: linear-gradient(180deg, var(--panel-2), var(--panel));
  box-shadow: var(--shadow-1);
  transition:
    box-shadow var(--t-3) ease,
    border-color var(--t-2) ease,
    opacity var(--t-3) ease,
    filter var(--t-3) ease,
    transform var(--t-2) var(--ease-out);
}

/* The side's colour, as a rule along the top edge. */
.unit::before {
  content: '';
  position: absolute;
  inset: 0 0 auto 0;
  height: 3px;
  border-radius: var(--r) var(--r) 0 0;
  background: var(--accent);
}

.unit.foe {
  --accent: var(--foe);
}

.unit.summon {
  --accent: #b48cff;
}

.unit.dead {
  opacity: 0.42;
  filter: grayscale(0.75);
}

.unit.now {
  border-color: var(--warn);
  animation: pulse 1.6s ease-in-out infinite;
}

.unit.targetable {
  cursor: pointer;
  border-color: var(--ours);
  box-shadow: var(--glow-ours);
}

.unit.targetable:hover {
  transform: translateY(-4px);
  box-shadow:
    0 0 0 2px var(--ours),
    0 0 36px rgba(86, 200, 245, 0.5);
}

.unit.dimmed {
  opacity: 0.5;
}

/* Whoever just acted leans in, so the eye can follow a strike back to its source. */
.unit.acting {
  transform: translateY(-5px) scale(1.015);
  border-color: var(--accent);
  box-shadow:
    0 0 0 1px var(--accent),
    0 0 32px color-mix(in srgb, var(--accent) 45%, transparent);
}

.unit.shaking {
  animation: shake 480ms cubic-bezier(0.36, 0.07, 0.19, 0.97) both;
}

.unit-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 8px;
}

.name {
  font-weight: 600;
  overflow-wrap: anywhere;
}

.unit.foe .name {
  font-size: 16px;
}

.more {
  margin-left: auto;
}

.weak {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 5px;
}

.weak-label {
  font-size: 11px;
  color: var(--dim);
}

.weak-el {
  opacity: 0.82;
}

.weak-el.hit {
  opacity: 1;
  transform: scale(1.12);
  box-shadow:
    0 0 0 2px var(--warn),
    0 0 14px rgba(245, 185, 66, 0.7);
}

.meta {
  color: var(--dim);
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}

.states {
  display: grid;
  gap: 4px;
  font-size: 12px;
}

.states li {
  padding: 4px 8px;
  border-left: 2px solid var(--heal);
  border-radius: 0 var(--r-xs) var(--r-xs) 0;
  background: rgba(95, 224, 160, 0.07);
}

.states li.bad {
  border-left-color: var(--foe);
  background: rgba(255, 107, 107, 0.08);
}

.states b {
  color: var(--gold);
}

.why {
  display: block;
  color: var(--dim);
  font-size: 11px;
}

.ult {
  border-color: rgba(255, 212, 121, 0.6);
  color: var(--gold);
}

.floats {
  position: absolute;
  inset: -12px 0 0 0;
  pointer-events: none;
}

.float {
  position: absolute;
  top: 0;
  left: 50%;
  font-size: 19px;
  font-weight: 800;
  letter-spacing: 0.02em;
  white-space: nowrap;
  text-shadow: 0 2px 10px rgba(0, 0, 0, 0.95);
  animation: floatUp 1500ms var(--ease-out) both;
}

.float.damage {
  color: #ff9b8f;
}

.float.heal {
  color: var(--heal);
}

.float.shield {
  color: var(--shield);
}

.float.break {
  color: var(--gold);
  font-size: 15px;
  letter-spacing: 0.16em;
}
</style>

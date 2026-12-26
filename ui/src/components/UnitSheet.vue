<script setup>
import { elLabel, elStyle, whole, whoLabel } from '../utils/format'

defineProps({
  unit: { type: Object, required: true }
})

defineEmits(['close'])

// A row of the attribute panel: a ratio when the engine says the value is one.
const statText = (row) =>
  row.percent ? (row.value * 100).toFixed(1).replace(/\.0$/, '') + '%' : whole(row.value)
</script>

<template>
  <div class="modal" @click.self="$emit('close')">
    <div class="sheet">
      <div class="sheet-head">
        <h2 class="title">
          {{ whoLabel(unit) }}
          <span v-if="unit.element" class="el" :style="elStyle(unit.element)">{{ elLabel(unit.element) }}</span>
          <span v-if="unit.toughnessElement" class="el" :style="elStyle(unit.toughnessElement)">
            {{ elLabel(unit.toughnessElement) }}
          </span>
          <small>{{ unit.camp === 'party' ? '我方' : '敌方' }}</small>
        </h2>
        <button class="btn sm ghost" @click="$emit('close')">关闭</button>
      </div>

      <p class="hint">生命 {{ whole(unit.hp) }} / {{ whole(unit.maxHp) }} · 护盾 {{ whole(unit.shield) }}</p>

      <dl class="stats">
        <div v-for="row in unit.stats" :key="row.key">
          <dt>{{ row.label }}</dt>
          <dd>{{ statText(row) }}</dd>
        </div>
      </dl>

      <h3 class="section-title">当前状态</h3>
      <ul v-if="unit.states.length" class="states">
        <li v-for="s in unit.states" :key="s.text" :class="{ bad: s.debuff }">
          {{ s.text }}<b v-if="s.count > 1"> ×{{ s.count }}</b>
          <small class="why">{{ s.effect }} · {{ s.from }}</small>
          <ul v-if="s.quotes.length" class="quotes">
            <li v-for="q in s.quotes" :key="q">{{ q }}</li>
          </ul>
        </li>
      </ul>
      <p v-else class="hint">身上没有任何状态。</p>
    </div>
  </div>
</template>

<style scoped>
.sheet-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
}

.stats {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(150px, 1fr));
  gap: 6px;
  margin: 0;
}

.stats > div {
  display: flex;
  justify-content: space-between;
  gap: 8px;
  padding: 5px 10px;
  border: 1px solid var(--line-soft);
  border-radius: var(--r-sm);
  background: var(--inset);
  font-size: 12.5px;
}

.stats dt {
  color: var(--dim);
}

.stats dd {
  margin: 0;
  font-variant-numeric: tabular-nums;
}

.states {
  display: grid;
  gap: 6px;
  font-size: 12.5px;
}

.states > li {
  padding: 6px 10px;
  border-left: 3px solid var(--heal);
  border-radius: 0 var(--r-sm) var(--r-sm) 0;
  background: rgba(95, 224, 160, 0.07);
}

.states > li.bad {
  border-left-color: var(--foe);
  background: rgba(255, 107, 107, 0.08);
}

.states b {
  color: var(--gold);
}

.why {
  display: block;
  color: var(--dim);
  font-size: 11.5px;
}

.quotes {
  display: grid;
  gap: 2px;
  margin-top: 4px;
  padding-left: 12px;
  border-left: 1px dashed var(--line);
  color: var(--dim);
  font-size: 11.5px;
}
</style>

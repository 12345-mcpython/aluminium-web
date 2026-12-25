<script setup>
import { computed } from 'vue'
import { snap } from '../composables/useSession'
import { avShown } from '../composables/useBattleFx'

// The order the fight will be taken in, as the engine's own axis: a place per unit, with the action
// value left to wait. The number is tweened so a turn that was pulled forward slides rather than jumps.
const cnByName = computed(() => {
  const map = {}
  if (!snap.value) return map
  for (const unit of [...snap.value.party, ...snap.value.summons, ...snap.value.enemies]) {
    if (unit.nameCn) map[unit.name] = unit.nameCn
  }
  return map
})

const rows = computed(() => {
  if (!snap.value) return []
  return snap.value.axis.map((place) => ({
    name: place.name,
    cn: cnByName.value[place.name] || place.name,
    ours: place.ours,
    gauge: place.gauge,
    shown: avShown.value[place.name] === undefined ? place.actionValue : avShown.value[place.name]
  }))
})

const nextActor = computed(() => (snap.value ? snap.value.nextActor : ''))
const extraTurn = computed(() => Boolean(snap.value && snap.value.extraTurn))
</script>

<template>
  <section class="panel axis">
    <h2 class="section-title">行动轴 <small>行动值倒计时</small></h2>
    <TransitionGroup name="axis" tag="div" class="chips">
      <div
        v-for="a in rows"
        :key="a.name"
        class="chip"
        :class="{ ours: a.ours, now: a.name === nextActor }"
      >
        <span class="badge">{{ a.cn.slice(0, 1) }}</span>
        <span class="who">
          {{ a.cn }}
          <!-- The turn about to be taken is one the unit earned rather than one the action order handed out. -->
          <em v-if="extraTurn && a.name === nextActor">额外回合</em>
        </span>
        <span class="av num">{{ a.shown.toFixed(1) }}</span>
        <i class="gauge"><b :style="{ width: a.gauge * 100 + '%' }"></b></i>
      </div>
    </TransitionGroup>
    <p v-if="!rows.length" class="empty">行动轴上还没有人。</p>
  </section>
</template>

<style scoped>
.axis {
  min-width: 0;
}

.chips {
  position: relative;
  display: flex;
  gap: 8px;
  padding-bottom: 4px;
  overflow-x: auto;
}

.chip {
  flex: 1 1 150px;
  min-width: 138px;
  display: grid;
  grid-template-columns: auto minmax(0, 1fr) auto;
  align-items: center;
  gap: 4px 8px;
  padding: 8px 10px;
  border: 1px solid var(--line);
  border-radius: var(--r-sm);
  background: var(--panel-3);
}

.badge {
  grid-row: span 2;
  display: grid;
  place-items: center;
  width: 26px;
  height: 26px;
  border-radius: 50%;
  background: var(--foe);
  color: #17121a;
  font-weight: 700;
}

.chip.ours .badge {
  background: var(--ours);
}

.who {
  overflow: hidden;
  font-size: 13px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.who em {
  margin-left: 6px;
  padding: 0 5px;
  border-radius: var(--r-full);
  background: var(--warn);
  color: #17120a;
  font-size: 10px;
  font-style: normal;
  font-weight: 700;
}

.av {
  color: var(--dim);
  font-size: 13px;
}

.gauge {
  grid-column: 2 / 4;
  height: 4px;
  border-radius: 2px;
  background: var(--inset);
  overflow: hidden;
}

.gauge b {
  display: block;
  height: 100%;
  background: var(--foe);
  transition: width 700ms var(--ease-out);
}

.chip.ours .gauge b {
  background: var(--ours);
}

.chip.now {
  border-color: var(--warn);
  animation: pulse 1.6s ease-in-out infinite;
}
</style>

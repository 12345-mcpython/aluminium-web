<script setup>
import { computed, nextTick, ref, watch } from 'vue'
import { snap } from '../composables/useSession'

const props = defineProps({
  log: { type: Array, default: () => [] },
  opening: { type: Array, default: () => [] },
  trimmed: { type: Number, default: 0 },
  filter: { type: String, default: '' }
})

defineEmits(['filter'])

// Our own side's names, so a line can be tinted by who took it without asking the wire what its side means.
const ours = computed(() => {
  const set = new Set()
  if (!snap.value) return set
  for (const unit of [...snap.value.party, ...snap.value.summons]) set.add(unit.name)
  return set
})

const listEl = ref(null)

// The window follows the newest line, unless the reader has scrolled up to read something older.
watch(
  () => props.log.length,
  async () => {
    const el = listEl.value
    if (!el) return
    const pinned = el.scrollHeight - el.scrollTop - el.clientHeight < 60
    await nextTick()
    if (pinned) el.scrollTop = el.scrollHeight
  }
)
</script>

<template>
  <section class="panel log">
    <h2 class="section-title">
      战报
      <button class="btn sm ghost" @click="$emit('filter')">筛选 {{ filter }}</button>
    </h2>

    <p v-if="trimmed" class="hint">中间省略了 {{ trimmed }} 条。</p>

    <div v-if="opening.length" class="opening">
      <p class="hint">开场：战斗开始时已经生效的效果，推进第一回合后并入战报。</p>
      <ol>
        <li v-for="(l, i) in opening" :key="i">
          <span class="turn num">#{{ l.turn }}</span>
          <span class="actor" :class="{ ours: ours.has(l.actor) }">{{ l.actor }}</span>
          <span class="what">{{ l.action }}</span>
        </li>
      </ol>
    </div>

    <ol ref="listEl">
      <li v-for="(l, i) in log" :key="i">
        <span class="turn num">#{{ l.turn }}</span>
        <span class="actor" :class="{ ours: ours.has(l.actor) }">{{ l.actor }}</span>
        <span class="what">{{ l.action }}</span>
      </li>
    </ol>

    <p v-if="!log.length && !opening.length" class="empty">还没有战报。</p>
  </section>
</template>

<style scoped>
.log {
  min-width: 0;
}

.log ol {
  display: grid;
  gap: 3px;
  max-height: 280px;
  margin: 0;
  padding: 0;
  overflow-y: auto;
  list-style: none;
}

.log li {
  display: grid;
  grid-template-columns: 48px minmax(80px, 170px) minmax(0, 1fr);
  gap: 8px;
  padding: 2px 6px;
  border-radius: var(--r-xs);
  font-size: 13px;
  animation: fadeIn 260ms ease both;
}

.log li:hover {
  background: rgba(255, 255, 255, 0.03);
}

.turn {
  color: var(--mute);
}

.actor {
  color: var(--foe);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.actor.ours {
  color: var(--ours);
}

.what {
  overflow-wrap: anywhere;
}

.opening {
  margin-bottom: 10px;
  padding-bottom: 8px;
  border-bottom: 1px dashed var(--line);
}

.opening ol {
  max-height: none;
  overflow: visible;
}

@media (max-width: 560px) {
  .log li {
    grid-template-columns: 40px minmax(0, 1fr);
  }

  .what {
    grid-column: 1 / -1;
  }
}
</style>

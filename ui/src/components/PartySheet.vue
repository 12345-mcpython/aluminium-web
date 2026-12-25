<script setup>
import { computed, ref } from 'vue'
import { roster, snap, techniques, maxMembers, applyParty, busy } from '../composables/useSession'
import { elLabel, elStyle } from '../utils/format'

const emit = defineEmits(['close'])

// The picker names the party the NEXT battle is built with; it never starts a fight.
const picked = ref(snap.value ? [...snap.value.partyIds] : [])
const pickedTech = ref(techniques.value.filter((t) => t.on).map((t) => t.cid))

const pickedRows = computed(() => roster.value.filter((c) => picked.value.includes(c.id)))

function togglePick(id) {
  const at = picked.value.indexOf(id)
  if (at >= 0) {
    picked.value.splice(at, 1)
  } else if (picked.value.length < maxMembers.value) {
    picked.value.push(id)
    if (!pickedTech.value.includes(id)) {
      pickedTech.value.push(id)
    }
  }
}

// A party member's technique for the battle this picker builds. Three characters in the current content cannot
// start a battle with their technique declared, so the switch has to be reachable before the fight, not only after.
function togglePickedTech(id) {
  const at = pickedTech.value.indexOf(id)
  if (at >= 0) {
    pickedTech.value.splice(at, 1)
  } else {
    pickedTech.value.push(id)
  }
}

async function apply() {
  emit('close')
  await applyParty(picked.value, pickedTech.value)
}
</script>

<template>
  <div class="modal" @click.self="emit('close')">
    <div class="sheet wide">
      <div class="sheet-head">
        <h2 class="title">编队 <small>最多 {{ maxMembers }} 人</small></h2>
        <button class="btn sm ghost" @click="emit('close')">取消</button>
      </div>

      <ul class="roster">
        <li
          v-for="(c, i) in roster"
          :key="c.id"
          :class="{ on: picked.includes(c.id) }"
          :style="{ '--i': i }"
          @click="togglePick(c.id)"
        >
          <span class="order">{{ picked.indexOf(c.id) + 1 || '' }}</span>
          <span class="who">
            <b>{{ c.nameCn || c.name }}</b>
            <small>{{ c.name }}</small>
          </span>
          <span class="el" :style="elStyle(c.element)">{{ elLabel(c.element) }}</span>
          <span class="stars">{{ '★'.repeat(c.rarity) }}</span>
        </li>
      </ul>

      <div v-if="pickedRows.length" class="tech">
        <span class="hint">秘技</span>
        <label v-for="c in pickedRows" :key="c.id" class="check">
          <input
            type="checkbox"
            :checked="pickedTech.includes(c.id)"
            @change="togglePickedTech(c.id)"
          />
          {{ c.nameCn || c.name }}
        </label>
      </div>

      <div class="row end">
        <button class="btn ghost" @click="emit('close')">取消</button>
        <button class="btn primary" :disabled="picked.length === 0 || busy" @click="apply">
          应用编队，已选 {{ picked.length }} 人
        </button>
      </div>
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

.roster {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: 6px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.roster li {
  display: grid;
  grid-template-columns: 22px minmax(0, 1fr) auto auto;
  align-items: center;
  gap: 8px;
  padding: 8px 10px;
  border: 1px solid var(--line);
  border-radius: var(--r-sm);
  background: var(--panel-2);
  cursor: pointer;
  animation: rise 420ms var(--ease-out) both;
  animation-delay: calc(var(--i, 0) * 18ms);
  transition:
    border-color var(--t-2) ease,
    background var(--t-2) ease,
    transform var(--t-1) var(--ease-out);
}

.roster li:hover {
  border-color: var(--line-strong);
  transform: translateY(-1px);
}

.roster li.on {
  border-color: var(--ours);
  background: linear-gradient(180deg, #1f3d52, #162a39);
}

.order {
  display: grid;
  place-items: center;
  width: 20px;
  height: 20px;
  border-radius: 50%;
  background: var(--ours);
  color: #04121c;
  font-size: 11px;
  font-weight: 700;
}

.roster li:not(.on) .order {
  background: transparent;
  border: 1px dashed var(--line-strong);
}

.who {
  display: grid;
  min-width: 0;
}

.who b {
  overflow: hidden;
  font-size: 13px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.who small {
  overflow: hidden;
  color: var(--dim);
  font-size: 11px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.stars {
  color: var(--gold);
  font-size: 10px;
  letter-spacing: 1px;
}

.tech {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 14px;
  padding: 10px 12px;
  border: 1px solid var(--line-soft);
  border-radius: var(--r-sm);
  background: var(--inset);
}
</style>

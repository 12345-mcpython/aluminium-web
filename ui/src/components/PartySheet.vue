<script setup>
import { computed, ref } from 'vue'
import {
  roster,
  snap,
  characters,
  maxMembers,
  applyParty,
  createCharacter,
  deleteCharacter,
  busy,
  locked
} from '../composables/useSession'
import { elLabel, elStyle, whoLabel } from '../utils/format'

const emit = defineEmits(['close'])

// The picker names the party the NEXT battle is built with, by created-character id; it never starts a fight.
const picked = ref(snap.value ? [...snap.value.partyIds] : [])
const pickedTech = ref(
  (snap.value ? snap.value.techniques : []).filter((t) => t.on).map((t) => t.characterId)
)

const newCid = ref(roster.value.length ? roster.value[0].id : 0)
const newLevel = ref(80)
const confirmId = ref(0)

// Every created copy, with what the roster knows about its template.
const rows = computed(() =>
  characters.value.map((one) => {
    const template = roster.value.find((c) => c.id === one.cid)
    return {
      id: one.id,
      cid: one.cid,
      name: whoLabel(one),
      english: one.name,
      element: template ? template.element : '',
      rarity: template ? template.rarity : 0,
      level: one.level,
      relics: (one.relicIds || []).length
    }
  })
)

const pickedRows = computed(() => rows.value.filter((row) => picked.value.includes(row.id)))

const templateOf = (id) => {
  const found = characters.value.find((one) => one.id === id)
  return found ? found.cid : null
}

// One battle takes at most one copy of a template, because the engine addresses techniques and entrances by
// template id. Copies may share a template and still be built up separately, then swapped in here.
const blocked = (id) => {
  const cid = templateOf(id)
  return picked.value.some((other) => other !== id && templateOf(other) === cid)
}

function togglePick(id) {
  const at = picked.value.indexOf(id)
  if (at >= 0) {
    picked.value.splice(at, 1)
    return
  }
  if (picked.value.length >= maxMembers.value || blocked(id)) return
  picked.value.push(id)
  if (!pickedTech.value.includes(id)) {
    pickedTech.value.push(id)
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

const create = () => createCharacter(newCid.value, newLevel.value)

// Deleting is asked twice: the first click arms it, the second one does it. The copy leaves the party and its
// relics go back to the library unequipped, so it cannot be undone from here.
async function remove(id) {
  if (confirmId.value !== id) {
    confirmId.value = id
    return
  }
  confirmId.value = 0
  const ok = await deleteCharacter(id)
  if (ok) {
    picked.value = picked.value.filter((one) => one !== id)
    pickedTech.value = pickedTech.value.filter((one) => one !== id)
  }
}

async function apply() {
  emit('close')
  await applyParty(
    picked.value,
    pickedTech.value.filter((id) => picked.value.includes(id))
  )
}
</script>

<template>
  <div class="modal" @click.self="emit('close')">
    <div class="sheet wide">
      <div class="sheet-head">
        <h2 class="title">
          编队
          <small>最多 {{ maxMembers }} 人 · 同一场战斗里相同角色只能上一个副本</small>
        </h2>
        <button class="btn sm ghost" @click="emit('close')">取消</button>
      </div>

      <p v-if="!rows.length" class="empty">还没有创建任何角色。</p>

      <ul class="roster">
        <li
          v-for="(c, i) in rows"
          :key="c.id"
          :class="{ on: picked.includes(c.id), blocked: blocked(c.id) && !picked.includes(c.id) }"
          :style="{ '--i': i }"
          @click="togglePick(c.id)"
        >
          <span class="order">{{ picked.indexOf(c.id) + 1 || '' }}</span>
          <span class="who">
            <b>{{ c.name }} <small>#{{ c.id }}</small></b>
            <small>{{ c.english }} · 等级 {{ c.level }} · 遗器 {{ c.relics }} 件</small>
          </span>
          <span v-if="c.element" class="el" :style="elStyle(c.element)">{{ elLabel(c.element) }}</span>
          <span class="stars">{{ '★'.repeat(c.rarity) }}</span>
          <button
            class="btn sm danger"
            :disabled="busy || locked"
            @click.stop="remove(c.id)"
          >
            {{ confirmId === c.id ? '确认删除' : '删除' }}
          </button>
        </li>
      </ul>

      <div class="create">
        <span class="hint">新建角色副本</span>
        <label class="field">
          角色
          <select v-model.number="newCid" :disabled="busy">
            <option v-for="c in roster" :key="c.id" :value="c.id">{{ whoLabel(c) }}</option>
          </select>
        </label>
        <label class="field">
          等级
          <input v-model.number="newLevel" type="number" min="1" :disabled="busy" />
        </label>
        <button class="btn sm" :disabled="busy || locked" @click="create">新建</button>
        <span class="hint">新副本不进队伍；相同角色可以建多个，各自独立培养。</span>
      </div>

      <div v-if="pickedRows.length" class="tech">
        <span class="hint">秘技</span>
        <label v-for="c in pickedRows" :key="c.id" class="check">
          <input
            type="checkbox"
            :checked="pickedTech.includes(c.id)"
            @change="togglePickedTech(c.id)"
          />
          {{ c.name }} #{{ c.id }}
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
  grid-template-columns: repeat(auto-fill, minmax(300px, 1fr));
  gap: 6px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.roster li {
  display: grid;
  grid-template-columns: 22px minmax(0, 1fr) auto auto auto;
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
    transform var(--t-1) var(--ease-out),
    opacity var(--t-2) ease;
}

.roster li:hover {
  border-color: var(--line-strong);
  transform: translateY(-1px);
}

.roster li.on {
  border-color: var(--ours);
  background: linear-gradient(180deg, #1f3d52, #162a39);
}

/* Another copy of the same template already holds this battle's one slot for it. */
.roster li.blocked {
  opacity: 0.5;
  cursor: not-allowed;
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

.who b small {
  color: var(--gold);
  font-weight: 400;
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

.create {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 12px;
  padding: 10px 12px;
  border: 1px solid var(--line-soft);
  border-radius: var(--r-sm);
  background: var(--inset);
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

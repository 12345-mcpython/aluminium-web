<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { api } from '../api'
import { busy, error, locked, memberName } from '../composables/useSession'
import { useGear } from '../composables/useGear'
import { useLibrary } from '../composables/useLibrary'

// Picking a piece for one member: the whole library as square tiles, and what the picked one carries.
// A piece is put on with the library's own command, so it keeps its id and the one it replaces stays in the bag.
const props = defineProps({
  slot: { type: String, default: '' },
  characterId: { type: Number, default: 0 }
})
const emit = defineEmits(['close'])

const gear = useGear()
const lib = useLibrary()

const tab = ref(props.slot || '')
const picked = ref(0)

// The server refuses every change while a battle is running or finished, so the buttons say so first.
const disabled = computed(() => locked.value || busy.value)

const items = computed(() =>
  lib.library.value.filter((item) => !tab.value || item.slot === tab.value)
)

const current = computed(() => items.value.find((item) => item.id === picked.value) || null)

// What the engine built for the picked piece. The server answers this for any saved piece, worn or not, so
// the numbers here never depend on who wears it; while that answer is still on its way the worn piece already
// has one from the loadout preview, and a piece the server cannot build falls back to no numbers at all.
const previews = ref({})
const loadingId = ref(0)

async function loadPreview(id) {
  if (!id || id in previews.value || loadingId.value === id) return
  loadingId.value = id
  try {
    const answer = await api.relicPreview(id)
    previews.value = { ...previews.value, [id]: answer }
  } catch (failed) {
    previews.value = { ...previews.value, [id]: null }
  } finally {
    if (loadingId.value === id) loadingId.value = 0
  }
}

const engine = computed(() => {
  const item = current.value
  if (!item) return null
  const single = previews.value[item.id]
  if (single !== undefined) return single
  return item.equippedBy === props.characterId ? gear.previewRelic(item.slot) : null
})

watch(current, (item) => {
  if (item) loadPreview(item.id)
}, { immediate: true })

const setEffects = computed(() => {
  const item = current.value
  if (!item || !gear.catalog.value) return []
  const set = gear.catalog.value.sets.find((candidate) => candidate.id === item.setId)
  return set ? set.effects : []
})

const mine = computed(() => current.value && current.value.equippedBy === props.characterId)
const taken = computed(
  () =>
    current.value &&
    current.value.equippedBy !== null &&
    current.value.equippedBy !== undefined &&
    current.value.equippedBy !== props.characterId
)

// The worn piece comes up first, so the sheet opens on what is there rather than on a stranger.
function firstPick() {
  const worn = items.value.find((item) => item.equippedBy === props.characterId)
  picked.value = worn ? worn.id : items.value.length ? items.value[0].id : 0
}

watch(tab, firstPick)
watch(items, (list) => {
  if (picked.value && !list.some((item) => item.id === picked.value)) firstPick()
})
firstPick()

async function equip() {
  const item = current.value
  if (!item) return
  error.value = ''
  const ok = await lib.equip(item.id, props.characterId)
  if (ok) {
    gear.requestPreview()
    emit('close')
  }
}

async function takeOff() {
  const item = current.value
  if (!item) return
  error.value = ''
  const ok = await lib.unequip(item.id)
  if (ok) gear.requestPreview()
}

function onKey(event) {
  if (event.key === 'Escape') emit('close')
}

onMounted(() => window.addEventListener('keydown', onKey))
onBeforeUnmount(() => window.removeEventListener('keydown', onKey))
</script>

<template>
  <div class="modal" @click.self="emit('close')">
    <div class="sheet picker" role="dialog" aria-label="换遗器">
      <div class="picker-head">
        <h2 class="title">
          换遗器
          <small>{{ memberName(characterId) }} #{{ characterId }} · 遗器在背包里新建与修改</small>
        </h2>
        <div class="row tight">
          <button class="btn sm ghost" @click="lib.openLibrary()">遗器背包</button>
          <button class="btn sm ghost" @click="emit('close')">关闭</button>
        </div>
      </div>

      <div class="tabs">
        <button :class="{ on: !tab }" @click="tab = ''">全部（{{ lib.total.value }}）</button>
        <button
          v-for="slot in lib.slotList.value"
          :key="slot"
          :class="{ on: tab === slot }"
          @click="tab = slot"
        >
          {{ lib.slotName(slot) }}（{{ lib.slotCount(slot) }}）
        </button>
      </div>

      <div class="picker-body">
        <div v-if="items.length" class="grid">
          <button
            v-for="item in items"
            :key="item.id"
            class="thumb"
            :class="[
              'star' + item.star,
              { on: item.id === picked, mine: item.equippedBy === characterId, taken: item.equippedBy != null && item.equippedBy !== characterId }
            ]"
            @click="picked = item.id"
          >
            <span class="t-top">
              <span class="stars">{{ '★'.repeat(item.star) }}</span>
              <span
                v-if="item.equippedBy != null"
                class="t-badge"
                :class="{ mine: item.equippedBy === characterId }"
              >
                {{
                  item.equippedBy === characterId
                    ? '已装备'
                    : lib.wearerName(item.equippedBy) + ' #' + item.equippedBy
                }}
              </span>
            </span>
            <span class="t-mid">
              <span class="glyph">{{ lib.slotName(item.slot).slice(0, 1) }}</span>
              <span class="t-set">{{ lib.setName(item.setId) }}</span>
              <span class="t-main">{{ lib.attrName(item.main) }}</span>
            </span>
            <span class="t-foot">
              <span class="t-id">#{{ item.id }}</span>
              <span class="t-lv">等级 {{ item.level }}</span>
            </span>
          </button>
        </div>
        <div v-else class="empty">
          <p>{{ lib.total.value ? '这个部位背包里还没有遗器。' : '背包里还没有遗器。' }}</p>
          <button class="btn sm" @click="lib.openLibrary()">去背包新建</button>
        </div>

        <aside class="detail">
          <template v-if="current">
            <div class="d-head">
              <span class="tag gold">#{{ current.id }}</span>
              <b>{{ lib.slotName(current.slot) }}</b>
              <span class="stars">{{ '★'.repeat(current.star) }}</span>
              <span class="tag">等级 {{ current.level }}</span>
            </div>
            <p class="d-set">{{ lib.setName(current.setId) }}</p>
            <p v-if="current.equippedBy != null" class="pill" :class="{ ours: mine }">
              {{
                mine
                  ? memberName(characterId) + ' #' + characterId + ' 装备中'
                  : lib.wearerName(current.equippedBy) + ' #' + current.equippedBy + ' 装备中'
              }}
            </p>
            <p v-else class="pill">未装备</p>

            <h3 class="section-title">主词条</h3>
            <div class="affix">
              <span>{{ lib.attrName(current.main) }}</span>
              <span v-if="engine" class="value">{{ gear.affixText(engine.main) }}</span>
            </div>

            <h3 class="section-title">副词条</h3>
            <ul class="lines">
              <li v-for="(sub, i) in current.subs" :key="i">
                <span>{{ lib.attrName(sub.type) }}</span>
                <span class="hint">强化 {{ sub.promoteLevel }} · 词条等级 {{ sub.attributeLevel }}</span>
                <span v-if="engine && engine.subs[i]" class="value">
                  {{ gear.affixText(engine.subs[i]) }}
                </span>
              </li>
              <li v-if="!current.subs.length" class="hint">没有副词条</li>
            </ul>

            <p v-if="loadingId === current.id" class="hint">计算中…</p>
            <p v-else-if="!engine" class="hint">这件遗器没有引擎数值。</p>

            <template v-if="setEffects.length">
              <h3 class="section-title">套装效果</h3>
              <ul class="effects">
                <li v-for="(effect, i) in setEffects" :key="i">
                  <b>{{ effect.require }} 件</b>
                  <p>{{ effect.desc }}</p>
                  <p v-if="effect.unmodelled" class="notice">引擎未实现这条效果：{{ effect.unmodelled }}</p>
                </li>
              </ul>
            </template>

            <p v-if="error" class="error">{{ error }}</p>

            <div class="actions">
              <button
                class="btn primary"
                :disabled="disabled || mine || taken"
                @click="equip()"
              >
                装备给 {{ memberName(characterId) }} #{{ characterId }}
              </button>
              <button v-if="mine" class="btn" :disabled="disabled" @click="takeOff()">卸下</button>
              <p v-if="taken" class="hint">
                这件正被 {{ lib.wearerName(current.equippedBy) }} #{{ current.equippedBy }} 装备，要先在那位角色身上卸下才能换过来。
              </p>
              <p v-else-if="mine" class="hint">
                这件已经穿在 {{ memberName(characterId) }} #{{ characterId }} 身上。
              </p>
              <p v-else class="hint">装备后会换下该角色同部位的遗器，被换下的那件留在背包里。</p>
            </div>
          </template>
          <p v-else class="hint">点击左边的遗器查看详情。</p>
        </aside>
      </div>
    </div>
  </div>
</template>

<style scoped>
.picker {
  width: min(1120px, 100%);
  max-height: min(88dvh, 900px);
  grid-template-rows: auto auto minmax(0, 1fr);
}

.picker-head {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
}

.picker-body {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(260px, 340px);
  gap: 14px;
  align-items: start;
  min-height: 0;
}

.grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(104px, 1fr));
  gap: 10px;
  align-content: start;
  max-height: min(60dvh, 620px);
  padding-right: 4px;
  overflow-y: auto;
}

.thumb {
  position: relative;
  display: grid;
  grid-template-rows: auto minmax(0, 1fr) auto;
  gap: 2px;
  aspect-ratio: 1;
  padding: 7px 8px;
  border: 1px solid var(--line);
  border-radius: var(--r-sm);
  background: linear-gradient(160deg, var(--panel-3), var(--inset));
  color: var(--text);
  text-align: center;
  cursor: pointer;
  overflow: hidden;
  transition:
    transform var(--t-1) var(--ease-out),
    border-color var(--t-2) ease,
    box-shadow var(--t-2) ease;
}

.thumb:hover {
  transform: translateY(-2px);
  border-color: var(--line-strong);
}

.thumb.on {
  border-color: var(--ours);
  box-shadow: var(--glow-ours);
}

.thumb.taken {
  opacity: 0.62;
}

.thumb.star5 {
  border-color: rgba(255, 212, 121, 0.55);
}

.thumb.star4 {
  border-color: rgba(199, 125, 255, 0.5);
}

.thumb.star3 {
  border-color: rgba(111, 199, 255, 0.45);
}

.thumb.star2 {
  border-color: rgba(95, 224, 160, 0.4);
}

.thumb.star5 .glyph {
  color: var(--gold);
}

.thumb.star4 .glyph {
  color: #c77dff;
}

.thumb.star3 .glyph {
  color: #6fc7ff;
}

.thumb.star2 .glyph {
  color: var(--heal);
}

.t-top,
.t-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 4px;
  font-size: 10.5px;
  color: var(--dim);
}

.stars {
  color: var(--gold);
  font-size: 9.5px;
  letter-spacing: 0.5px;
}

.t-mid {
  display: grid;
  align-content: center;
  gap: 1px;
  min-width: 0;
}

.glyph {
  font-size: 26px;
  font-weight: 700;
  line-height: 1.05;
}

.t-set,
.t-main {
  display: block;
  overflow: hidden;
  font-size: 11px;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.t-set {
  color: var(--text);
}

.t-main {
  color: var(--dim);
}

.t-badge {
  padding: 0 5px;
  border-radius: var(--r-full);
  background: rgba(255, 107, 107, 0.18);
  color: var(--foe);
  font-size: 10px;
  line-height: 15px;
}

.t-badge.mine {
  background: rgba(86, 200, 245, 0.22);
  color: var(--ours);
}

.detail {
  display: grid;
  gap: 8px;
  align-content: start;
  padding: 12px;
  border: 1px solid var(--line);
  border-radius: var(--r-sm);
  background: var(--inset);
  max-height: min(60dvh, 620px);
  overflow-y: auto;
}

.d-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 10px;
}

.d-head b {
  letter-spacing: 0.04em;
}

.d-set {
  font-weight: 600;
}

.detail .pill {
  justify-self: start;
}

/* The buttons stay in reach however long the set bonuses run. */
.actions {
  position: sticky;
  bottom: 0;
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(120px, auto));
  gap: 8px;
  padding: 10px 0 12px;
  border-top: 1px solid var(--line-soft);
  background: var(--inset);
}

.actions .hint {
  grid-column: 1 / -1;
}

.affix,
.lines li {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  justify-content: space-between;
  gap: 4px 10px;
}

.affix {
  padding: 7px 10px;
  border: 1px solid var(--line-soft);
  border-radius: var(--r-sm);
  background: var(--panel-2);
  font-size: 13px;
}

.lines {
  display: grid;
  gap: 4px;
  margin: 0;
  padding: 8px 10px;
  border: 1px solid var(--line-soft);
  border-radius: var(--r-sm);
  background: var(--panel-2);
  font-size: 12.5px;
  list-style: none;
}

.value {
  color: var(--ours);
  font-size: 13px;
  font-variant-numeric: tabular-nums;
}

.effects {
  display: grid;
  gap: 6px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.effects > li {
  padding: 7px 10px;
  border: 1px solid var(--line-soft);
  border-radius: var(--r-sm);
  background: var(--panel-2);
  font-size: 12.5px;
}

.effects p {
  margin: 3px 0 0;
}

@media (max-width: 860px) {
  .picker-body {
    grid-template-columns: minmax(0, 1fr);
  }

  .grid,
  .detail {
    max-height: none;
  }
}
</style>

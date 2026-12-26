import { computed, ref, watch } from 'vue'
import { api } from '../api'
import { clampInt } from '../utils/format'
import { snap, run, error, characters, memberName, setUnboundedRelics as pushUnbounded } from './useSession'
import { useNav } from './useNav'
import { useGear } from './useGear'

// The saved relic library: the pieces the server keeps, each with a stable id and the member wearing it. This is
// the only place a piece is made or changed; every change goes to the server and comes back as a new snapshot.
const gear = useGear()
const catalog = gear.catalog
const slotList = gear.slotList

const slotFilter = ref('')
const wornFilter = ref('')
// The combined filter is the server's own: values inside one criterion are alternatives and every active
// criterion applies together. `filtered` stays null while nothing is asked, so the whole library shows as it is.
const setFilter = ref([])
const mainFilter = ref([])
const subCountFilter = ref([])
const filtered = ref(null)
const filterError = ref('')
let filterSeq = 0
const editing = ref(null)
const saveError = ref('')
const confirmId = ref(0)
const equipFor = ref(0)

// The wire carries int fields. Unbounded fields have no game-rule ceiling, only those field bounds; the
// promotion bound is the largest whose (promote + 1) * 2 still fits the engine's int rule.
const MAX_INT = 2147483647
const MAX_UNBOUNDED_PROMOTE = 1073741822

// The game's own limits on a relic's sub-attributes: five promotions shared by the whole piece, and level
// twelve at most. The switch lifts them, while the engine's own rule (level <= (promote + 1) * 2) applies either way.
const MAX_RELIC_PROMOTE = 5

const library = computed(() => (snap.value ? snap.value.relicLibrary || [] : []))
const unboundedRelics = computed(() => Boolean(snap.value && snap.value.unboundedRelics))

// ------------------------------------------------------------- piece rules

const setOptionsFor = (slot) => {
  if (!catalog.value) return []
  return catalog.value.sets.filter((set) => set.parts.some((part) => part.slot === slot))
}

const partOf = (setId, slot) => {
  if (!catalog.value) return null
  const set = catalog.value.sets.find((candidate) => candidate.id === setId)
  return set ? set.parts.find((part) => part.slot === slot) || null : null
}

const starOptions = (relic) => {
  const part = partOf(relic.setId, relic.slot)
  const top = part && part.rarity ? Math.min(5, part.rarity) : 5
  return [2, 3, 4, 5].filter((star) => star <= top)
}

const levelMax = (relic) => {
  if (unboundedRelics.value) return MAX_INT
  const part = partOf(relic.setId, relic.slot)
  return part && part.maxLevel !== null && part.maxLevel !== undefined ? part.maxLevel : 15
}

const mainOptions = (relic) => {
  if (!catalog.value) return []
  const bySlot = catalog.value.mainAttributes[relic.star] || {}
  return bySlot[relic.slot] || []
}

// The engine's own generator never rolls a sub-attribute equal to the main one, and a line already on the
// piece is not offered twice.
const subOptions = (relic, index) => {
  if (!catalog.value) return []
  return catalog.value.subAttributes.filter(
    (type) =>
      type !== relic.main && !relic.subs.some((sub, at) => at !== index && sub.type === type)
  )
}

const promoteUsed = (relic) => relic.subs.reduce((sum, sub) => sum + sub.promoteLevel, 0)

const promoteMax = (relic, index) =>
  unboundedRelics.value
    ? MAX_UNBOUNDED_PROMOTE
    : Math.max(0, MAX_RELIC_PROMOTE - promoteUsed(relic) + relic.subs[index].promoteLevel)

const levelCap = (promote) =>
  unboundedRelics.value ? Math.min(MAX_INT, (promote + 1) * 2) : Math.min(12, (promote + 1) * 2)

// A piece is brought back inside what the catalog allows for its set and slot, so an edit can never leave a
// combination the server would refuse.
function clampRelic(relic) {
  const stars = starOptions(relic)
  if (!stars.includes(relic.star)) {
    relic.star = stars[stars.length - 1]
  }
  relic.level = clampInt(relic.level, 0, levelMax(relic))
  const mains = mainOptions(relic)
  if (!mains.includes(relic.main)) {
    relic.main = mains[0] || ''
  }
  const seen = []
  relic.subs = relic.subs.filter((sub) => {
    if (sub.type === relic.main || seen.includes(sub.type)) return false
    seen.push(sub.type)
    return true
  })
  let remaining = MAX_RELIC_PROMOTE
  for (const sub of relic.subs) {
    sub.promoteLevel = clampInt(
      sub.promoteLevel,
      0,
      unboundedRelics.value ? MAX_UNBOUNDED_PROMOTE : Math.min(MAX_RELIC_PROMOTE, remaining)
    )
    remaining -= sub.promoteLevel
    sub.attributeLevel = clampInt(sub.attributeLevel, 0, levelCap(sub.promoteLevel))
  }
}

// A fresh piece in one slot: the first set that comes in it, at that set's own top star and level.
function blankRelic(slot) {
  const sets = setOptionsFor(slot)
  const set = sets.length ? sets[0] : null
  const part = set ? set.parts.find((candidate) => candidate.slot === slot) : null
  const star = part && part.rarity ? Math.min(5, part.rarity) : 5
  const mains = (catalog.value.mainAttributes[star] || {})[slot] || []
  return {
    setId: set ? set.id : 0,
    slot,
    star,
    level: part && part.maxLevel !== null && part.maxLevel !== undefined ? part.maxLevel : 15,
    main: mains[0] || '',
    subs: []
  }
}

function editSet(relic, setId) {
  relic.setId = Number(setId)
  clampRelic(relic)
}

function editStar(relic, star) {
  relic.star = Number(star)
  clampRelic(relic)
}

function editRelicLevel(relic, event) {
  relic.level = clampInt(event.target.value, 0, levelMax(relic))
  // Keep the displayed number in step even when clamping leaves the reactive value unchanged.
  event.target.value = relic.level
}

// While a number is still being typed the piece follows the field, so a re-render (another field changing)
// cannot wipe what was typed. The field itself is brought back inside its bounds when the edit is committed,
// by the edit above.
function editRelicLevelLive(relic, value) {
  relic.level = clampInt(value, 0, levelMax(relic))
}

function editMain(relic, main) {
  relic.main = main
  clampRelic(relic)
}

function addSub(relic) {
  if (relic.subs.length >= 4) return
  const options = subOptions(relic, -1)
  if (!options.length) return
  relic.subs.push({ type: options[0], promoteLevel: 0, attributeLevel: 0 })
}

function removeSub(relic, index) {
  relic.subs.splice(index, 1)
}

function editSubType(relic, index, type) {
  relic.subs[index].type = type
}

function editSubPromote(relic, index, event) {
  const sub = relic.subs[index]
  sub.promoteLevel = clampInt(event.target.value, 0, promoteMax(relic, index))
  sub.attributeLevel = clampInt(sub.attributeLevel, 0, levelCap(sub.promoteLevel))
  // A clamped value can equal the previous state, in which case Vue has no reactive change to render.
  // Put the clamped number back so the field never keeps showing a budget the relic does not have.
  event.target.value = sub.promoteLevel
}

function editSubLevel(relic, index, event) {
  const sub = relic.subs[index]
  sub.attributeLevel = clampInt(event.target.value, 0, levelCap(sub.promoteLevel))
  event.target.value = sub.attributeLevel
}

function editSubPromoteLive(relic, index, value) {
  const sub = relic.subs[index]
  sub.promoteLevel = clampInt(value, 0, promoteMax(relic, index))
  sub.attributeLevel = clampInt(sub.attributeLevel, 0, levelCap(sub.promoteLevel))
}

function editSubLevelLive(relic, index, value) {
  const sub = relic.subs[index]
  sub.attributeLevel = clampInt(value, 0, levelCap(sub.promoteLevel))
}

// The switch is a setting the server holds, so the rule is really lifted rather than only hidden on this screen.
async function setUnboundedRelics(value) {
  await pushUnbounded(value)
  if (editing.value) clampRelic(editing.value.relic)
}

// -------------------------------------------------------------------- list

const worn = (item) => item.equippedBy !== null && item.equippedBy !== undefined

const total = computed(() => library.value.length)
const wornCount = computed(() => library.value.filter(worn).length)
const slotCount = (slot) => library.value.filter((item) => item.slot === slot).length

// What the screen shows: the server's answer while a criterion is set, the whole library otherwise.
const pieces = computed(() => filtered.value || library.value)

// ---------------------------------------------------------- engine values

// The numbers on a piece are the engine's own, and every piece that still needs them is asked for in ONE
// call. A piece is asked once per shape it has (set, slot, star, level, main and subs), so a filter that
// shows the same piece again costs nothing and an edited piece is asked again. The server refuses the
// whole batch when one piece cannot be built, so that case falls back to asking piece by piece and only
// the piece the engine cannot build is left without numbers.
const valueCache = ref({})
let valueBusy = false
let valueAgain = false

const shapeOf = (item) =>
  JSON.stringify([item.setId, item.slot, item.star, item.level, item.main, item.subs])

// One piece at a time, a few at once: the fallback for a refused batch.
async function askOneByOne(jobs) {
  const out = {}
  let at = 0
  const worker = async () => {
    while (at < jobs.length) {
      const job = jobs[at++]
      try {
        out[job.id] = await api.relicPreview(job.id)
      } catch (refused) {
        out[job.id] = null
      }
    }
  }
  await Promise.all(Array.from({ length: 6 }, worker))
  return out
}

async function askValues(items) {
  // One batch at a time; whatever changed meanwhile is asked for when it lands.
  if (valueBusy) {
    valueAgain = true
    return
  }
  const jobs = []
  const seen = new Set()
  for (const item of items) {
    const shape = shapeOf(item)
    const known = valueCache.value[item.id]
    if (known && known.shape === shape) continue
    if (seen.has(item.id)) continue
    seen.add(item.id)
    jobs.push({ id: item.id, shape })
  }
  if (!jobs.length) return

  valueBusy = true
  try {
    let answers
    try {
      answers = await api.relicPreviews(jobs.map((job) => job.id))
    } catch (refused) {
      answers = await askOneByOne(jobs)
    }
    const next = { ...valueCache.value }
    for (const job of jobs) {
      const answer = answers ? answers[String(job.id)] : null
      next[job.id] = { shape: job.shape, preview: answer === undefined ? null : answer }
    }
    valueCache.value = next
  } finally {
    valueBusy = false
    if (valueAgain) {
      valueAgain = false
      askValues(pieces.value)
    }
  }
}

// What the engine built for the pieces on screen, by library id. A piece whose shape changed since its
// answer is left out until the new answer lands.
const pieceValues = computed(() => {
  const map = new Map()
  for (const item of pieces.value) {
    const known = valueCache.value[item.id]
    if (known && known.shape === shapeOf(item)) map.set(item.id, known.preview)
  }
  return map
})

const mainValue = (item) => {
  const built = pieceValues.value.get(item.id)
  return built && built.main ? gear.affixText(built.main) : ''
}

const subValue = (item, index) => {
  const built = pieceValues.value.get(item.id)
  return built && built.subs && built.subs[index] ? gear.affixText(built.subs[index]) : ''
}

// What the filter may ask about. The main attributes are the union the catalog allows on any slot at any
// star, so every chip carries a value the server accepts.
const mainStatOptions = computed(() => {
  const seen = new Set()
  if (!catalog.value) return []
  for (const bySlot of Object.values(catalog.value.mainAttributes || {})) {
    for (const list of Object.values(bySlot || {})) {
      for (const type of list) seen.add(type)
    }
  }
  return [...seen]
})

// The sets the filter may ask about, split by the largest piece count the set's own effects need: a set
// that has a four-piece effect, and one that only ever asks for two. Both groups are still one criterion
// on the wire, so picking across them stays "any of".
const setGroups = computed(() => {
  const groups = [
    { key: '2', label: '2 件套', sets: [] },
    { key: '4', label: '4 件套', sets: [] }
  ]
  const rest = { key: 'other', label: '其他', sets: [] }
  for (const set of catalog.value ? catalog.value.sets : []) {
    const need = (set.effects || []).reduce((top, effect) => Math.max(top, Number(effect.require) || 0), 0)
    const group = groups.find((one) => one.key === String(need)) || rest
    group.sets.push(set)
  }
  return [...groups, rest].filter((group) => group.sets.length)
})

const subCountOptions = [0, 1, 2, 3, 4]

const activeFilters = computed(
  () =>
    Boolean(slotFilter.value) ||
    Boolean(wornFilter.value) ||
    setFilter.value.length > 0 ||
    mainFilter.value.length > 0 ||
    subCountFilter.value.length > 0
)

// Two quick edits ask two questions; only the answer to the LAST one may land on screen.
async function runFilter() {
  const seq = ++filterSeq
  if (!activeFilters.value) {
    filtered.value = null
    filterError.value = ''
    return
  }
  const query = {
    setIds: setFilter.value.length ? [...setFilter.value] : null,
    slots: slotFilter.value ? [slotFilter.value] : null,
    subCounts: subCountFilter.value.length ? [...subCountFilter.value] : null,
    mainStats: mainFilter.value.length ? [...mainFilter.value] : null,
    worn: wornFilter.value || 'all'
  }
  try {
    const answer = await api.filterRelics(query)
    if (seq !== filterSeq) return
    filtered.value = Array.isArray(answer) ? answer : []
    filterError.value = ''
  } catch (refused) {
    if (seq !== filterSeq) return
    filtered.value = []
    filterError.value = refused.message
  }
}

// The library changed under the filter (a piece saved, equipped or removed), so its answer is stale.
watch(library, () => {
  if (activeFilters.value) runFilter()
})

// The numbers are asked for only while the library is on screen: no other screen shows them.
const { view } = useNav()
watch(
  [pieces, view],
  ([list, screen]) => {
    if (screen === 'library') askValues(list)
  },
  { immediate: true }
)

function toggleIn(list, value) {
  const at = list.value.indexOf(value)
  if (at >= 0) list.value.splice(at, 1)
  else list.value.push(value)
  runFilter()
}

const toggleSet = (id) => toggleIn(setFilter, Number(id))
const toggleMain = (type) => toggleIn(mainFilter, type)
const toggleSubCount = (count) => toggleIn(subCountFilter, Number(count))

// Who a piece may be put on: every created character, in the party or not, which is exactly whom the
// server accepts. Each copy wears its own pieces, so two copies of one template are told apart by their id.
const wearers = computed(() =>
  characters.value.map((one) => ({
    id: one.id,
    cid: one.cid,
    name: memberName(one.id)
  }))
)

const wearerName = (id) => (id === null || id === undefined ? '' : memberName(id))

// What one created character wears, read the way the server states it: the character names the library ids.
const wornPieces = (id) => {
  const member = characters.value.find((one) => one.id === id)
  if (!member) return []
  return (member.relicIds || [])
    .map((relicId) => library.value.find((item) => item.id === relicId))
    .filter(Boolean)
}

const pieceIn = (id, slot) => wornPieces(id).find((item) => item.slot === slot) || null

// Every saved piece in one slot, in id order, for a screen that puts one of them on a member.
const piecesIn = (slot) => library.value.filter((item) => item.slot === slot)

async function openLibrary() {
  error.value = ''
  if (!(await gear.loadCatalog())) return
  slotFilter.value = ''
  wornFilter.value = ''
  setFilter.value = []
  mainFilter.value = []
  subCountFilter.value = []
  filtered.value = null
  filterError.value = ''
  confirmId.value = 0
  equipFor.value = 0
  closeEditor()
  useNav().go('library')
}

function pickSlot(slot) {
  slotFilter.value = slot
  runFilter()
}

function pickWorn(kind) {
  wornFilter.value = kind
  runFilter()
}

function clearFilters() {
  slotFilter.value = ''
  wornFilter.value = ''
  setFilter.value = []
  mainFilter.value = []
  subCountFilter.value = []
  runFilter()
}

// ------------------------------------------------------------------ editor

function toRequest(relic) {
  return {
    setId: relic.setId,
    slot: relic.slot,
    star: relic.star,
    level: relic.level,
    main: relic.main,
    subs: relic.subs.map((sub) => ({
      type: sub.type,
      promoteLevel: sub.promoteLevel,
      attributeLevel: sub.attributeLevel
    }))
  }
}

function openCreate() {
  const slot = slotFilter.value || (slotList.value.length ? slotList.value[0] : 'HEAD')
  editing.value = { id: null, equippedBy: null, relic: blankRelic(slot) }
  saveError.value = ''
}

function openEdit(item) {
  editing.value = {
    id: item.id,
    equippedBy: item.equippedBy,
    relic: {
      setId: item.setId,
      slot: item.slot,
      star: item.star,
      level: item.level,
      main: item.main,
      subs: (item.subs || []).map((sub) => ({
        type: sub.type,
        promoteLevel: sub.promoteLevel,
        attributeLevel: sub.attributeLevel
      }))
    }
  }
  saveError.value = ''
}

// A saved piece keeps the slot it was made in; only a new one picks, and picking rebuilds the piece for that slot.
function changeSlot(slot) {
  if (!editing.value || editing.value.id !== null) return
  editing.value.relic = blankRelic(slot)
}

function closeEditor() {
  editing.value = null
  saveError.value = ''
}

async function save() {
  const one = editing.value
  if (!one) return false
  const relic = toRequest(one.relic)
  const ok =
    one.id === null
      ? await run(() => api.createRelic(relic))
      : await run(() => api.updateRelic(one.id, relic))
  if (ok) {
    closeEditor()
  } else {
    saveError.value = error.value
  }
  return ok
}

// ----------------------------------------------------------------- actions

function toggleEquipFor(id) {
  equipFor.value = equipFor.value === id ? 0 : id
  confirmId.value = 0
}

async function equip(id, characterId) {
  const ok = await run(() => api.equipRelic(id, characterId))
  if (ok) equipFor.value = 0
  return ok
}

const unequip = (id) => run(() => api.unequipRelic(id))

// Deleting is asked twice: the first click arms it, the second one does it.
function askRemove(id) {
  confirmId.value = confirmId.value === id ? 0 : id
  equipFor.value = 0
}

async function remove(id) {
  const ok = await run(() => api.deleteRelic(id))
  confirmId.value = 0
  return ok
}

export function useLibrary() {
  return {
    library,
    slotList,
    pieces,
    total,
    wornCount,
    slotCount,
    wearers,
    wearerName,
    worn,
    wornPieces,
    pieceIn,
    piecesIn,
    slotFilter,
    wornFilter,
    editing,
    saveError,
    confirmId,
    equipFor,
    unboundedRelics,
    MAX_RELIC_PROMOTE,
    slotName: gear.slotName,
    attrName: gear.attrName,
    setName: gear.setName,
    setOptionsFor,
    starOptions,
    levelMax,
    mainOptions,
    subOptions,
    promoteUsed,
    promoteMax,
    levelCap,
    editSet,
    editStar,
    editRelicLevel,
    editRelicLevelLive,
    editMain,
    addSub,
    removeSub,
    editSubType,
    editSubPromote,
    editSubPromoteLive,
    editSubLevel,
    editSubLevelLive,
    setUnboundedRelics,
    setFilter,
    mainFilter,
    subCountFilter,
    filterError,
    activeFilters,
    setGroups,
    mainStatOptions,
    subCountOptions,
    mainValue,
    subValue,
    toggleSet,
    toggleMain,
    toggleSubCount,
    clearFilters,
    openLibrary,
    pickSlot,
    pickWorn,
    openCreate,
    openEdit,
    changeSlot,
    closeEditor,
    save,
    toggleEquipFor,
    equip,
    unequip,
    askRemove,
    remove
  }
}

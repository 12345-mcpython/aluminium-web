import { computed, ref } from 'vue'
import { api } from '../api'
import { clampInt } from '../utils/format'
import { snap, run, error, memberName, setUnboundedRelics as pushUnbounded } from './useSession'
import { useNav } from './useNav'
import { useGear } from './useGear'

// The saved relic library: the pieces the server keeps, each with a stable id and the member wearing it. This is
// the only place a piece is made or changed; every change goes to the server and comes back as a new snapshot.
const gear = useGear()
const catalog = gear.catalog
const slotList = gear.slotList

const slotFilter = ref('')
const wornFilter = ref('')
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

const pieces = computed(() =>
  library.value.filter((item) => {
    if (slotFilter.value && item.slot !== slotFilter.value) return false
    if (wornFilter.value === 'worn') return worn(item)
    if (wornFilter.value === 'free') return !worn(item)
    return true
  })
)

// Who a piece may be put on: the party the next battle is built with, which is exactly whom the server accepts.
const wearers = computed(() =>
  (snap.value ? snap.value.loadouts || [] : []).map((member) => ({
    cid: member.cid,
    name: memberName(member.cid)
  }))
)

const wearerName = (cid) => (cid === null || cid === undefined ? '' : memberName(cid))

// What one member wears, read the way the server states it: the loadout names the library ids.
const wornPieces = (cid) => {
  const member = (snap.value ? snap.value.loadouts || [] : []).find((one) => one.cid === cid)
  if (!member) return []
  return (member.relicIds || [])
    .map((id) => library.value.find((item) => item.id === id))
    .filter(Boolean)
}

const pieceIn = (cid, slot) => wornPieces(cid).find((item) => item.slot === slot) || null

// Every saved piece in one slot, in id order, for a screen that puts one of them on a member.
const piecesIn = (slot) => library.value.filter((item) => item.slot === slot)

async function openLibrary() {
  error.value = ''
  if (!(await gear.loadCatalog())) return
  slotFilter.value = ''
  wornFilter.value = ''
  confirmId.value = 0
  equipFor.value = 0
  closeEditor()
  useNav().go('library')
}

function pickSlot(slot) {
  slotFilter.value = slot
}

function pickWorn(kind) {
  wornFilter.value = kind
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

async function equip(id, cid) {
  const ok = await run(() => api.equipRelic(id, cid))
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

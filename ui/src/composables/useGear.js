import { computed, ref } from 'vue'
import { api } from '../api'
import { clampInt } from '../utils/format'
import { snap, characters, memberName, applyLoadouts, error, busy } from './useSession'
import { useNav } from './useNav'

// The light cones, drafted per created character. Relics are not drafted here: they live in the relic
// library and are equipped from there. The numbers on these screens are never computed here: they are the
// engine's answer to a preview request.
const catalog = ref(null)
const gearId = ref(0)
const drafts = ref({})
const preview = ref(null)
const previewError = ref('')
const previewBusy = ref(false)
const weaponQuery = ref('')
const weaponPath = ref('')
const gearApplied = ref(false)

// Which roster the drafts on screen were built for, so the two equipment screens share one set of drafts and
// a cone changed on one is still there on the other.
let draftsKey = ''
let previewTimer = null
let previewSeq = 0

const slotList = computed(() => (catalog.value ? catalog.value.slots : []))
const slotName = (slot) => (catalog.value && catalog.value.slotNames[slot]) || slot
const attrName = (type) => (catalog.value && catalog.value.attributes[type]) || type
const draft = computed(() => drafts.value[gearId.value] || null)

// Every created character may be equipped here, in the party or not: copies outside the party are built up
// on their own and swapped in later.
const gearMembers = computed(() =>
  characters.value.map((one) => ({
    id: one.id,
    cid: one.cid,
    name: memberName(one.id),
    inParty: Boolean(one.inParty)
  }))
)

function draftFrom(member) {
  const next = {
    id: member.id,
    cid: member.cid,
    level: member.level,
    eidolonRank: Number(member.eidolonRank) || 0,
    weapon: null,
    exRank: Boolean(member.exRank)
  }
  if (member.weaponId !== null && member.weaponId !== undefined) {
    next.weapon = {
      id: member.weaponId,
      level: member.weaponLevel,
      promoted: Boolean(member.weaponPromoted),
      rank: member.weaponRank
    }
  }
  return next
}

async function loadCatalog() {
  if (catalog.value) return true
  try {
    catalog.value = await api.equipment()
    return true
  } catch (failed) {
    error.value = failed.message
    return false
  }
}

// Both equipment screens read the SAME drafts, and only rebuild them when the roster itself changed.
function enterGear() {
  const list = characters.value
  const key = list.map((one) => one.id).join(',')
  if (key !== draftsKey) {
    const next = {}
    for (const member of list) {
      next[member.id] = draftFrom(member)
    }
    drafts.value = next
    draftsKey = key
    const inParty = list.find((one) => one.inParty)
    gearId.value = inParty ? inParty.id : list.length ? list[0].id : 0
  } else {
    // The settings screen can change these beside the gear drafts; keep the drafts on the latest choice so
    // applying equipment does not send an older EX rank or Eidolon rank back.
    for (const member of list) {
      const one = drafts.value[member.id]
      if (one) {
        one.exRank = Boolean(member.exRank)
        one.eidolonRank = Number(member.eidolonRank) || 0
      }
    }
  }
  weaponQuery.value = ''
  weaponPath.value = ''
  preview.value = null
  previewError.value = ''
  gearApplied.value = false
  requestPreview()
}

// The light cones have a screen of their own, and the relics another.
async function openWeapon() {
  error.value = ''
  if (!(await loadCatalog())) return
  enterGear()
  useNav().go('weapon')
}

async function openRelic() {
  error.value = ''
  if (!(await loadCatalog())) return
  enterGear()
  useNav().go('relic')
}

// The wire carries one created character's light cone, level, ranks and skill levels, named by its own id.
// The relics it wears are not part of this request: the server reads them from the library, so nothing here
// can set, replace or clear a piece.
function toRequest(one, levels) {
  return {
    characterId: one.id,
    level: one.level,
    exRank: Boolean(one.exRank),
    eidolonRank: Number(one.eidolonRank) || 0,
    weapon: one.weapon
      ? {
          id: one.weapon.id,
          level: one.weapon.level,
          promoted: one.weapon.promoted,
          rank: one.weapon.rank
        }
      : null,
    // Only a map of slot to level belongs here; anything else (an index, say) would be refused by the server.
    skillLevels: levels && typeof levels === 'object' ? levels : null
  }
}

function requestPreview() {
  clearTimeout(previewTimer)
  previewTimer = setTimeout(runPreview, 250)
}

async function runPreview() {
  const one = drafts.value[gearId.value]
  if (!one) {
    preview.value = null
    return
  }
  // Two quick edits ask two questions; only the answer to the LAST one may land on screen.
  const seq = ++previewSeq
  previewBusy.value = true
  previewError.value = ''
  try {
    const answer = await api.preview(toRequest(one))
    if (seq === previewSeq) {
      preview.value = answer
    }
  } catch (refused) {
    if (seq === previewSeq) {
      preview.value = null
      previewError.value = refused.message
    }
  } finally {
    if (seq === previewSeq) {
      previewBusy.value = false
    }
  }
}

function pickMember(id) {
  gearId.value = id
  preview.value = null
  previewError.value = ''
  requestPreview()
}

// The equipment is applied when a battle is BUILT, so applying it names what the NEXT battle wears. Only
// the character on screen is sent: every other copy keeps its own configuration. The skill levels go with
// it, because the server rebuilds them from this request.
async function applyGear() {
  const one = drafts.value[gearId.value]
  if (!one) return
  const saved = characters.value.find((member) => member.id === one.id)
  gearApplied.value = await applyLoadouts([toRequest(one, saved ? saved.skillLevels : null)])
}

// ------------------------------------------------------------- light cone

// The path a light cone belongs to, in the engine's own words. A type its Path table does not name keeps the
// data's spelling rather than being given a name nobody wrote.
const pathLabel = (type) => (catalog.value && catalog.value.pathNames[type]) || type

// The engine's own order of the nine paths, so the list does not reshuffle between screens.
const pathOrder = computed(() => Object.keys((catalog.value && catalog.value.pathNames) || {}))

const byPathOrder = (left, right) => {
  const at = pathOrder.value.indexOf(left)
  const bt = pathOrder.value.indexOf(right)
  if (at >= 0 && bt >= 0) return at - bt
  if (at >= 0) return -1
  if (bt >= 0) return 1
  return String(left).localeCompare(String(right))
}

const weaponPaths = computed(() => {
  if (!catalog.value) return []
  const counts = new Map()
  for (const w of catalog.value.weapons) {
    counts.set(w.type, (counts.get(w.type) || 0) + 1)
  }
  return [...counts.keys()].sort(byPathOrder).map((type) => ({
    type,
    label: pathLabel(type),
    count: counts.get(type)
  }))
})

const weaponOptions = computed(() => {
  if (!catalog.value) return []
  const query = weaponQuery.value.trim().toLowerCase()
  return catalog.value.weapons.filter((w) => {
    if (weaponPath.value && w.type !== weaponPath.value) return false
    if (!query) return true
    return (
      w.name.toLowerCase().includes(query) ||
      w.nameCn.includes(query) ||
      String(w.type).toLowerCase().includes(query) ||
      pathLabel(w.type).includes(query)
    )
  })
})

// One group per path, so one long list reads as a few short ones. The cone already worn stays selectable even
// when the filter hides it, so the box never reads as "nothing equipped".
const weaponGroups = computed(() => {
  if (!catalog.value) return []
  const groups = new Map()
  for (const w of weaponOptions.value) {
    if (!groups.has(w.type)) groups.set(w.type, [])
    groups.get(w.type).push(w)
  }
  const out = [...groups.entries()]
    .sort((left, right) => byPathOrder(left[0], right[0]))
    .map(([type, items]) => ({ type, label: pathLabel(type), items }))
  const one = draft.value
  const worn =
    one && one.weapon && catalog.value
      ? catalog.value.weapons.find((w) => w.id === one.weapon.id)
      : null
  if (worn && !weaponOptions.value.some((w) => w.id === worn.id)) {
    out.unshift({ type: '__worn__', label: '当前装备', items: [worn] })
  }
  return out
})

const weaponInfo = computed(() => {
  const one = draft.value
  if (!catalog.value || !one || !one.weapon) return null
  return catalog.value.weapons.find((w) => w.id === one.weapon.id) || null
})

const weaponRankInfo = computed(() => {
  const one = draft.value
  if (!weaponInfo.value || !one || !one.weapon) return null
  return weaponInfo.value.ranks.find((r) => r.rank === one.weapon.rank) || null
})

function pickWeapon(id) {
  const one = drafts.value[gearId.value]
  if (!id) {
    one.weapon = null
  } else {
    const keep = one.weapon
    one.weapon = {
      id: Number(id),
      level: keep ? keep.level : 80,
      promoted: keep ? keep.promoted : true,
      rank: keep ? keep.rank : 1
    }
  }
  requestPreview()
}

function setWeaponLevel(value) {
  const one = drafts.value[gearId.value]
  one.weapon.level = clampInt(value, 1, 80)
  requestPreview()
}

function setWeaponPromoted(value) {
  const one = drafts.value[gearId.value]
  one.weapon.promoted = Boolean(value)
  requestPreview()
}

function setWeaponRank(value) {
  const one = drafts.value[gearId.value]
  one.weapon.rank = clampInt(value, 1, 5)
  requestPreview()
}

// ----------------------------------------------------------------- preview

// The relic the engine built for one slot, out of what this character wears in the library.
const previewRelic = (slot) =>
  preview.value ? preview.value.relics.find((relic) => relic.slot === slot) || null : null

// The engine's own number for one affix, as the screen writes it: a ratio is a percentage with two
// decimals, a plain number - speed among them - with one.
const affixText = (affix) => {
  if (!affix) return ''
  return affix.percent ? (affix.value * 100).toFixed(2) + '%' : affix.value.toFixed(1)
}

const grantText = (grant) =>
  grant.percent ? (grant.value * 100).toFixed(1).replace(/\.0$/, '') + '%' : Math.round(grant.value)

const setName = (setId) => {
  if (!catalog.value) return String(setId)
  const set = catalog.value.sets.find((candidate) => candidate.id === setId)
  return set ? set.nameCn || set.name : '无套装'
}

const weaponNameOf = (id) => {
  const found = catalog.value ? catalog.value.weapons.find((w) => w.id === id) : null
  return found ? found.nameCn || found.name : '#' + id
}

export function useGear() {
  return {
    catalog,
    gearId,
    drafts,
    draft,
    preview,
    previewError,
    previewBusy,
    weaponQuery,
    weaponPath,
    gearApplied,
    gearMembers,
    slotList,
    slotName,
    attrName,
    weaponPaths,
    weaponOptions,
    weaponGroups,
    weaponInfo,
    weaponRankInfo,
    pathLabel,
    busy,
    loadCatalog,
    openWeapon,
    openRelic,
    pickMember,
    applyGear,
    pickWeapon,
    setWeaponLevel,
    setWeaponPromoted,
    setWeaponRank,
    requestPreview,
    previewRelic,
    affixText,
    grantText,
    setName,
    weaponNameOf
  }
}

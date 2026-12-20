<script setup>
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { api } from './api'

const snap = ref(null)
const roster = ref([])
const error = ref('')
const busy = ref(false)
const auto = ref(false)
const chosenSlot = ref('')
const showPicker = ref(false)
const picked = ref([])
const pickedTech = ref([])
const epoch = ref(0)
const view = ref('menu')
const settingsDirty = ref(false)

let source = null
let timer = null

async function run(action) {
  busy.value = true
  error.value = ''
  try {
    snap.value = await action()
  } catch (refused) {
    error.value = refused.message
  } finally {
    busy.value = false
  }
}

const advance = (letAi = false) => run(() => api.advance(letAi))
const forget = () => run(() => api.forget())
const filter = () => run(() => api.filter())
const ultra = (member) => run(() => api.ultra(member))

async function newBattle(ids, techniques) {
  await run(() => api.reset(ids, techniques))
  epoch.value += 1
}

const restart = () => newBattle([])
const startPicked = () => {
  showPicker.value = false
  settingsDirty.value = false
  return newBattle([...picked.value], [...pickedTech.value]).then(() => {
    view.value = 'battle'
  })
}

// The menu's own start: enter the fight that is already built, unless a setting changed since it was --
// settings are applied when a battle is built, so the change has to reach a new battle to mean anything.
async function enterBattle() {
  if (settingsDirty.value && snap.value) {
    await newBattle(
      [...snap.value.partyIds],
      techniques.value.filter((t) => t.on).map((t) => t.cid)
    )
    settingsDirty.value = false
  }
  view.value = 'battle'
}

const toMenu = () => {
  view.value = 'menu'
}

const applyEnemyLevel = (level) =>
  run(() => api.settings(Number(level))).then(() => {
    settingsDirty.value = true
  })

const toggleTechnique = (cid) =>
  run(() => api.technique(cid)).then(() => {
    settingsDirty.value = true
  })

// The seven elements the engine knows, as the screen shows them. The wire carries the data's own
// spelling ("Fire", "thunder", "FIRE"), so every lookup goes through toLowerCase.
const ELEMENTS = {
  physical: { label: '物理', color: '#c9ced6' },
  fire: { label: '火', color: '#ff6b4a' },
  ice: { label: '冰', color: '#6fc7ff' },
  thunder: { label: '雷', color: '#c77dff' },
  wind: { label: '风', color: '#5fe0b0' },
  quantum: { label: '量子', color: '#7f8cff' },
  imaginary: { label: '虚数', color: '#ffd24a' }
}

const elInfo = (name) => ELEMENTS[String(name || '').toLowerCase()] || null
const elLabel = (name) => (elInfo(name) ? elInfo(name).label : name)
const elStyle = (name) => ({ '--el': elInfo(name) ? elInfo(name).color : '#8b93a1' })

const whole = (value) => Math.round(value)
const ratio = (part, total) => (total > 0 ? Math.min(1, Math.max(0, part / total)) : 0)
const keyOf = (unit) => unit.camp + ':' + unit.index

const skills = computed(() => (snap.value ? snap.value.skills : []))
const chosenSkill = computed(() => skills.value.find((s) => s.slot === chosenSlot.value) || null)
const maxMembers = computed(() => (snap.value ? snap.value.maxMembers : 3))
const nextActor = computed(() => (snap.value ? snap.value.nextActor : ''))
const techniques = computed(() => (snap.value ? snap.value.techniques : []))
const enemyLevels = computed(() => (snap.value ? snap.value.enemyLevels : []))

// Our own turn has to be ordered before it can be taken: an inserted ultimate is not a turn.
const needsOrder = computed(() => Boolean(snap.value && snap.value.awaitingOrders && !snap.value.hasOrders))

const verdict = computed(() => {
  if (!snap.value) return ''
  if (snap.value.status === 'WIN') return '我方胜利'
  if (snap.value.status === 'LOSE') return '我方失败'
  return ''
})

watch(skills, (list) => {
  if (!list.some((s) => s.slot === chosenSlot.value)) {
    chosenSlot.value = ''
  }
})

// ------------------------------------------------------------------ auto play

function kick() {
  clearTimeout(timer)
  if (!auto.value || !snap.value || snap.value.over) return
  timer = setTimeout(() => advance(true), 350)
}

watch([snap, auto], () => {
  if (snap.value && snap.value.over) {
    auto.value = false
  }
  kick()
})

// ------------------------------------------------------- action value tween

const avShown = ref({})
const avFrames = new Map()

function tweenAv(name, to) {
  const from = avShown.value[name] === undefined ? to : avShown.value[name]
  if (avFrames.has(name)) {
    cancelAnimationFrame(avFrames.get(name))
    avFrames.delete(name)
  }
  if (Math.abs(from - to) < 0.05) {
    avShown.value[name] = to
    return
  }
  const started = performance.now()
  const duration = 700
  const step = (now) => {
    const t = Math.min(1, (now - started) / duration)
    const eased = 1 - Math.pow(1 - t, 3)
    avShown.value[name] = from + (to - from) * eased
    if (t < 1) {
      avFrames.set(name, requestAnimationFrame(step))
    } else {
      avShown.value[name] = to
      avFrames.delete(name)
    }
  }
  avFrames.set(name, requestAnimationFrame(step))
}

const axisRows = computed(() => {
  if (!snap.value) return []
  return snap.value.axis.map((place) => ({
    name: place.name,
    ours: place.ours,
    gauge: place.gauge,
    shown: avShown.value[place.name] === undefined ? place.actionValue : avShown.value[place.name]
  }))
})

// ------------------------------------------------------------ hit feedback

const losing = ref({})
const losingT = ref({})
const lastToughness = {}
const shaking = ref({})
const floaters = ref([])
const lastHp = {}

let floatId = 0
let jitterAt = 0
const JITTER = [-18, 12, -6, 20, -12, 8, 0, 16, -20, 6]
let seenLog = 0

function floatsFor(unit) {
  const key = keyOf(unit)
  return floaters.value.filter((f) => f.key === key)
}

function pushFloat(key, text, kind) {
  const id = ++floatId
  const offset = JITTER[jitterAt % JITTER.length]
  jitterAt += 1
  floaters.value.push({ id, key, text, kind, offset })
  setTimeout(() => {
    floaters.value = floaters.value.filter((f) => f.id !== id)
  }, 1500)
}

function parseFloats(entry) {
  const out = []
  for (const raw of entry.action.split(',')) {
    const segment = raw.trim()
    const hit = segment.match(/([-+])?\s*([\d.]+k?)\s+to\s+(.+)$/)
    if (hit) {
      const target = hit[3].replace(/\s*\[[^\]]*\]\s*$/, '').replace(/\s*\([^)]*\)\s*$/, '').trim()
      const shielded = /shield/i.test(segment)
      const kind = hit[1] === '+' || shielded ? (shielded ? 'shield' : 'heal') : 'damage'
      out.push({ target, text: (kind === 'damage' ? '-' : '+') + hit[2], kind })
      continue
    }
    const broke = segment.match(/^breaks\s+(.+?)\s*\(/)
    if (broke) {
      out.push({ target: broke[1].trim(), text: 'BREAK', kind: 'break' })
    }
  }
  return out
}

function noteNewLog(entries, units) {
  if (entries.length < seenLog) {
    seenLog = entries.length
    return
  }
  const fresh = entries.slice(seenLog)
  seenLog = entries.length
  const byName = {}
  for (const unit of units) {
    byName[unit.name] = keyOf(unit)
  }
  for (const entry of fresh) {
    for (const hit of parseFloats(entry)) {
      const key = byName[hit.target]
      if (key) {
        pushFloat(key, hit.text, hit.kind)
      }
    }
  }
}

watch(snap, (value) => {
  if (!value) return
  const units = [...value.party, ...value.enemies]
  for (const unit of units) {
    const key = keyOf(unit)
    const before = lastHp[key]
    lastHp[key] = unit.hp
    if (before !== undefined && unit.hp < before - 0.5) {
      losing.value[key] = true
      shaking.value[key] = true
      setTimeout(() => {
        losing.value[key] = false
        shaking.value[key] = false
      }, 1300)
    }
    const beforeToughness = lastToughness[key]
    lastToughness[key] = unit.toughness
    if (beforeToughness !== undefined && unit.toughness < beforeToughness - 0.5) {
      losingT.value[key] = true
      setTimeout(() => {
        losingT.value[key] = false
      }, 1300)
    }
  }
  for (const place of value.axis) {
    tweenAv(place.name, place.actionValue)
  }
  noteNewLog(value.log, units)
})

const roundBanner = ref(0)

watch(
  () => (snap.value ? snap.value.round : 0),
  (round, before) => {
    if (round && before && round > before) {
      roundBanner.value = round
      setTimeout(() => {
        roundBanner.value = 0
      }, 1500)
    }
  }
)

// ------------------------------------------------------------------ actions

const targetableIds = computed(() =>
  new Set(chosenSkill.value ? chosenSkill.value.targets.map((t) => t.id) : [])
)

function isTargetable(unit) {
  return targetableIds.value.has(keyOf(unit))
}

// Whether the chosen skill's element is one this unit is weak to: the hit would shave its toughness bar.
function weakHit(unit) {
  const element = chosenSkill.value ? chosenSkill.value.element : ''
  return Boolean(element) && (unit.weaknesses || []).includes(element)
}

function pickUnit(unit) {
  if (isTargetable(unit)) {
    order(keyOf(unit))
  }
}

// ------------------------------------------------------------------- panel

// The unit whose attribute panel is open, kept as a key so the panel follows the battle as it goes on.
const panelKey = ref('')
const panel = computed(() => {
  if (!snap.value || !panelKey.value) return null
  const all = [...snap.value.party, ...snap.value.enemies]
  return all.find((u) => keyOf(u) === panelKey.value) || null
})

const openPanel = (unit) => {
  panelKey.value = keyOf(unit)
}

const statText = (row) =>
  row.percent ? (row.value * 100).toFixed(1).replace(/\.0$/, '') + '%' : whole(row.value)

function toggleSkill(slot) {
  chosenSlot.value = chosenSlot.value === slot ? '' : slot
}

function order(targetId) {
  const slot = chosenSlot.value
  chosenSlot.value = ''
  return run(() => api.order(slot, targetId))
}

function openPicker() {
  picked.value = snap.value ? [...snap.value.partyIds] : []
  pickedTech.value = techniques.value.filter((t) => t.on).map((t) => t.cid)
  showPicker.value = true
}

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

// A party member's technique for the battle this picker starts. Three characters in the current content cannot
// start a battle with their technique declared, so the switch has to be reachable before the fight, not only after.
function togglePickedTech(id) {
  const at = pickedTech.value.indexOf(id)
  if (at >= 0) {
    pickedTech.value.splice(at, 1)
  } else {
    pickedTech.value.push(id)
  }
}

// ---------------------------------------------------------------- equipment

const catalog = ref(null)
const gearCid = ref(0)
const drafts = ref({})
const preview = ref(null)
const previewError = ref('')
const previewBusy = ref(false)
const weaponQuery = ref('')
let previewTimer = null
let previewSeq = 0

const clampInt = (value, low, high) => {
  const number = Math.floor(Number(value))
  if (!Number.isFinite(number)) return low
  return Math.min(high, Math.max(low, number))
}

const slotList = computed(() => (catalog.value ? catalog.value.slots : []))
const slotName = (slot) => (catalog.value && catalog.value.slotNames[slot]) || slot
const attrName = (type) => (catalog.value && catalog.value.attributes[type]) || type
const draft = computed(() => drafts.value[gearCid.value] || null)
const gearMembers = computed(() =>
  (snap.value ? snap.value.loadouts || [] : []).map((member) => ({
    cid: member.cid,
    name: memberName(member.cid)
  }))
)

function memberName(cid) {
  const found = (snap.value ? snap.value.techniques : []).find((t) => t.cid === cid)
  return found ? found.name : '#' + cid
}

function draftFrom(member) {
  const relics = {}
  for (const slot of slotList.value) {
    relics[slot] = null
  }
  const next = { cid: member.cid, level: member.level, weapon: null, relics }
  if (member.weaponId !== null && member.weaponId !== undefined) {
    next.weapon = {
      id: member.weaponId,
      level: member.weaponLevel,
      promoted: Boolean(member.weaponPromoted),
      rank: member.weaponRank
    }
  }
  for (const relic of member.relics || []) {
    relics[relic.slot] = {
      setId: relic.setId,
      star: relic.star,
      level: relic.level,
      main: relic.main,
      subs: (relic.subs || []).map((sub) => ({
        type: sub.type,
        promoteLevel: sub.promoteLevel,
        attributeLevel: sub.attributeLevel
      }))
    }
  }
  return next
}

async function openGear() {
  error.value = ''
  if (!catalog.value) {
    try {
      catalog.value = await api.equipment()
    } catch (failed) {
      error.value = failed.message
      return
    }
  }
  const next = {}
  for (const member of snap.value.loadouts || []) {
    next[member.cid] = draftFrom(member)
  }
  drafts.value = next
  gearCid.value = snap.value.partyIds.length ? snap.value.partyIds[0] : 0
  preview.value = null
  previewError.value = ''
  view.value = 'gear'
  requestPreview()
}

function toRequest(one) {
  const relics = []
  for (const slot of slotList.value) {
    const relic = one.relics[slot]
    if (!relic) continue
    relics.push({
      setId: relic.setId,
      slot,
      star: relic.star,
      level: relic.level,
      main: relic.main,
      subs: relic.subs.map((sub) => ({
        type: sub.type,
        promoteLevel: sub.promoteLevel,
        attributeLevel: sub.attributeLevel
      }))
    })
  }
  return {
    cid: one.cid,
    level: one.level,
    weapon: one.weapon
      ? {
          id: one.weapon.id,
          level: one.weapon.level,
          promoted: one.weapon.promoted,
          rank: one.weapon.rank
        }
      : null,
    relics
  }
}

function requestPreview() {
  clearTimeout(previewTimer)
  previewTimer = setTimeout(runPreview, 250)
}

async function runPreview() {
  const one = drafts.value[gearCid.value]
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

function pickMember(cid) {
  gearCid.value = cid
  preview.value = null
  previewError.value = ''
  requestPreview()
}

// The equipment is applied when a battle is BUILT, so applying it starts a new fight with the same party.
async function applyGear() {
  const loadouts = snap.value.partyIds.map((cid) => drafts.value[cid]).filter(Boolean).map(toRequest)
  busy.value = true
  error.value = ''
  try {
    snap.value = await api.reset(
      null,
      techniques.value.filter((t) => t.on).map((t) => t.cid),
      loadouts
    )
    epoch.value += 1
    settingsDirty.value = false
    view.value = 'battle'
  } catch (refused) {
    error.value = refused.message
  } finally {
    busy.value = false
  }
}

// ---------------------------------------------------------------- light cone

const weaponOptions = computed(() => {
  if (!catalog.value) return []
  const query = weaponQuery.value.trim().toLowerCase()
  if (!query) return catalog.value.weapons
  return catalog.value.weapons.filter(
    (w) =>
      w.name.toLowerCase().includes(query) ||
      w.nameCn.includes(query) ||
      String(w.type).toLowerCase().includes(query)
  )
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
  const one = drafts.value[gearCid.value]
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
  const one = drafts.value[gearCid.value]
  one.weapon.level = clampInt(value, 1, 80)
  requestPreview()
}

function setWeaponPromoted(value) {
  const one = drafts.value[gearCid.value]
  one.weapon.promoted = Boolean(value)
  requestPreview()
}

function setWeaponRank(value) {
  const one = drafts.value[gearCid.value]
  one.weapon.rank = clampInt(value, 1, 5)
  requestPreview()
}

// -------------------------------------------------------------------- relics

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

const relicOf = (slot) => (draft.value ? draft.value.relics[slot] : null)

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
  for (const sub of relic.subs) {
    sub.promoteLevel = clampInt(sub.promoteLevel, 0, 99)
    sub.attributeLevel = clampInt(sub.attributeLevel, 0, (sub.promoteLevel + 1) * 2)
  }
}

function toggleRelic(slot) {
  const one = drafts.value[gearCid.value]
  if (one.relics[slot]) {
    one.relics[slot] = null
    requestPreview()
    return
  }
  const sets = setOptionsFor(slot)
  const set = sets.length ? sets[0] : null
  const part = set ? set.parts.find((candidate) => candidate.slot === slot) : null
  const star = part && part.rarity ? Math.min(5, part.rarity) : 5
  const mains = catalog.value.mainAttributes[star][slot] || []
  one.relics[slot] = {
    setId: set ? set.id : 0,
    star,
    level: part && part.maxLevel !== null && part.maxLevel !== undefined ? part.maxLevel : 15,
    main: mains[0] || '',
    subs: []
  }
  requestPreview()
}

function changeSet(slot, setId) {
  const relic = relicOf(slot)
  relic.setId = Number(setId)
  clampRelic(relic)
  requestPreview()
}

function changeStar(slot, star) {
  const relic = relicOf(slot)
  relic.star = Number(star)
  clampRelic(relic)
  requestPreview()
}

function changeRelicLevel(slot, level) {
  const relic = relicOf(slot)
  relic.level = clampInt(level, 0, levelMax(relic))
  requestPreview()
}

function changeMain(slot, main) {
  const relic = relicOf(slot)
  relic.main = main
  clampRelic(relic)
  requestPreview()
}

function addSub(slot) {
  const relic = relicOf(slot)
  if (relic.subs.length >= 4) return
  const options = subOptions(relic, -1)
  if (!options.length) return
  relic.subs.push({ type: options[0], promoteLevel: 0, attributeLevel: 0 })
  requestPreview()
}

function removeSub(slot, index) {
  const relic = relicOf(slot)
  relic.subs.splice(index, 1)
  requestPreview()
}

function changeSubType(slot, index, type) {
  relicOf(slot).subs[index].type = type
  requestPreview()
}

function changeSubPromote(slot, index, value) {
  const sub = relicOf(slot).subs[index]
  sub.promoteLevel = clampInt(value, 0, 99)
  sub.attributeLevel = clampInt(sub.attributeLevel, 0, (sub.promoteLevel + 1) * 2)
  requestPreview()
}

function changeSubLevel(slot, index, value) {
  const sub = relicOf(slot).subs[index]
  sub.attributeLevel = clampInt(value, 0, (sub.promoteLevel + 1) * 2)
  requestPreview()
}

// ------------------------------------------------------------------ preview

const previewRelic = (slot) =>
  preview.value ? preview.value.relics.find((relic) => relic.slot === slot) || null : null

const affixText = (affix) =>
  affix.percent ? (affix.value * 100).toFixed(1).replace(/\.0$/, '') + '%' : whole(affix.value)

const grantText = (grant) =>
  grant.percent ? (grant.value * 100).toFixed(1).replace(/\.0$/, '') + '%' : whole(grant.value)

// ------------------------------------------------------------------- skills

const skillBook = ref(null)
const skillCid = ref(0)
const skillError = ref('')
const skillBusy = ref(false)
const partyMembers = gearMembers
// What this screen is about to build each member at, by cid: the level per slot and how high that slot may go.
// It starts from what the fight on screen was built with, so opening the screen never silently changes a level.
const skillDrafts = ref({})
let skillSeq = 0

const draftLevels = (cid) => {
  const one = skillDrafts.value[cid]
  return one ? one.levels : {}
}

async function openSkills() {
  error.value = ''
  view.value = 'skills'
  skillBook.value = null
  skillError.value = ''
  skillBusy.value = true
  const members = snap.value.loadouts || []
  try {
    const books = await Promise.all(members.map((member) => api.skills(member.cid)))
    const next = {}
    members.forEach((member, at) => {
      const stated = member.skillLevels || {}
      const levels = {}
      const tops = {}
      for (const row of books[at].skills) {
        // A row no slot names, or one with no parameter rows at all, has no level to set.
        if (!row.slot || !row.maxLevel) continue
        tops[row.slot] = row.maxLevel
        const applied = stated[row.slot]
        levels[row.slot] = clampInt(applied === undefined ? row.level : applied, 1, row.maxLevel)
      }
      next[member.cid] = { levels, tops }
    })
    skillDrafts.value = next
  } catch (refused) {
    skillError.value = refused.message
    skillBusy.value = false
    return
  }
  skillBusy.value = false
  skillCid.value = snap.value.partyIds.length ? snap.value.partyIds[0] : 0
  await loadSkills()
}

// The book is always read at the DRAFT levels, so what the cards show is what applying them would build.
async function loadSkills() {
  if (!skillCid.value) {
    skillBook.value = null
    return
  }
  const seq = ++skillSeq
  skillBusy.value = true
  skillError.value = ''
  try {
    const answer = await api.skillsPreview(skillCid.value, draftLevels(skillCid.value))
    if (seq === skillSeq) {
      skillBook.value = answer
    }
  } catch (refused) {
    if (seq === skillSeq) {
      skillBook.value = null
      skillError.value = refused.message
    }
  } finally {
    if (seq === skillSeq) {
      skillBusy.value = false
    }
  }
}

function pickSkillMember(cid) {
  skillCid.value = cid
  loadSkills()
}

function setSkillLevel(slot, value) {
  const one = skillDrafts.value[skillCid.value]
  if (!one || !(slot in one.levels)) return
  one.levels[slot] = clampInt(value, 1, one.tops[slot])
  loadSkills()
}

// A skill's level is fixed when a battle is BUILT, so applying one starts a new fight with the same party and
// the equipment the fight on screen already wears.
async function applySkills() {
  const loadouts = (snap.value.loadouts || []).map((member) => ({
    cid: member.cid,
    level: member.level,
    weapon:
      member.weaponId === null || member.weaponId === undefined
        ? null
        : {
            id: member.weaponId,
            level: member.weaponLevel,
            promoted: Boolean(member.weaponPromoted),
            rank: member.weaponRank
          },
    relics: (member.relics || []).map((relic) => ({
      setId: relic.setId,
      slot: relic.slot,
      star: relic.star,
      level: relic.level,
      main: relic.main,
      subs: (relic.subs || []).map((sub) => ({
        type: sub.type,
        promoteLevel: sub.promoteLevel,
        attributeLevel: sub.attributeLevel
      }))
    })),
    skillLevels: { ...draftLevels(member.cid) }
  }))
  busy.value = true
  error.value = ''
  try {
    snap.value = await api.reset(
      null,
      techniques.value.filter((t) => t.on).map((t) => t.cid),
      loadouts
    )
    epoch.value += 1
    settingsDirty.value = false
    view.value = 'battle'
  } catch (refused) {
    error.value = refused.message
  } finally {
    busy.value = false
  }
}

const setName = (setId) => {
  if (!catalog.value) return String(setId)
  const set = catalog.value.sets.find((candidate) => candidate.id === setId)
  return set ? set.nameCn || set.name : '无套装'
}

onMounted(async () => {
  try {
    roster.value = await api.roster()
    snap.value = await api.state()
    if (snap.value) {
      seenLog = snap.value.log.length
    }
  } catch (failed) {
    error.value = failed.message
  }
  source = new EventSource('/api/events')
  source.addEventListener('state', (event) => {
    snap.value = JSON.parse(event.data)
  })
})

onUnmounted(() => {
  clearTimeout(timer)
  for (const frame of avFrames.values()) {
    cancelAnimationFrame(frame)
  }
  if (source) source.close()
})
</script>

<template>
  <main v-if="snap">
    <section v-if="view === 'menu'" class="menu">
      <h1>aluminium</h1>
      <p class="hint">本地战斗模拟：打一局，也看一局。</p>
      <div class="menu-party">
        <span class="hint">当前队伍</span>
        <span v-for="t in techniques" :key="t.cid" class="pill">{{ t.name }}</span>
        <span class="pill">敌人等级 {{ snap.enemyLevel }}</span>
        <span class="pill">最多 {{ maxMembers }} 人</span>
      </div>
      <div class="menu-actions">
        <button class="primary" :disabled="busy" @click="enterBattle">开始战斗</button>
        <button @click="openPicker">编队</button>
        <button @click="view = 'settings'">设定</button>
        <button @click="openGear">装备</button>
        <button @click="openSkills">技能</button>
      </div>
      <p v-if="error" class="error">{{ error }}</p>
    </section>

    <section v-else-if="view === 'settings'" class="settings">
      <h1>设定</h1>
      <div class="setting">
        <label for="enemy-level">敌人等级</label>
        <select
          id="enemy-level"
          :value="snap.enemyLevel"
          :disabled="busy"
          @change="applyEnemyLevel($event.target.value)"
        >
          <option v-for="lv in enemyLevels" :key="lv" :value="lv">{{ lv }}</option>
        </select>
        <small class="hint">下一局生效。</small>
      </div>
      <div class="setting">
        <span>秘技开关</span>
        <ul class="switches">
          <li v-for="t in techniques" :key="t.cid">
            <label>
              <input
                type="checkbox"
                :checked="t.on"
                :disabled="busy"
                @change="toggleTechnique(t.cid)"
              />
              {{ t.name }}
            </label>
          </li>
        </ul>
        <small class="hint">下一局生效。</small>
      </div>
      <div class="menu-actions">
        <button @click="view = 'menu'">返回主界面</button>
      </div>
      <p v-if="error" class="error">{{ error }}</p>
    </section>

    <section v-else-if="view === 'skills'" class="skills-screen">
      <h1>技能</h1>
      <div class="gear-members">
        <button
          v-for="m in partyMembers"
          :key="m.cid"
          :class="{ chosen: m.cid === skillCid }"
          @click="pickSkillMember(m.cid)"
        >
          {{ m.name }}
        </button>
        <span class="hint">技能等级在重开一局时生效。</span>
      </div>

      <p v-if="skillBusy" class="hint">读取中…</p>
      <p v-if="skillError" class="error">{{ skillError }}</p>

      <template v-if="skillBook">
        <p class="hint">
          {{ skillBook.name }} · 等级 {{ skillBook.level }} · 共 {{ skillBook.skills.length }} 条技能数据
        </p>
        <div class="skill-cards">
          <article v-for="s in skillBook.skills" :key="s.dataSlot" class="skill-card">
            <div class="skill-head">
              <span class="tag">{{ s.slotLabel || '数据槽 ' + s.dataSlot }}</span>
              <b>{{ s.nameCn || s.name }}</b>
              <small v-if="s.name && s.name !== s.nameCn">{{ s.name }}</small>
              <span v-if="s.element" class="el" :style="elStyle(s.element)">{{ elLabel(s.element) }}</span>
              <label v-if="s.slot && s.maxLevel" class="level">
                等级
                <input
                  type="number"
                  min="1"
                  :max="s.maxLevel"
                  :value="s.level"
                  @change="setSkillLevel(s.slot, $event.target.value)"
                />
                <small>/ {{ s.maxLevel }}</small>
              </label>
              <span v-else class="tag">等级 {{ s.level }}/{{ s.maxLevel }}</span>
              <span v-if="!s.equipped && s.slot" class="tag">战斗开始时附加</span>
              <span v-if="!s.slot" class="tag">无对应槽位的数据行</span>
            </div>
            <p>{{ s.description }}</p>
            <p class="hint">类型 {{ s.attackType }} · 效果 {{ s.effect }}</p>
            <p v-if="s.params.length" class="hint">参数行 {{ s.params.join(' / ') }}</p>
            <p
              v-if="s.stanceSingle || s.stanceAll || s.stanceSpread || s.spNeed !== null || s.spBase !== null || s.bpAdd !== null"
              class="hint"
            >
              <template v-if="s.stanceSingle">单体削韧 {{ s.stanceSingle }} · </template>
              <template v-if="s.stanceAll">全体削韧 {{ s.stanceAll }} · </template>
              <template v-if="s.stanceSpread">相邻削韧 {{ s.stanceSpread }} · </template>
              <template v-if="s.spNeed !== null">需要能量 {{ s.spNeed }} · </template>
              <template v-if="s.spBase !== null">回复能量 {{ s.spBase }} · </template>
              <template v-if="s.bpAdd !== null">回复战技点 {{ s.bpAdd }}</template>
            </p>
          </article>
        </div>
      </template>

      <p v-if="error" class="error">{{ error }}</p>

      <div class="menu-actions">
        <button class="primary" :disabled="busy || !skillBook" @click="applySkills">
          应用并重开一局
        </button>
        <button @click="view = 'menu'">返回主界面</button>
      </div>
    </section>

    <section v-else-if="view === 'gear'" class="gear">
      <h1>装备</h1>
      <div class="gear-members">
        <button
          v-for="m in gearMembers"
          :key="m.cid"
          :class="{ chosen: m.cid === gearCid }"
          @click="pickMember(m.cid)"
        >
          {{ m.name }}
        </button>
        <span class="hint">装备在重开一局时生效。</span>
      </div>

      <p v-if="error" class="error">{{ error }}</p>

      <div v-if="draft" class="gear-grid">
        <div class="gear-col">
          <h2>光锥</h2>
          <div class="field">
            <label for="weapon-filter">搜索</label>
            <input id="weapon-filter" v-model="weaponQuery" placeholder="名字或命途" />
          </div>
          <div class="field">
            <label for="weapon-id">选择</label>
            <select
              id="weapon-id"
              :value="draft.weapon ? draft.weapon.id : ''"
              @change="pickWeapon($event.target.value)"
            >
              <option value="">不装备光锥</option>
              <option v-for="w in weaponOptions" :key="w.id" :value="w.id">
                {{ w.nameCn }} · {{ w.name }} · {{ w.type }} · {{ w.rarity }}星
              </option>
            </select>
          </div>
          <template v-if="draft.weapon">
            <div class="field">
              <label for="weapon-level">等级</label>
              <input
                id="weapon-level"
                type="number"
                min="1"
                max="80"
                :value="draft.weapon.level"
                @change="setWeaponLevel($event.target.value)"
              />
              <label class="inline">
                <input
                  type="checkbox"
                  :checked="draft.weapon.promoted"
                  @change="setWeaponPromoted($event.target.checked)"
                />
                已突破
              </label>
            </div>
            <div class="field">
              <label for="weapon-rank">叠影</label>
              <select
                id="weapon-rank"
                :value="draft.weapon.rank"
                @change="setWeaponRank($event.target.value)"
              >
                <option v-for="r in [1, 2, 3, 4, 5]" :key="r" :value="r">{{ r }} 叠</option>
              </select>
            </div>
            <div v-if="weaponRankInfo" class="card">
              <p class="gear-title">
                {{ weaponInfo.nameCn || weaponInfo.name }}
                <small>{{ weaponInfo.name }} · {{ weaponInfo.type }} · {{ weaponInfo.rarity }}星</small>
              </p>
              <p>{{ weaponRankInfo.description }}</p>
              <ul v-if="weaponRankInfo.grants.length" class="grants">
                <li v-for="g in weaponRankInfo.grants" :key="g.attribute">
                  {{ g.label }} {{ grantText(g) }}
                </li>
              </ul>
              <p v-if="preview && preview.weapon" class="hint">
                装备后：生命 {{ whole(preview.weapon.health) }} · 攻击
                {{ whole(preview.weapon.attack) }} · 防御 {{ whole(preview.weapon.defence) }}
              </p>
            </div>
          </template>

          <h2>角色属性（装备后）</h2>
          <p v-if="previewBusy" class="hint">计算中…</p>
          <p v-if="previewError" class="error">{{ previewError }}</p>
          <dl v-if="preview" class="stats-grid">
            <div v-for="row in preview.stats" :key="row.key">
              <dt>{{ row.label }}</dt>
              <dd>{{ statText(row) }}</dd>
            </div>
          </dl>
        </div>

        <div class="gear-col wide">
          <h2>遗器</h2>
          <div v-for="slot in slotList" :key="slot" class="relic">
            <div class="relic-head">
              <label class="inline">
                <input
                  type="checkbox"
                  :checked="Boolean(relicOf(slot))"
                  @change="toggleRelic(slot)"
                />
                {{ slotName(slot) }}
              </label>
              <span v-if="relicOf(slot)" class="hint">{{ setName(relicOf(slot).setId) }}</span>
            </div>
            <div v-if="relicOf(slot)" class="relic-body">
              <div class="field">
                <label>套装</label>
                <select
                  :value="relicOf(slot).setId"
                  @change="changeSet(slot, $event.target.value)"
                >
                  <option :value="0">无套装</option>
                  <option v-for="s in setOptionsFor(slot)" :key="s.id" :value="s.id">
                    {{ s.nameCn || s.name }} · {{ s.name }}
                  </option>
                </select>
              </div>
              <div class="field">
                <label>星级</label>
                <select
                  :value="relicOf(slot).star"
                  @change="changeStar(slot, $event.target.value)"
                >
                  <option v-for="star in starOptions(relicOf(slot))" :key="star" :value="star">
                    {{ star }} 星
                  </option>
                </select>
                <label>等级</label>
                <input
                  type="number"
                  min="0"
                  :max="levelMax(relicOf(slot))"
                  :value="relicOf(slot).level"
                  @change="changeRelicLevel(slot, $event.target.value)"
                />
              </div>
              <div class="field">
                <label>主词条</label>
                <select
                  :value="relicOf(slot).main"
                  @change="changeMain(slot, $event.target.value)"
                >
                  <option v-for="t in mainOptions(relicOf(slot))" :key="t" :value="t">
                    {{ attrName(t) }}
                  </option>
                </select>
                <span v-if="previewRelic(slot)" class="value">
                  {{ previewRelic(slot).main.label }} {{ affixText(previewRelic(slot).main) }}
                </span>
              </div>
              <div class="subs">
                <div v-for="(sub, i) in relicOf(slot).subs" :key="i" class="sub">
                  <select
                    :value="sub.type"
                    @change="changeSubType(slot, i, $event.target.value)"
                  >
                    <option v-for="t in subOptions(relicOf(slot), i)" :key="t" :value="t">
                      {{ attrName(t) }}
                    </option>
                  </select>
                  <label>
                    强化
                    <input
                      type="number"
                      min="0"
                      :value="sub.promoteLevel"
                      @change="changeSubPromote(slot, i, $event.target.value)"
                    />
                  </label>
                  <label>
                    词条等级
                    <input
                      type="number"
                      min="0"
                      :max="(sub.promoteLevel + 1) * 2"
                      :value="sub.attributeLevel"
                      @change="changeSubLevel(slot, i, $event.target.value)"
                    />
                  </label>
                  <span v-if="previewRelic(slot) && previewRelic(slot).subs[i]" class="value">
                    {{ affixText(previewRelic(slot).subs[i]) }}
                  </span>
                  <button @click="removeSub(slot, i)">删除</button>
                </div>
                <button
                  :disabled="
                    relicOf(slot).subs.length >= 4 || !subOptions(relicOf(slot), -1).length
                  "
                  @click="addSub(slot)"
                >
                  加一条副词条
                </button>
              </div>
            </div>
          </div>

          <h2>已生效的套装效果</h2>
          <p v-if="preview && !preview.effects.length" class="hint">当前没有满足件数的套装效果。</p>
          <ul v-if="preview" class="effects">
            <li v-for="(e, i) in preview.effects" :key="i">
              <b>{{ e.setNameCn || e.setName }} · {{ e.require }} 件</b>
              <p>{{ e.desc }}</p>
              <ul v-if="e.grants.length" class="grants">
                <li v-for="g in e.grants" :key="g.attribute">{{ g.label }} {{ grantText(g) }}</li>
              </ul>
              <p v-if="e.unmodelled" class="notice">引擎未实现这条效果：{{ e.unmodelled }}</p>
            </li>
          </ul>
        </div>
      </div>

      <div class="menu-actions">
        <button class="primary" :disabled="busy" @click="applyGear">应用并重开一局</button>
        <button @click="view = 'menu'">返回主界面</button>
      </div>
    </section>

    <template v-else>
    <header>
      <h1>aluminium</h1>
      <div class="stats">
        <span class="pill">第 {{ snap.round }} 轮</span>
        <span class="pill">已行动 {{ snap.turnsTaken }}</span>
        <span class="pill">战技点 {{ snap.skillPoints }}/{{ snap.maxSkillPoints }}</span>
        <span v-if="nextActor" class="pill next">下一位 {{ nextActor }}</span>
      </div>
      <div class="actions">
        <button :disabled="busy || snap.over || needsOrder" @click="advance()">推进一回合</button>
        <button :disabled="snap.over" @click="auto = !auto">{{ auto ? '停止自动' : '自动打完' }}</button>
        <button :disabled="busy" @click="restart">重开</button>
        <button @click="openPicker">编队</button>
        <button @click="toMenu">主界面</button>
      </div>
    </header>

    <div class="notes">
      <p v-if="error" class="error">{{ error }}</p>
      <p v-if="snap.notice" class="notice">{{ snap.notice }}</p>
      <p v-if="verdict" class="verdict">{{ verdict }}</p>
    </div>

    <section class="axis">
        <h2>
          行动轴
          <small>行动值倒计时</small>
        </h2>
        <TransitionGroup name="axis" tag="div" class="chips">
          <div
            v-for="a in axisRows"
            :key="a.name"
            class="chip"
            :class="{ ours: a.ours, now: a.name === nextActor }"
          >
            <span class="badge">{{ a.name.slice(0, 1) }}</span>
            <span class="who">{{ a.name }}</span>
            <span class="av">{{ a.shown.toFixed(1) }}</span>
            <i class="gauge"><b :style="{ width: a.gauge * 100 + '%' }"></b></i>
          </div>
        </TransitionGroup>
      </section>


    <section class="stage" :key="'stage' + epoch">
      <TransitionGroup name="enter" tag="div" class="foes">
        <article
          v-for="(u, i) in snap.enemies"
          :key="keyOf(u)"
          class="unit foe"
          :class="{
            dead: u.dead,
            now: u.name === nextActor,
            shaking: shaking[keyOf(u)],
            targetable: isTargetable(u),
            dimmed: chosenSkill && !isTargetable(u)
          }"
          :style="{ '--i': i }"
          @click="pickUnit(u)"
        >
          <div class="unit-head">
            <span class="name">{{ u.name }}</span>
            <span v-if="u.toughnessElement" class="el" :style="elStyle(u.toughnessElement)">{{ elLabel(u.toughnessElement) }}</span>
            <span v-if="u.dead" class="tag down">倒下</span>
            <span v-if="u.brokenTurns" class="tag broken">破韧 {{ u.brokenTurns }}</span>
            <span v-if="u.toughnessBars > 1" class="tag">韧性 ×{{ u.toughnessBars }}</span>
            <span v-if="weakHit(u)" class="tag weak-hit">克制</span>
            <button class="more" @click.stop="openPanel(u)">属性</button>
          </div>
          <div v-if="u.weaknesses.length" class="weak">
            <span class="weak-label">弱点</span>
            <span
              v-for="w in u.weaknesses"
              :key="w"
              class="el weak-el"
              :class="{ hit: chosenSkill && chosenSkill.element === w }"
              :style="elStyle(w)"
              >{{ elLabel(w) }}</span
            >
          </div>
          <div
            v-if="u.maxToughness > 0"
            class="bar tough"
            :class="{ losing: losingT[keyOf(u)], broken: u.broken }"
          >
            <i class="ghost" :style="{ width: ratio(u.toughness, u.maxToughness) * 100 + '%' }"></i>
            <i class="fill" :style="{ width: ratio(u.toughness, u.maxToughness) * 100 + '%' }"></i>
            <span>韧性 {{ whole(u.toughness) }} / {{ whole(u.maxToughness) }}</span>
          </div>
          <div class="bar hp" :class="{ losing: losing[keyOf(u)] }">
            <i class="ghost" :style="{ width: ratio(u.hp, u.maxHp) * 100 + '%' }"></i>
            <i class="fill" :style="{ width: ratio(u.hp, u.maxHp) * 100 + '%' }"></i>
            <span>{{ whole(u.hp) }} / {{ whole(u.maxHp) }}</span>
          </div>
          <p class="meta">护盾 {{ whole(u.shield) }} · 速度 {{ whole(u.speed) }} · 攻击 {{ whole(u.attack) }}</p>
          <ul v-if="u.states.length" class="states">
            <li v-for="s in u.states" :key="s.text" :class="{ bad: s.debuff }">
              {{ s.text }}<b v-if="s.count > 1"> ×{{ s.count }}</b>
              <small class="why">{{ s.effect }} · {{ s.from }}</small>
            </li>
          </ul>
          <div class="floats">
            <span
              v-for="f in floatsFor(u)"
              :key="f.id"
              class="float"
              :class="f.kind"
              :style="{ left: 'calc(50% + ' + f.offset + 'px)' }"
              >{{ f.text }}</span
            >
          </div>
        </article>
      </TransitionGroup>
    </section>

    <section class="party" :key="'party' + epoch">
      <TransitionGroup name="enter" tag="div" class="allies">
        <article
          v-for="(u, i) in snap.party"
          :key="keyOf(u)"
          class="unit ally"
          :class="{
            dead: u.dead,
            now: u.name === nextActor,
            shaking: shaking[keyOf(u)],
            targetable: isTargetable(u),
            dimmed: chosenSkill && !isTargetable(u)
          }"
          :style="{ '--i': i }"
          @click="pickUnit(u)"
        >
          <div class="unit-head">
            <span class="name">{{ u.name }}</span>
            <span v-if="u.element" class="el" :style="elStyle(u.element)">{{ elLabel(u.element) }}</span>
            <span v-if="u.dead" class="tag down">倒下</span>
            <span v-if="u.ultReady" class="tag ult">终结技就绪</span>
            <button class="more" @click.stop="openPanel(u)">属性</button>
          </div>
          <div class="bar hp" :class="{ losing: losing[keyOf(u)] }">
            <i class="ghost" :style="{ width: ratio(u.hp, u.maxHp) * 100 + '%' }"></i>
            <i class="fill" :style="{ width: ratio(u.hp, u.maxHp) * 100 + '%' }"></i>
            <span>{{ whole(u.hp) }} / {{ whole(u.maxHp) }}</span>
          </div>
          <div class="bar energy">
            <i class="fill" :style="{ width: ratio(u.energy, u.maxEnergy) * 100 + '%' }"></i>
            <span>{{ whole(u.energy) }} / {{ whole(u.maxEnergy) }}</span>
          </div>
          <p class="meta">护盾 {{ whole(u.shield) }} · 速度 {{ whole(u.speed) }} · 攻击 {{ whole(u.attack) }}</p>
          <ul v-if="u.states.length" class="states">
            <li v-for="s in u.states" :key="s.text" :class="{ bad: s.debuff }">
              {{ s.text }}<b v-if="s.count > 1"> ×{{ s.count }}</b>
              <small class="why">{{ s.effect }} · {{ s.from }}</small>
            </li>
          </ul>
          <button :disabled="!u.ultReady || busy" @click.stop="ultra(u.index)">插入终结技</button>
          <div class="floats">
            <span
              v-for="f in floatsFor(u)"
              :key="f.id"
              class="float"
              :class="f.kind"
              :style="{ left: 'calc(50% + ' + f.offset + 'px)' }"
              >{{ f.text }}</span
            >
          </div>
        </article>
      </TransitionGroup>
    </section>

    <section class="command">
      <h2>指令</h2>
      <p v-if="!snap.awaitingOrders" class="hint">现在不是我方回合。</p>
      <template v-else>
        <div class="skills">
          <button
            v-for="s in skills"
            :key="s.slot"
            :disabled="!s.usable || busy"
            :class="{ chosen: s.slot === chosenSlot }"
            @click="toggleSkill(s.slot)"
          >
            {{ s.slot }}
            <span v-if="s.element" class="el" :style="elStyle(s.element)">{{ elLabel(s.element) }}</span>
            <small v-if="!s.usable">{{ s.why }}</small>
          </button>
        </div>
        <p v-if="chosenSkill" class="hint pick">
          点场上高亮的单位卡片作为目标。<template v-if="chosenSkill.element">带金圈的弱点就是这一击能削韧的属性。</template>
        </p>
        <p v-if="needsOrder" class="hint">先选技能，再点高亮的单位，然后才能推进。</p>
        <p v-else-if="snap.hasOrders" class="hint">
          已下达指令。
          <button :disabled="busy" @click="forget">撤销</button>
        </p>
      </template>
    </section>

    <section class="log">
      <h2>
        战报
        <button @click="filter">筛选 {{ snap.filter }}</button>
      </h2>
      <p v-if="snap.trimmed" class="hint">中间省略了 {{ snap.trimmed }} 条。</p>
      <div v-if="snap.opening.length" class="opening">
        <p class="hint">开场：战斗开始时已经生效的效果，推进第一回合后并入战报。</p>
        <ol>
          <li v-for="(l, i) in snap.opening" :key="i">
            <span class="turn">#{{ l.turn }}</span>
            <span class="actor">{{ l.actor }}</span>
            <span class="what">{{ l.action }}</span>
          </li>
        </ol>
      </div>
      <ol>
        <li v-for="(l, i) in snap.log" :key="i">
          <span class="turn">#{{ l.turn }}</span>
          <span class="actor">{{ l.actor }}</span>
          <span class="what">{{ l.action }}</span>
        </li>
      </ol>
    </section>

    <div v-if="roundBanner" class="round-banner">第 {{ roundBanner }} 轮</div>

    </template>

    <div v-if="panel" class="modal" @click.self="panelKey = ''">
      <div class="sheet panel">
        <h2>
          {{ panel.name }}
          <span v-if="panel.element" class="el" :style="elStyle(panel.element)">{{ elLabel(panel.element) }}</span>
          <span v-if="panel.toughnessElement" class="el" :style="elStyle(panel.toughnessElement)">{{ elLabel(panel.toughnessElement) }}</span>
          <small class="side">{{ panel.camp === 'party' ? '我方' : '敌方' }}</small>
        </h2>
        <p class="hint">生命 {{ whole(panel.hp) }} / {{ whole(panel.maxHp) }} · 护盾 {{ whole(panel.shield) }}</p>
        <dl class="stats-grid">
          <div v-for="row in panel.stats" :key="row.key">
            <dt>{{ row.label }}</dt>
            <dd>{{ statText(row) }}</dd>
          </div>
        </dl>
        <h3>当前状态</h3>
        <ul v-if="panel.states.length" class="states">
          <li v-for="s in panel.states" :key="s.text" :class="{ bad: s.debuff }">
            {{ s.text }}<b v-if="s.count > 1"> ×{{ s.count }}</b>
            <small class="why">{{ s.effect }} · {{ s.from }}</small>
            <ul v-if="s.quotes.length" class="quotes">
              <li v-for="q in s.quotes" :key="q">{{ q }}</li>
            </ul>
          </li>
        </ul>
        <p v-else class="hint">身上没有任何状态。</p>
        <div class="modal-actions">
          <button @click="panelKey = ''">关闭</button>
        </div>
      </div>
    </div>

    <div v-if="showPicker" class="modal" @click.self="showPicker = false">
      <div class="sheet">
        <h2>编队，最多 {{ maxMembers }} 人</h2>
        <ul class="roster">
          <li v-for="c in roster" :key="c.id" :class="{ on: picked.includes(c.id) }" @click="togglePick(c.id)">
            {{ c.name }}
            <small>
              <span class="el" :style="elStyle(c.element)">{{ elLabel(c.element) }}</span>
              {{ c.rarity }} 星
            </small>
          </li>
        </ul>
        <div v-if="picked.length" class="pick-tech">
          <span class="hint">秘技</span>
          <label v-for="c in roster.filter((r) => picked.includes(r.id))" :key="c.id">
            <input
              type="checkbox"
              :checked="pickedTech.includes(c.id)"
              @change="togglePickedTech(c.id)"
            />
            {{ c.name }}
          </label>
        </div>
        <p v-if="error" class="error">{{ error }}</p>
        <div class="modal-actions">
          <button :disabled="picked.length === 0" @click="startPicked">开战，已选 {{ picked.length }} 人</button>
          <button @click="showPicker = false">取消</button>
        </div>
      </div>
    </div>
  </main>
  <p v-else class="loading">读取中…</p>
</template>

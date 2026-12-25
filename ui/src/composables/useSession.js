import { computed, ref, watch } from 'vue'
import { api } from '../api'
import { useNav } from './useNav'

// The server owns the battle, so the screen is a follower: one snapshot, pushed over SSE and
// replaced by whatever an action answers with.
const snap = ref(null)
const roster = ref([])
const endgame = ref(null)
const error = ref('')
const busy = ref(false)
const auto = ref(false)
const booted = ref(false)

let source = null
let timer = null

// Where the fight stands, as the server tells it: IDLE (nothing open), ARMED (open, nothing built yet),
// RUNNING, or OVER (finished, about to be destroyed).
const phase = computed(() => (snap.value ? snap.value.phase : 'IDLE'))
const locked = computed(() => Boolean(snap.value && snap.value.locked))

async function run(action) {
  busy.value = true
  error.value = ''
  try {
    snap.value = await action()
    return true
  } catch (refused) {
    error.value = refused.message
    return false
  } finally {
    busy.value = false
  }
}

// ------------------------------------------------------------------ party

const techniques = computed(() => (snap.value ? snap.value.techniques : []))
const maxMembers = computed(() => (snap.value ? snap.value.maxMembers : 3))

// A party member's name, as the camps draw it; the id is all we have for one that is not in the party.
function memberName(cid) {
  const found = techniques.value.find((t) => t.cid === cid)
  return found ? found.nameCn || found.name : '#' + cid
}

const partyMembers = computed(() =>
  (snap.value ? snap.value.loadouts || [] : []).map((member) => ({
    cid: member.cid,
    name: memberName(member.cid)
  }))
)

// ----------------------------------------------------------------- actions

const advance = (letAi = false) => run(() => api.advance(letAi))
const forget = () => run(() => api.forget())
const filter = () => run(() => api.filter())
const ultra = (member) => run(() => api.ultra(member))
const toggleAuto = () => {
  auto.value = !auto.value
}
const order = (slot, target) => run(() => api.order(slot, target))

// Opening a battle builds nothing: the screen shows the party and the settings it would start with.
async function openBattle() {
  const ok = await run(() => api.open())
  if (ok) useNav().go('battle')
}

// Starting it is where the engine builds the fight.
const startBattle = () => run(() => api.start())

// Closing it destroys it. The party, the equipment, the levels and the settings stay for the next one.
const closeBattle = () => run(() => api.close())

// The picker names the party the NEXT battle is built with; it never starts a fight.
const applyParty = (ids, techs) => run(() => api.party([...ids], [...techs]))

const applyEnemyLevel = (level) => run(() => api.settings({ enemyLevel: Number(level) }))
const setUnboundedRelics = (value) => run(() => api.settings({ unboundedRelics: Boolean(value) }))

const toggleTechnique = (cid) => run(() => api.technique(cid))
const toggleExRank = (cid, on) => run(() => api.exRank(cid, on))
const applyEidolon = (cid, rank) => run(() => api.eidolon(cid, Number(rank)))
const applyEntrant = (cid) => run(() => api.entrant(Number(cid), snap.value.entryMethod))
const applyEntryMethod = (method) => run(() => api.entrant(snap.value.entrant, method))
const applyStage = (stageId) => run(() => api.stage(stageId))
const applyLoadouts = (members) => run(() => api.loadouts(members))
const applyLevels = (levels) => run(() => api.levels(levels))

// --------------------------------------------------------------- auto play

function kick() {
  clearTimeout(timer)
  if (!auto.value || !snap.value || snap.value.over || phase.value !== 'RUNNING') return
  timer = setTimeout(() => advance(true), 350)
}

watch([snap, auto], () => {
  if (snap.value && snap.value.over) auto.value = false
  kick()
})

// -------------------------------------------------------------------- boot

async function boot() {
  if (booted.value) return
  booted.value = true
  try {
    roster.value = await api.roster()
    snap.value = await api.state()
    endgame.value = await api.endgame()
  } catch (failed) {
    error.value = failed.message
  }
  source = new EventSource('/api/events')
  source.addEventListener('state', (event) => {
    snap.value = JSON.parse(event.data)
  })
}

// A failed boot can be tried again: the guard is lifted and the stream is reopened.
async function reboot() {
  booted.value = false
  if (source) source.close()
  source = null
  error.value = ''
  await boot()
}

function shutdown() {
  clearTimeout(timer)
  if (source) source.close()
  source = null
}

// The pieces other modules read directly, without going through the composable.
export {
  snap,
  roster,
  boot,
  reboot,
  shutdown,
  endgame,
  error,
  busy,
  auto,
  phase,
  locked,
  techniques,
  maxMembers,
  partyMembers,
  memberName,
  run,
  advance,
  forget,
  filter,
  ultra,
  order,
  toggleAuto,
  openBattle,
  startBattle,
  closeBattle,
  applyParty,
  applyEnemyLevel,
  setUnboundedRelics,
  toggleTechnique,
  toggleExRank,
  applyEidolon,
  applyEntrant,
  applyEntryMethod,
  applyStage,
  applyLoadouts,
  applyLevels
}

export function useSession() {
  return {
    snap,
    roster,
    endgame,
    error,
    busy,
    auto,
    booted,
    phase,
    locked,
    techniques,
    maxMembers,
    partyMembers,
    memberName,
    run,
    boot,
    reboot,
    shutdown,
    advance,
    forget,
    filter,
    ultra,
    openBattle,
    startBattle,
    closeBattle,
    applyParty,
    applyEnemyLevel,
    setUnboundedRelics,
    toggleTechnique,
    toggleExRank,
    applyEidolon,
    applyEntrant,
    applyEntryMethod,
    applyStage,
    applyLoadouts,
    applyLevels
  }
}

import { computed, ref } from 'vue'
import { endgame, snap, applyStage } from './useSession'

// The stage picker: four modes, their seasons, the entries inside a season, and the nodes of an entry.
// Starward is offered only by the modes that have it, and only for the entries whose data carries a
// Starward variant. Both directions stay available at all times: no clear is required.
const picker = ref({ modeId: 'memory', seasonId: null, entryId: null, starward: false, nodeIndex: 0 })

const modes = computed(() => (endgame.value ? endgame.value.modes : []))
const pickedMode = computed(() => modes.value.find((m) => m.id === picker.value.modeId) || modes.value[0] || null)

const pickerSeasons = computed(() => {
  if (!pickedMode.value) return []
  const list = pickedMode.value.seasons
  return picker.value.starward ? list.filter((s) => s.entries.some((e) => e.starward)) : list
})

const pickedSeason = computed(() => {
  const list = pickerSeasons.value
  return list.find((s) => s.id === picker.value.seasonId) || list[list.length - 1] || null
})

const pickerEntries = computed(() => {
  if (!pickedSeason.value) return []
  return picker.value.starward
    ? pickedSeason.value.entries.filter((e) => e.starward)
    : pickedSeason.value.entries
})

const pickedEntry = computed(() => {
  const list = pickerEntries.value
  return list.find((e) => e.id === picker.value.entryId) || list[list.length - 1] || null
})

const pickerNodes = computed(() => {
  if (!pickedEntry.value) return []
  return picker.value.starward ? pickedEntry.value.starward.nodes : pickedEntry.value.nodes
})

const pickedRounds = computed(() => {
  const e = pickedEntry.value
  if (!e) return null
  return picker.value.starward ? e.starward.rounds : e.rounds
})

const pickedEffects = computed(() => {
  const e = pickedEntry.value
  if (!e) return []
  return (picker.value.starward ? e.starward.effects : e.effects) || []
})

function locateStage(stageId) {
  for (const m of modes.value) {
    for (const s of m.seasons) {
      for (const e of s.entries) {
        if (e.starward && e.starward.nodes && e.starward.nodes.includes(stageId)) {
          return {
            modeId: m.id,
            seasonId: s.id,
            entryId: e.id,
            starward: true,
            nodeIndex: e.starward.nodes.indexOf(stageId)
          }
        }
      }
    }
  }
  for (const m of modes.value) {
    for (const s of m.seasons) {
      for (const e of s.entries) {
        if (e.nodes && e.nodes.includes(stageId)) {
          return {
            modeId: m.id,
            seasonId: s.id,
            entryId: e.id,
            starward: false,
            nodeIndex: e.nodes.indexOf(stageId)
          }
        }
      }
    }
  }
  return null
}

function initPicker(stageId) {
  const found = stageId == null ? null : locateStage(stageId)
  if (found) {
    picker.value = found
    return
  }
  const m = modes.value[0]
  const s = m ? m.seasons[m.seasons.length - 1] : null
  const e = s ? s.entries[s.entries.length - 1] : null
  picker.value = {
    modeId: m ? m.id : 'memory',
    seasonId: s ? s.id : null,
    entryId: e ? e.id : null,
    starward: false,
    nodeIndex: 0
  }
}

// Keeps the three dropdowns coherent after a mode change: pick the last season / entry of whatever is now shown.
function normalizePicker() {
  if (!pickedMode.value) return
  if (picker.value.starward && !pickedMode.value.starward) {
    picker.value.starward = false
  }
  const seasons = pickerSeasons.value
  if (!seasons.some((s) => s.id === picker.value.seasonId)) {
    picker.value.seasonId = seasons.length ? seasons[seasons.length - 1].id : null
  }
  const entries = pickerEntries.value
  if (!entries.some((e) => e.id === picker.value.entryId)) {
    picker.value.entryId = entries.length ? entries[entries.length - 1].id : null
  }
  const nodes = pickerNodes.value
  if (picker.value.nodeIndex >= nodes.length) {
    picker.value.nodeIndex = 0
  }
}

async function commitStage() {
  const nodes = pickerNodes.value
  const id = nodes[picker.value.nodeIndex]
  if (id === undefined) return
  await applyStage(id)
}

async function chooseMode(id) {
  picker.value = { modeId: id, seasonId: null, entryId: null, starward: false, nodeIndex: 0 }
  normalizePicker()
  await commitStage()
}

async function chooseStarward(on) {
  if (on && !pickedMode.value?.starward) return
  picker.value.starward = Boolean(on)
  picker.value.nodeIndex = 0
  if (picker.value.starward) {
    picker.value.entryId = null
  }
  normalizePicker()
  await commitStage()
}

async function chooseSeason() {
  picker.value.entryId = null
  picker.value.nodeIndex = 0
  normalizePicker()
  await commitStage()
}

async function chooseEntry() {
  picker.value.nodeIndex = 0
  normalizePicker()
  await commitStage()
}

const useDemoStage = () => applyStage(null)

const currentStageLabel = computed(() => {
  if (!snap.value || snap.value.stageId == null) return '演示关卡'
  const found = locateStage(snap.value.stageId)
  if (!found) return '关卡 ' + snap.value.stageId
  const m = modes.value.find((x) => x.id === found.modeId)
  const s = m && m.seasons.find((x) => x.id === found.seasonId)
  const e = s && s.entries.find((x) => x.id === found.entryId)
  const parts = [m ? m.name : found.modeId, '第 ' + found.seasonId + ' 期']
  if (e) parts.push(e.name)
  if (found.starward) parts.push('星启模式')
  parts.push('节点 ' + (found.nodeIndex + 1))
  return parts.join(' · ')
})

export function useEndgame() {
  return {
    picker,
    modes,
    pickedMode,
    pickerSeasons,
    pickedSeason,
    pickerEntries,
    pickedEntry,
    pickerNodes,
    pickedRounds,
    pickedEffects,
    currentStageLabel,
    initPicker,
    chooseMode,
    chooseStarward,
    chooseSeason,
    chooseEntry,
    commitStage,
    useDemoStage
  }
}

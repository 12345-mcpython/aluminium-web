import { ref } from 'vue'
import { api } from '../api'
import { clampInt } from '../utils/format'
import { snap, applyLevels, error, memberName } from './useSession'
import { useNav } from './useNav'

// What this screen is about to build each member at, by cid: the level per slot and how high that slot may
// go. It starts from what the fight on screen was built with, so opening the screen never silently changes
// a level. The book is always read at the DRAFT levels, so what the cards show is what applying them would build.
const skillBook = ref(null)
const skillCid = ref(0)
const skillError = ref('')
const skillBusy = ref(false)
const skillApplied = ref(false)
const skillDrafts = ref({})

let skillSeq = 0
let skillPreviewTimer = null

const draftLevels = (cid) => {
  const one = skillDrafts.value[cid]
  return one ? one.levels : {}
}

const shownSkillLevel = (skill) => draftLevels(skillCid.value)[skill.slot] ?? skill.level

async function openSkills() {
  error.value = ''
  clearTimeout(skillPreviewTimer)
  useNav().go('skills')
  skillBook.value = null
  skillError.value = ''
  skillApplied.value = false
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

function requestSkillPreview() {
  clearTimeout(skillPreviewTimer)
  skillPreviewTimer = setTimeout(loadSkills, 250)
}

function pickSkillMember(cid) {
  clearTimeout(skillPreviewTimer)
  skillCid.value = cid
  loadSkills()
}

function setSkillLevel(slot, value, input) {
  const one = skillDrafts.value[skillCid.value]
  if (!one || !(slot in one.levels)) return
  const level = clampInt(value, 1, one.tops[slot])
  if (input) input.value = level
  if (one.levels[slot] === level) return
  one.levels[slot] = level
  skillApplied.value = false
  requestSkillPreview()
}

// A skill's level is fixed when a battle is BUILT, so applying one names the levels the NEXT battle is built
// at; what the party wears is left exactly as it is.
async function applySkills() {
  const levels = {}
  for (const member of snap.value.loadouts || []) {
    levels[member.cid] = { ...draftLevels(member.cid) }
  }
  skillApplied.value = await applyLevels(levels)
}

export function useSkills() {
  return {
    skillBook,
    skillCid,
    skillError,
    skillBusy,
    skillApplied,
    skillDrafts,
    draftLevels,
    shownSkillLevel,
    memberName,
    openSkills,
    loadSkills,
    pickSkillMember,
    setSkillLevel,
    applySkills,
    stop: () => clearTimeout(skillPreviewTimer)
  }
}

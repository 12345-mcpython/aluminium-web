import { ref } from 'vue'
import { api } from '../api'
import { clampInt } from '../utils/format'
import { characters, applyLevels, error, memberName } from './useSession'
import { useNav } from './useNav'

// What this screen is about to build each created character at: the level per slot and how high that slot
// may go, kept per copy so two copies of one template stay independent. The book is always read at the DRAFT
// levels, so what the cards show is what applying them would build.
const skillBook = ref(null)
const skillId = ref(0)
const skillError = ref('')
const skillBusy = ref(false)
const skillApplied = ref(false)
const skillDrafts = ref({})

let skillSeq = 0
let skillPreviewTimer = null

const draftLevels = (id) => {
  const one = skillDrafts.value[id]
  return one ? one.levels : {}
}

const shownSkillLevel = (skill) => draftLevels(skillId.value)[skill.slot] ?? skill.level

async function openSkills() {
  error.value = ''
  clearTimeout(skillPreviewTimer)
  useNav().go('skills')
  skillBook.value = null
  skillError.value = ''
  skillApplied.value = false
  skillBusy.value = true
  const members = characters.value
  try {
    // One kit per template: copies of one template share the data rows and differ only in their own levels.
    const books = new Map()
    await Promise.all(
      [...new Set(members.map((member) => member.cid))].map(async (cid) => {
        books.set(cid, await api.skills(cid))
      })
    )
    const next = {}
    for (const member of members) {
      const stated = member.skillLevels || {}
      const levels = {}
      const tops = {}
      for (const row of books.get(member.cid).skills) {
        // A row no slot names, or one with no parameter rows at all, has no level to set.
        if (!row.slot || !row.maxLevel) continue
        tops[row.slot] = row.maxLevel
        const applied = stated[row.slot]
        levels[row.slot] = clampInt(applied === undefined ? row.level : applied, 1, row.maxLevel)
      }
      next[member.id] = { cid: member.cid, levels, tops }
    }
    skillDrafts.value = next
  } catch (refused) {
    skillError.value = refused.message
    skillBusy.value = false
    return
  }
  skillBusy.value = false
  const inParty = members.find((member) => member.inParty)
  skillId.value = inParty ? inParty.id : members.length ? members[0].id : 0
  await loadSkills()
}

async function loadSkills() {
  const one = skillDrafts.value[skillId.value]
  if (!one) {
    skillBook.value = null
    return
  }
  const seq = ++skillSeq
  skillBusy.value = true
  skillError.value = ''
  try {
    const answer = await api.skillsPreview(one.cid, draftLevels(skillId.value))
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

function pickSkillMember(id) {
  clearTimeout(skillPreviewTimer)
  skillId.value = id
  loadSkills()
}

function setSkillLevel(slot, value, input) {
  const one = skillDrafts.value[skillId.value]
  if (!one || !(slot in one.levels)) return
  const level = clampInt(value, 1, one.tops[slot])
  if (input) input.value = level
  if (one.levels[slot] === level) return
  one.levels[slot] = level
  skillApplied.value = false
  requestSkillPreview()
}

// A skill's level is fixed when a battle is BUILT, so applying one names the levels the NEXT battle is built
// at for the character on screen; every other copy keeps its own levels.
async function applySkills() {
  skillApplied.value = await applyLevels({ [skillId.value]: { ...draftLevels(skillId.value) } })
}

export function useSkills() {
  return {
    skillBook,
    skillId,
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

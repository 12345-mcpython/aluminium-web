import { ref, watch } from 'vue'
import { keyOf } from '../utils/format'
import { snap } from './useSession'

// Everything the screen plays back when the snapshot changes: numbers leaving a card, a card that
// shakes, the trail a health bar leaves behind, the line a strike draws. None of it is state the
// server knows about; it is all derived from one snapshot replacing another.

const epoch = ref(0)
const losing = ref({})
const losingT = ref({})
const shaking = ref({})
const acting = ref({})
const floaters = ref([])
const strikes = ref([])
const quake = ref(false)
const roundBanner = ref(0)
const avShown = ref({})

const lastHp = {}
const lastToughness = {}
const avFrames = new Map()

let seenTotal = null
let floatId = 0
let strikeId = 0
let jitterAt = 0
let observed = false

const JITTER = [-18, 12, -6, 20, -12, 8, 0, 16, -20, 6]

// --------------------------------------------------------------- numbers

function pushFloat(key, text, kind) {
  const id = ++floatId
  const offset = JITTER[jitterAt % JITTER.length]
  jitterAt += 1
  floaters.value.push({ id, key, text, kind, offset })
  setTimeout(() => {
    floaters.value = floaters.value.filter((f) => f.id !== id)
  }, 1500)
}

function pushStrike(from, to, kind) {
  const id = ++strikeId
  strikes.value.push({ id, from, to, kind })
  setTimeout(() => {
    strikes.value = strikes.value.filter((s) => s.id !== id)
  }, 760)
}

function flash(key, heavy) {
  shaking.value[key] = true
  setTimeout(() => {
    shaking.value[key] = false
  }, 480)
  if (heavy) {
    quake.value = false
    requestAnimationFrame(() => {
      quake.value = true
    })
    setTimeout(() => {
      quake.value = false
    }, 420)
  }
}

function act(key) {
  acting.value[key] = true
  setTimeout(() => {
    acting.value[key] = false
  }, 620)
}

// A log line names its target in words; the size of a hit is written as the engine spells it.
function parseHits(entry) {
  const out = []
  for (const raw of entry.action.split(',')) {
    const segment = raw.trim()
    const hit = segment.match(/([-+])?\s*([\d.]+k?)\s+to\s+(.+)$/)
    if (hit) {
      const target = hit[3].replace(/\s*\[[^\]]*\]\s*$/, '').replace(/\s*\([^)]*\)\s*$/, '').trim()
      const shielded = /shield/i.test(segment)
      const kind = hit[1] === '+' || shielded ? (shielded ? 'shield' : 'heal') : 'damage'
      const digits = hit[2].endsWith('k') ? Number(hit[2].slice(0, -1)) * 1000 : Number(hit[2])
      out.push({
        target,
        text: (kind === 'damage' ? '-' : '+') + hit[2],
        kind,
        size: Number.isFinite(digits) ? digits : 0
      })
      continue
    }
    const broke = segment.match(/^breaks\s+(.+?)\s*\(/)
    if (broke) {
      out.push({ target: broke[1].trim(), text: 'BREAK', kind: 'break', size: 0 })
    }
  }
  return out
}

// The log window drops entries from its MIDDLE once it is full, so its length stops growing while the
// battle goes on. What the battle produced is `trimmed + entries.length`, and that is what has to be
// counted: counting the window alone silently loses every float after the first couple of hundred entries.
function noteNewLog(entries, trimmed, units) {
  const total = (trimmed || 0) + entries.length
  if (seenTotal === null || total < seenTotal) {
    // The first snapshot of a session, or a battle that was replaced: nothing on it is news.
    seenTotal = total
    return
  }
  const freshCount = total - seenTotal
  seenTotal = total
  if (freshCount <= 0) return
  const fresh = entries.slice(Math.max(0, entries.length - freshCount))
  const byName = {}
  for (const unit of units) {
    byName[unit.name] = unit
  }
  let at = 0
  for (const entry of fresh) {
    const actor = byName[entry.actor]
    for (const hit of parseHits(entry)) {
      const target = byName[hit.target]
      if (!target) continue
      // A whole turn arrives at once, so its hits are played back one after another instead of stacked.
      const delay = Math.min(at * 90, 720)
      at += 1
      const event = { actor, target, hit }
      setTimeout(() => play(event), delay)
    }
  }
}

function play({ actor, target, hit }) {
  const targetKey = keyOf(target)
  pushFloat(targetKey, hit.text, hit.kind)
  if (hit.kind === 'damage' || hit.kind === 'break') {
    // A hit that takes a quarter of the bar, or breaks a monster, shakes the whole field.
    const heavy = hit.kind === 'break' || (target.maxHp > 0 && hit.size >= target.maxHp * 0.25)
    flash(targetKey, heavy)
    if (actor && keyOf(actor) !== targetKey) {
      act(keyOf(actor))
      pushStrike(keyOf(actor), targetKey, hit.kind)
    }
  } else if (actor && keyOf(actor) !== targetKey) {
    act(keyOf(actor))
    pushStrike(keyOf(actor), targetKey, hit.kind)
  }
}

// ------------------------------------------------------------ action value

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

// ------------------------------------------------------------------ reset

// Nothing of the last battle may linger: a floating number, a shaking card or a half-open panel belonging
// to a fight that no longer exists reads as a glitch in the next one.
function reset() {
  seenTotal = 0
  for (const key of Object.keys(lastHp)) delete lastHp[key]
  for (const key of Object.keys(lastToughness)) delete lastToughness[key]
  avShown.value = {}
  floaters.value = []
  strikes.value = []
  losing.value = {}
  losingT.value = {}
  shaking.value = {}
  acting.value = {}
  quake.value = false
  roundBanner.value = 0
}

function startEpoch() {
  epoch.value += 1
  reset()
}

// ----------------------------------------------------------------- observe

function observe() {
  if (observed) return
  observed = true

  watch(snap, (value) => {
    if (!value) return
    const units = [...value.party, ...value.summons, ...value.enemies]
    for (const unit of units) {
      const key = keyOf(unit)
      const before = lastHp[key]
      lastHp[key] = unit.hp
      if (before !== undefined && unit.hp < before - 0.5) {
        losing.value[key] = true
        setTimeout(() => {
          losing.value[key] = false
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
    noteNewLog(value.log, value.trimmed, units)
  })

  watch(
    () => (snap.value ? snap.value.round : 0),
    (round, before) => {
      if (round && before && round > before) {
        roundBanner.value = round
        setTimeout(() => {
          roundBanner.value = 0
        }, 1600)
      }
    }
  )
}

// The pieces the battle screen reads directly, without going through the composable.
export {
  epoch,
  losing,
  losingT,
  shaking,
  acting,
  floaters,
  strikes,
  quake,
  roundBanner,
  avShown,
  startEpoch,
  reset
}

export function useBattleFx() {
  observe()
  return {
    epoch,
    losing,
    losingT,
    shaking,
    acting,
    floaters,
    strikes,
    quake,
    roundBanner,
    avShown,
    startEpoch,
    reset,
    floatsFor: (unit) => {
      const key = keyOf(unit)
      return floaters.value.filter((f) => f.key === key)
    }
  }
}

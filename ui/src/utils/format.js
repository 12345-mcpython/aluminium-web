// The seven elements the engine knows, as the screen shows them. The wire carries the data's own
// spelling ("Fire", "thunder", "FIRE"), so every lookup goes through toLowerCase.
export const ELEMENTS = {
  physical: { label: '物理', color: 'var(--el-physical)' },
  fire: { label: '火', color: 'var(--el-fire)' },
  ice: { label: '冰', color: 'var(--el-ice)' },
  thunder: { label: '雷', color: 'var(--el-thunder)' },
  wind: { label: '风', color: 'var(--el-wind)' },
  quantum: { label: '量子', color: 'var(--el-quantum)' },
  imaginary: { label: '虚数', color: 'var(--el-imaginary)' }
}

export const elInfo = (name) => ELEMENTS[String(name || '').toLowerCase()] || null

export const elLabel = (name) => (elInfo(name) ? elInfo(name).label : name)

export const elStyle = (name) => ({ '--el': elInfo(name) ? elInfo(name).color : 'var(--mute)' })

export const whole = (value) => Math.round(value)

export const ratio = (part, total) => (total > 0 ? Math.min(1, Math.max(0, part / total)) : 0)

export const pct = (value) => (value * 100).toFixed(1).replace(/\.0$/, '') + '%'

// The skill types the data spells in English, in the words the server already hands over as a slot label:
// 普攻 / 战技 / 终结技 / 秘技 / 地图普攻 are that server's own `slotLabel` for the slot each type fills. A type
// this table does not name - an assist or an elation cast - keeps the data's own spelling.
export const ATTACK_TYPE_NAMES = {
  Normal: '普攻',
  BPSkill: '战技',
  Ultra: '终结技',
  Maze: '秘技',
  MazeNormal: '地图普攻'
}

// The engine's effect classifications. The engine names none of them in Chinese, so these are the words the
// project's own curated data already uses for them; a value this table does not name keeps its own spelling.
export const EFFECT_NAMES = {
  SINGLE_ATTACK: '单体攻击',
  AOE_ATTACK: '全体攻击',
  BLAST: '扩散攻击',
  BOUNCE: '弹射',
  RESTORE: '恢复',
  SUPPORT: '支援',
  DEFENCE: '护盾',
  ENHANCE: '强化',
  IMPAIR: '削弱',
  SUMMON: '召唤',
  MAZE_ATTACK: '地图攻击'
}

export const attackTypeCn = (type) => (type ? ATTACK_TYPE_NAMES[type] || type : '')

export const effectCn = (effect) => (effect ? EFFECT_NAMES[effect] || effect : '')

// The nine paths, in the words the engine's own Path table spells them - the same nine names
// `/api/equipment` hands over as `pathNames`, keyed there by the data-side bucket instead. A path this
// table does not name keeps the data's own spelling rather than being given a name nobody wrote.
export const PATH_NAMES = {
  Preservation: '存护',
  Destruction: '毁灭',
  Hunt: '巡猎',
  Erudition: '智识',
  Harmony: '同谐',
  Nihility: '虚无',
  Abundance: '丰饶',
  Remembrance: '记忆',
  Elation: '欢愉'
}

export const pathCn = (path) => (path ? PATH_NAMES[path] || path : '')

// A character's name with its path, so two forms of one name (the same character on two paths) stay
// apart. A unit with no path - an enemy, a summon - is just its name.
export const whoLabel = (unit) => {
  if (!unit) return ''
  const name = unit.nameCn || unit.name || ''
  const path = pathCn(unit.path)
  return path ? name + ' · ' + path : name
}

// The labels for units the engine names only by its English name. Two forms of one character share that
// name, so a name that is not unique keeps the Chinese name alone rather than a path that may belong to
// the other one.
export const labelsByName = (units) => {
  const map = new Map()
  for (const unit of units) {
    const label = whoLabel(unit)
    const seen = map.get(unit.name)
    map.set(unit.name, seen === undefined || seen === label ? label : unit.nameCn || unit.name)
  }
  return map
}

// A unit's identity on screen: its camp and its index inside that camp.
export const keyOf = (unit) => unit.camp + ':' + unit.index

// The wire carries int fields, so every number a person types is brought back inside its bounds.
export const clampInt = (value, low, high) => {
  const number = Math.floor(Number(value))
  if (!Number.isFinite(number)) return low
  return Math.min(high, Math.max(low, number))
}

export const fmt = (value, digits = 0) => {
  if (value === null || value === undefined || !Number.isFinite(Number(value))) return '—'
  return Number(value).toLocaleString('zh-CN', { maximumFractionDigits: digits })
}

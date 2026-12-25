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

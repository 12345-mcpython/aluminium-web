const base = '/api'

async function request(path, options) {
  const response = await fetch(base + path, options)
  const text = await response.text()
  const data = text ? JSON.parse(text) : null
  if (!response.ok) {
    throw new Error((data && data.error) || response.statusText)
  }
  return data
}

function post(path, body) {
  return request(path, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: body === undefined ? undefined : JSON.stringify(body)
  })
}

export const api = {
  state: () => request('/state'),
  roster: () => request('/roster'),
  order: (slot, target) => post('/order', { slot, target }),
  forget: () => post('/forget'),
  advance: (auto) => post('/advance', { auto: Boolean(auto) }),
  ultra: (member) => post('/ultra', { member }),
  technique: (cid) => post('/technique', { cid }),
  filter: () => post('/filter'),
  reset: (ids, techniques, loadouts) => post('/reset', { ids, techniques, loadouts }),
  equipment: () => request('/equipment'),
  preview: (loadout) => post('/equipment/preview', loadout),
  skills: (cid) => request('/skills/' + cid),
  skillsPreview: (cid, skillLevels) => post('/skills/preview', { cid, skillLevels }),
  settings: (enemyLevel) => post('/settings', { enemyLevel })
}

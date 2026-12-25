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
  // The battle's own life: opened, started, and destroyed by closing it or by its own ending.
  open: () => post('/open'),
  start: () => post('/start'),
  close: () => post('/close'),
  // What the NEXT battle is built with; these never touch a battle that is running.
  party: (ids, techniques) => post('/party', { ids, techniques }),
  loadouts: (members) => post('/loadouts', members),
  levels: (levels) => post('/levels', { levels }),
  // The endgame stage for the next battle; null goes back to the demo battle.
  endgame: () => request('/endgame'),
  stage: (stageId) => post('/stage', { stageId }),
  technique: (cid) => post('/technique', { cid }),
  exRank: (cid, on) => post('/ex-rank', { cid, on: Boolean(on) }),
  eidolon: (cid, rank) => post('/eidolon', { cid, rank: Number(rank) }),
  entrant: (cid, method) => post('/entrant', { cid, method }),
  settings: (patch) => post('/settings', patch),
  // Moves in the battle on screen.
  order: (slot, target) => post('/order', { slot, target }),
  forget: () => post('/forget'),
  advance: (auto) => post('/advance', { auto: Boolean(auto) }),
  ultra: (member) => post('/ultra', { member }),
  filter: () => post('/filter'),
  // Questions about equipment and skills, which never touch a battle.
  equipment: () => request('/equipment'),
  preview: (loadout) => post('/equipment/preview', loadout),
  skills: (cid) => request('/skills/' + cid),
  skillsPreview: (cid, skillLevels) => post('/skills/preview', { cid, skillLevels })
}

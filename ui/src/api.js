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

function send(method, path, body) {
  return request(path, {
    method,
    headers: { 'Content-Type': 'application/json' },
    body: body === undefined ? undefined : JSON.stringify(body)
  })
}

function post(path, body) {
  return send('POST', path, body)
}

function put(path, body) {
  return send('PUT', path, body)
}

function remove(path) {
  return request(path, { method: 'DELETE' })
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
  technique: (characterId) => post('/technique', { characterId }),
  exRank: (characterId, on) => post('/ex-rank', { characterId, on: Boolean(on) }),
  eidolon: (characterId, rank) => post('/eidolon', { characterId, rank: Number(rank) }),
  entrant: (characterId, method) => post('/entrant', { characterId, method }),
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
  skillsPreview: (cid, skillLevels) => post('/skills/preview', { cid, skillLevels }),
  // Created characters: every saved copy of a game-data template, each with its own level, light cone,
  // relics, skills and ranks. A party names copies by their own id, never by the template.
  characters: () => request('/characters'),
  createCharacter: (cid, level) => post('/characters', { cid: Number(cid), level }),
  deleteCharacter: (id) => remove('/characters/' + id),
  // The saved relic library. Every change answers with the whole screen, library included.
  createRelic: (relic) => post('/relics', relic),
  updateRelic: (id, relic) => put('/relics/' + id, relic),
  deleteRelic: (id) => remove('/relics/' + id),
  equipRelic: (id, characterId) => post('/relics/' + id + '/equip', { characterId }),
  unequipRelic: (id) => post('/relics/' + id + '/unequip'),
  // A reliquary-archiver export, either the whole file or its bare relics array, applied in one batch.
  importRelics: (mode, archive) => post('/relics/import?mode=' + encodeURIComponent(mode), archive),
  // The server's own combined filter over the library: alternatives inside one list, every list applied
  // together. Read-only; it answers with the matching pieces in library order.
  filterRelics: (query) => post('/relics/filter', query),
  // The whole export again, this time for the account: characters, their light cones and the relics they wear.
  importArchive: (mode, archive) => post('/archive/import?mode=' + encodeURIComponent(mode), archive),
  // What the engine builds for ONE saved piece, worn or not. Read-only: it never touches the save.
  relicPreview: (id) => request('/relics/' + id + '/preview'),
  // The same for several pieces in one call: a map of id to that piece's preview. Read-only as well.
  relicPreviews: (ids) => post('/relics/preview', { ids })
}

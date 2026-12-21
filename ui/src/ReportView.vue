<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'

const emit = defineEmits(['back'])
const CAPTURE_ID = '20261221_190958_458'

const report = ref(null)
const loading = ref(true)
const error = ref('')
const tab = ref('overview')

const TABS = [
  { id: 'overview', label: '总览' },
  { id: 'damage', label: '伤害明细' },
  { id: 'casts', label: '施放复现' },
  { id: 'heal', label: '治疗与护盾' },
  { id: 'state', label: '状态与行动' },
  { id: 'raw', label: '原始事件' }
]

onMounted(load)

async function load() {
  loading.value = true
  error.value = ''
  try {
    const response = await fetch('/captures/' + CAPTURE_ID + '/report.json')
    if (!response.ok) throw new Error('HTTP ' + response.status)
    report.value = await response.json()
  } catch (problem) {
    error.value = String((problem && problem.message) || problem)
  } finally {
    loading.value = false
  }
}

// ------------------------------------------------------------------ helpers

const fmt = (v, digits = 0) => {
  if (v === null || v === undefined || !Number.isFinite(Number(v))) return '—'
  return Number(v).toLocaleString('zh-CN', { maximumFractionDigits: digits })
}
const pct = (v) => (Number(v) * 100).toFixed(2) + '%'
const D = computed(() => (report.value ? report.value : {}))
const players = computed(() => (report.value ? report.value.names.players : {}))
const entities = computed(() => (report.value ? report.value.names.entities : {}))
const enemies = computed(() => (report.value ? report.value.names.enemies : {}))

const playerName = (uid) => players.value[String(uid)] || 'uid ' + uid
const entityName = (uid) => entities.value[String(uid)] || players.value[String(uid)] || 'uid ' + uid
const enemyName = (uid) => enemies.value[String(uid)] || 'uid ' + uid
const ownerName = (uid) => players.value[String(uid)] || 'uid ' + uid

const actorLabel = (d) =>
  d.attackerKind === 'Servant' ? entityName(d.entityUid) : playerName(d.attackerUid)

const relicText = (m) => (m.relics || []).map((r) => r.name).join(' / ')
const basesText = (arr) => {
  if (!arr || !arr.length) return '(none)'
  return arr.map((b) => fmt(b.v, 4) + (b.n > 1 ? ' ×' + b.n : '')).join(', ')
}

const durationText = computed(() => {
  if (!report.value) return ''
  const start = new Date(report.value.manifest.started_at).getTime()
  const end = new Date(report.value.manifest.ended_at).getTime()
  if (!Number.isFinite(start) || !Number.isFinite(end)) return '—'
  const sec = Math.max(0, Math.round((end - start) / 1000))
  const m = Math.floor(sec / 60)
  const s = sec % 60
  return m + ' 分 ' + String(s).padStart(2, '0') + ' 秒'
})

const durationMs = computed(() => {
  const end = Number(report.value.battle.turnHistory.at(-1)?.actionValue ?? 0)
  return end
})

const manifestRows = computed(() => {
  const m = report.value.manifest
  const b = report.value.battle
  return [
    ['format', m.format],
    ['plugin_version', m.plugin_version],
    ['started_at', m.started_at],
    ['ended_at', m.ended_at],
    ['时长', durationText.value],
    ['battle_seed', m.battle_seed],
    ['rng_counter', m.rng_counter],
    ['packet_count', fmt(m.packet_count)],
    ['damage_count', m.damage_count],
    ['dropped', m.dropped],
    ['complete', String(m.complete)],
    ['interrupted', String(m.interrupted)],
    ['stopped_by_user', String(m.stopped_by_user)],
    ['events_bytes', fmt(m.events_bytes)],
    ['stage_id', b.begin ? b.begin.stage_id : '—'],
    ['max_cycles / max_waves', b.begin ? b.begin.max_cycles + ' / ' + b.begin.max_waves : '—'],
    ['turn_count', b.turnCount],
    ['total_damage', fmt(b.totalDamage, 2)],
    ['action_value', fmt(b.actionValue, 2)]
  ]
})

// ------------------------------------------------------------------ damage tab

const damageType = ref('')
const damageActor = ref('')
const damageSort = ref('i')
const damagePage = ref(1)
const DAMAGE_PAGE = 40
const openedDamage = ref(new Set())

const damageTypes = computed(() => {
  const seen = []
  for (const d of report.value.damages) if (!seen.includes(d.type)) seen.push(d.type)
  return seen
})

const attackerOptions = computed(() => (report.value ? report.value.totals.byAttacker : []))
const filteredDamages = computed(() => {
  let list = report.value.damages
  if (damageType.value) list = list.filter((d) => d.type === damageType.value)
  if (damageActor.value) list = list.filter((d) => String(d.attackerUid) === damageActor.value)
  if (damageSort.value === 'damage') list = [...list].sort((a, b) => b.damage - a.damage)
  return list
})
const filteredDamageSum = computed(() => filteredDamages.value.reduce((sum, d) => sum + (d.damage || 0), 0))
const damagePages = computed(() => Math.max(1, Math.ceil(filteredDamages.value.length / DAMAGE_PAGE)))
const damagePageRows = computed(() =>
  filteredDamages.value.slice((damagePage.value - 1) * DAMAGE_PAGE, damagePage.value * DAMAGE_PAGE)
)
watch([damageType, damageActor, damageSort], () => (damagePage.value = 1))

function toggleDamage(i) {
  const next = new Set(openedDamage.value)
  if (next.has(i)) next.delete(i)
  else next.add(i)
  openedDamage.value = next
}

const elColor = (name) => {
  const map = {
    Ice: '#6fc7ff',
    Wind: '#5fe0b0',
    Fire: '#ff6b4a',
    Thunder: '#c77dff',
    Quantum: '#7f8cff',
    Imaginary: '#ffd24a',
    Physical: '#c9ced6'
  }
  return map[name] || '#8b93a1'
}

// ------------------------------------------------------------------ casts tab

const openedCast = ref(new Set())
function toggleCast(i) {
  const next = new Set(openedCast.value)
  if (next.has(i)) next.delete(i)
  else next.add(i)
  openedCast.value = next
}

const usePage = ref(1)
const USE_PAGE = 30
const usePages = computed(() => Math.max(1, Math.ceil(report.value.uses.length / USE_PAGE)))
const usePageRows = computed(() =>
  report.value.uses.slice((usePage.value - 1) * USE_PAGE, usePage.value * USE_PAGE)
)
const castDamageByIndex = computed(() => {
  const map = {}
  for (const d of report.value.damages) {
    const key = d.cast
    if (!map[key]) map[key] = { damage: 0, count: 0 }
    map[key].damage += d.damage || 0
    map[key].count += 1
  }
  return map
})

// ------------------------------------------------------------------ heal / shield tab

const healPage = ref(1)
const HEAL_PAGE = 40
const healPages = computed(() => Math.max(1, Math.ceil(report.value.heals.length / HEAL_PAGE)))
const healPageRows = computed(() =>
  report.value.heals.slice((healPage.value - 1) * HEAL_PAGE, healPage.value * HEAL_PAGE)
)
const shieldPage = ref(1)
const SHIELD_PAGE = 30
const shieldPages = computed(() => Math.max(1, Math.ceil(report.value.shields.length / SHIELD_PAGE)))
const shieldPageRows = computed(() =>
  report.value.shields.slice((shieldPage.value - 1) * SHIELD_PAGE, shieldPage.value * SHIELD_PAGE)
)
const healBySkill = computed(() => {
  const m = new Map()
  for (const h of report.value.heals) {
    const k = h.skillId === null || h.skillId === undefined ? '无技能 id' : h.skillId
    const cur = m.get(k) || { skillId: k, amount: 0, count: 0 }
    cur.amount += h.amount || 0
    cur.count += 1
    m.set(k, cur)
  }
  return [...m.values()].sort((a, b) => b.amount - a.amount)
})

const skillNameOf = (id) => {
  if (id === null || id === undefined) return '—'
  for (const u of report.value.uses) if (u.skillId === id) return u.name || String(id)
  return String(id)
}

// ------------------------------------------------------------------ state tab

const advPage = ref(1)
const ADV_PAGE = 30
const advPages = computed(() => Math.max(1, Math.ceil(report.value.advances.length / ADV_PAGE)))
const advPageRows = computed(() =>
  report.value.advances.slice((advPage.value - 1) * ADV_PAGE, advPage.value * ADV_PAGE)
)
const modPage = ref(1)
const MOD_PAGE = 30
const modPages = computed(() => Math.max(1, Math.ceil(report.value.modifiers.length / MOD_PAGE)))
const modPageRows = computed(() =>
  report.value.modifiers.slice((modPage.value - 1) * MOD_PAGE, modPage.value * MOD_PAGE)
)

// ------------------------------------------------------------------ raw events tab

const RAW_PAGE = 20
const RAW_KEEP = 400
const raw = reactive({
  type: '',
  loading: false,
  error: '',
  total: 0,
  items: [],
  kept: 0,
  page: 1
})

const rawTypes = computed(() => Object.entries(report.value.eventCounts))
const rawPages = computed(() => Math.max(1, Math.ceil(raw.items.length / RAW_PAGE)))
const rawPageRows = computed(() =>
  raw.items.slice((raw.page - 1) * RAW_PAGE, raw.page * RAW_PAGE)
)

async function loadRaw(type) {
  raw.type = type
  raw.loading = true
  raw.error = ''
  raw.items = []
  raw.total = 0
  raw.page = 1
  try {
    const response = await fetch('/captures/' + CAPTURE_ID + '/events.jsonl.gz')
    if (!response.ok) throw new Error('HTTP ' + response.status)
    const needle = '"name":"' + type + '"'
    const stream = response.body
      .pipeThrough(new DecompressionStream('gzip'))
      .pipeThrough(new TextDecoderStream())
    const reader = stream.getReader()
    let buffer = ''
    let total = 0
    let kept = 0
    for (;;) {
      const { value, done } = await reader.read()
      if (done) break
      buffer += value
      let at
      while ((at = buffer.indexOf('\n')) >= 0) {
        const line = buffer.slice(0, at)
        buffer = buffer.slice(at + 1)
        if (!line) continue
        if (line.includes(needle)) {
          total += 1
          if (kept < RAW_KEEP) {
            raw.items.push(JSON.parse(line))
            kept += 1
          }
        }
      }
    }
    raw.total = total
    raw.kept = kept
  } catch (problem) {
    raw.error = String((problem && problem.message) || problem)
  } finally {
    raw.loading = false
  }
}

function rawSummary(e) {
  const p = e.payload || {}
  switch (e.name) {
    case 'OnDamage':
      return 'cast ' + p.cast_index + ' · ' + p.type + ' · ' + (p.attacker ? p.attacker.uid : '?') + ' → ' +
        (p.target ? p.target.uid : '?') + ' · ' + fmt(p.damage, 1)
    case 'OnHeal':
      return 'cast ' + p.cast_index + ' · ' + (p.target ? p.target.uid : '?') + ' · +' + fmt(p.amount, 1)
    case 'OnShield':
      return 'cast ' + p.cast_index + ' · ' + (p.target ? p.target.uid : '?') + ' · Δ' + fmt(p.delta, 1)
    case 'OnUseSkill':
      return 'cast ' + p.cast_index + ' · ' + (p.skill ? p.skill.name : '?') + ' · ' + (p.avatar ? p.avatar.uid : '?')
    case 'OnStatChange':
      return (p.entity ? p.entity.uid : '?') + ' · ' + (p.property ? p.property.type : '?') + ' = ' +
        fmt(p.property ? p.property.value : null, 3)
    case 'OnModifierChange':
      return p.action + ' ' + p.name + ' · ' + (p.target ? p.target.uid : '?')
    case 'OnActionAdvance':
      return (p.target ? p.target.uid : '?') + ' · Δ' + fmt(p.delta, 2) + ' → ' + fmt(p.action_value_after, 2)
    case 'OnCritRoll':
      return 'crit=' + p.is_critical + ' roll=' + fmt(p.roll, 4)
    case 'OnRngDraw':
      return 'value=' + fmt(p.value, 6) + ' counter=' + p.counter
    case 'OnBattleBegin':
      return 'stage ' + p.stage_id + ' · max_cycles ' + p.max_cycles + ' · max_waves ' + p.max_waves
    case 'OnBattleEnd':
      return 'total_damage ' + fmt(p.total_damage, 2) + ' · turns ' + p.turn_count
    case 'OnInitializeEnemy':
      return (p.enemy ? p.enemy.name : '?') + ' · ' + (p.enemy ? p.enemy.uid : '?')
    case 'OnSetBattleLineup':
      return (p.avatars || []).map((a) => a.name).join(' / ')
    default:
      return ''
  }
}

// ------------------------------------------------------------------ templates
</script>

<template>
  <section class="report">
    <div class="rhead">
      <button class="back" @click="emit('back')">← 返回主界面</button>
      <div class="rtitle">
        <h1>战斗记录</h1>
        <span class="rid">{{ CAPTURE_ID }}</span>
      </div>
      <a class="dl" :href="'/captures/' + CAPTURE_ID + '/events.jsonl.gz'" download>下载原始录制 (gzip)</a>
    </div>

    <p v-if="loading" class="hint loading">读取战报中…</p>
    <p v-else-if="error" class="error">{{ error }}</p>

    <template v-else-if="report">
      <div class="quick">
        <div class="q">
          <span>总伤害</span>
          <b>{{ fmt(report.totals.damage, 0) }}</b>
          <small>{{ report.totals.damageCount }} 条伤害 · {{ report.battle.turnCount }} 回合</small>
        </div>
        <div class="q good">
          <span>引擎复现</span>
          <b>{{ report.formula.summary.reproduced }} / {{ report.formula.summary.total }}</b>
          <small>
            施放 {{ report.replaySummary.agree }} / {{ report.replaySummary.driven }} · 派生
            {{ report.replaySummary.foldedMatched }} / {{ report.replaySummary.folded }}
          </small>
        </div>
        <div class="q">
          <span>录制</span>
          <b>{{ fmt(report.manifest.packet_count) }} 包</b>
          <small>complete {{ report.manifest.complete }} · dropped {{ report.manifest.dropped }}</small>
        </div>
        <div class="q">
          <span>战斗时长</span>
          <b>{{ durationText }}</b>
          <small>seed {{ report.manifest.battle_seed }}</small>
        </div>
      </div>

      <nav class="tabs">
        <button
          v-for="t in TABS"
          :key="t.id"
          :class="{ on: tab === t.id }"
          @click="tab = t.id"
        >
          {{ t.label }}
        </button>
      </nav>

      <!-- ============================================================ 总览 -->
      <div v-if="tab === 'overview'" class="pane">
        <div class="two">
          <article class="card">
            <h2>录制信息</h2>
            <dl class="kv">
              <template v-for="row in manifestRows" :key="row[0]">
                <dt>{{ row[0] }}</dt>
                <dd>{{ row[1] }}</dd>
              </template>
            </dl>
          </article>
          <article class="card">
            <h2>引擎复现</h2>
            <div class="verdict-grid">
              <div>
                <b>{{ report.formula.summary.reproduced }} / {{ report.formula.summary.total }}</b>
                <span>伤害事件逐条复现</span>
              </div>
              <div>
                <b>{{ report.replaySummary.agree }} / {{ report.replaySummary.driven }}</b>
                <span>施放 base 一致（differ {{ report.replaySummary.differ }}）</span>
              </div>
              <div>
                <b>{{ report.replaySummary.foldedMatched }} / {{ report.replaySummary.folded }}</b>
                <span>派生/折叠组匹配</span>
              </div>
            </div>
            <p class="hint">
              复现方式：<code>compare-capture</code> 逐条把 OnDamage 的公式输入喂给引擎；<code>replay --derive --strict</code>
              按捕获的施放顺序驱动引擎，逐 cast 对照 base。
            </p>
            <p class="hint">
              捕获共 {{ fmt(report.manifest.packet_count) }} 个包 · {{ Object.keys(report.eventCounts).length }} 种事件 ·
              {{ fmt(report.totals.statChanges) }} 条 OnStatChange。
            </p>
          </article>
        </div>

        <h2 class="blocktitle">队伍</h2>
        <div class="team">
          <article v-for="m in report.team" :key="m.cid" class="member">
            <h3>
              {{ m.name }}
              <small>#{{ m.cid }}</small>
            </h3>
            <p class="meta">
              等级 {{ m.level }} · 星魂 {{ m.eidolon }}
              <template v-if="m.memosprite"> · 忆灵 {{ m.memoName }}</template>
            </p>
            <p class="meta">光锥 {{ m.cone.name }} <small>#{{ m.cone.id }} · Lv {{ m.cone.level }} · 叠影 {{ m.cone.rank }}</small></p>
            <p class="meta small">遗器 {{ relicText(m) }}</p>
          </article>
        </div>

        <h2 class="blocktitle">伤害归因</h2>
        <div class="bars">
          <div v-for="a in report.totals.byAttacker" :key="a.key" class="barrow">
            <span class="bname">{{ a.name }}</span>
            <div class="track"><i :style="{ width: a.share * 100 + '%' }"></i></div>
            <span class="bnum">
              {{ fmt(a.damage, 0) }}
              <small>{{ (a.share * 100).toFixed(1) }}% · {{ a.hits }} 条 · 暴击 {{ a.crits }}</small>
            </span>
          </div>
        </div>
        <div class="chips">
          <span v-for="t in report.totals.byType" :key="t.key" class="chip">
            {{ t.name }} · {{ fmt(t.damage, 0) }} <small>{{ t.hits }} 条</small>
          </span>
        </div>
        <div class="chips">
          <span v-for="t in report.totals.byEntity" :key="'e' + t.key" class="chip alt">
            {{ t.name }} · {{ fmt(t.damage, 0) }}
          </span>
        </div>

        <h2 class="blocktitle">敌人初始化（{{ report.enemies.length }}）</h2>
        <div class="scroll">
          <table>
            <thead>
              <tr>
                <th>uid</th>
                <th>id</th>
                <th>名称</th>
                <th class="r">等级</th>
                <th class="r">生命上限</th>
                <th class="r">攻击</th>
                <th class="r">防御</th>
                <th class="r">速度</th>
                <th class="r">韧性</th>
                <th class="r">抗性</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="e in report.enemies" :key="e.uid">
                <td>{{ e.uid }}</td>
                <td>{{ e.id }}</td>
                <td>{{ e.name }}</td>
                <td class="r">{{ fmt(e.level, 0) }}</td>
                <td class="r">{{ fmt(e.maxHp, 0) }}</td>
                <td class="r">{{ fmt(e.attack, 2) }}</td>
                <td class="r">{{ fmt(e.defence, 2) }}</td>
                <td class="r">{{ fmt(e.speed, 2) }}</td>
                <td class="r">{{ fmt(e.maxStance, 0) }}</td>
                <td class="r">{{ fmt(e.statusResistance, 3) }}</td>
              </tr>
            </tbody>
          </table>
        </div>

        <h2 class="blocktitle">回合伤害（turn_history，{{ report.battle.turnHistory.length }} 条）</h2>
        <div class="scroll turnscroll">
          <table>
            <thead>
              <tr>
                <th>#</th>
                <th class="r">action_value</th>
                <th class="r">cycle</th>
                <th class="r">wave</th>
                <th class="r">total_damage</th>
                <th v-for="a in report.battle.avatars" :key="a.id" class="r">{{ a.name }}</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="(t, ix) in report.battle.turnHistory" :key="ix">
                <td>{{ ix + 1 }}</td>
                <td class="r">{{ fmt(t.action_value, 2) }}</td>
                <td class="r">{{ t.cycle }}</td>
                <td class="r">{{ t.wave }}</td>
                <td class="r"><b>{{ fmt(t.total_damage, 0) }}</b></td>
                <td v-for="(v, ai) in t.avatars_turn_damage" :key="ai" class="r">{{ fmt(v, 0) }}</td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>

      <!-- ============================================================ 伤害 -->
      <div v-else-if="tab === 'damage'" class="pane">
        <div class="filters">
          <label>
            类型
            <select v-model="damageType">
              <option value="">全部</option>
              <option v-for="t in damageTypes" :key="t" :value="t">{{ t }}</option>
            </select>
          </label>
          <label>
            攻击者
            <select v-model="damageActor">
              <option value="">全部</option>
              <option v-for="a in attackerOptions" :key="a.key" :value="String(a.key)">{{ a.name }}</option>
            </select>
          </label>
          <label>
            排序
            <select v-model="damageSort">
              <option value="i">事件顺序</option>
              <option value="damage">伤害从高到低</option>
            </select>
          </label>
          <span class="hint">筛选 {{ filteredDamages.length }} 条 · 合计 {{ fmt(filteredDamageSum, 0) }}</span>
        </div>

        <div class="scroll">
          <table class="dmg-table">
            <thead>
              <tr>
                <th class="r">#</th>
                <th class="r">cast</th>
                <th class="r">turn</th>
                <th>类型</th>
                <th>攻击者</th>
                <th>技能</th>
                <th>目标</th>
                <th class="r">伤害</th>
                <th>暴击</th>
                <th class="r">base</th>
              </tr>
            </thead>
            <tbody>
              <template v-for="d in damagePageRows" :key="d.i">
                <tr class="row" @click="toggleDamage(d.i)">
                  <td class="r">{{ d.i }}</td>
                  <td class="r">{{ d.cast }}</td>
                  <td class="r">{{ d.turn }}</td>
                  <td><span class="tag" :class="'ty-' + d.type">{{ d.type }}</span></td>
                  <td>
                    {{ actorLabel(d) }}
                    <small v-if="d.attackerKind === 'Servant'" class="dim"> / {{ playerName(d.attackerUid) }}</small>
                  </td>
                  <td>
                    {{ d.skillName }}
                    <small class="dim" :style="{ color: elColor(d.element) }">{{ d.element }}</small>
                  </td>
                  <td>{{ enemyName(d.targetUid) }}</td>
                  <td class="r"><b>{{ fmt(d.damage, 1) }}</b></td>
                  <td>{{ d.crit ? '✦ 暴击' : '—' }}</td>
                  <td class="r">{{ fmt(d.base, 4) }}</td>
                </tr>
                <tr v-if="openedDamage.has(d.i)" class="detailrow">
                  <td colspan="10">
                    <div class="dgrid">
                      <div><span>录制伤害</span><b>{{ fmt(d.damage, 6) }}</b></div>
                      <div><span>引擎逐条公式</span><b>{{ fmt(d.formulaEngine, 6) }}</b></div>
                      <div><span>相对差</span><b>{{ d.formulaDiffPct === null ? '—' : Number(d.formulaDiffPct).toExponential(2) + '%' }}</b></div>
                      <div><span>base（raw_damage_before_modifiers）</span><b>{{ fmt(d.base, 6) }}</b></div>
                      <div><span>damage_percentage</span><b>{{ d.pct }}</b></div>
                      <div><span>攻击类型 / 等级</span><b>{{ d.attackType }} / {{ d.skillLevel }}</b></div>
                      <div><span>目标 HP</span><b>{{ fmt(d.hpBefore, 2) }} → {{ fmt(d.hpAfter, 2) }}</b></div>
                      <div><span>过杀 / 护盾吸收</span><b>{{ fmt(d.overkill, 2) }} / {{ fmt(d.shieldAbsorbed, 1) }}</b></div>
                      <div><span>韧性</span><b>{{ fmt(d.toughBefore, 0) }} → {{ fmt(d.toughAfter, 0) }} / {{ fmt(d.toughMax, 0) }}</b></div>
                      <div><span>攻击者实体</span><b>{{ entityName(d.entityUid) }} ({{ d.entityUid }})</b></div>
                      <div><span>技能 id / 槽</span><b>{{ d.skillId }} / {{ d.slot }}</b></div>
                      <div><span>rule.source</span><b>{{ d.ruleSource || '—' }}</b></div>
                    </div>
                  </td>
                </tr>
              </template>
            </tbody>
          </table>
        </div>
        <div class="pager">
          <button :disabled="damagePage <= 1" @click="damagePage -= 1">上一页</button>
          <span>第 {{ damagePage }} / {{ damagePages }} 页</span>
          <button :disabled="damagePage >= damagePages" @click="damagePage += 1">下一页</button>
        </div>
      </div>

      <!-- ============================================================ 施放 -->
      <div v-else-if="tab === 'casts'" class="pane">
        <article class="card slim">
          <h2>引擎回放对照（{{ report.casts.length }} 次施放）</h2>
          <p class="hint">
            {{ report.replaySummary.agree }} agree · {{ report.replaySummary.differ }} differ ·
            {{ report.replaySummary.notComparable }} not comparable ·
            派生 {{ report.replaySummary.foldedMatched }} / {{ report.replaySummary.folded }} 匹配。
            点击一行看回放日志里的 seeded / isolated / prelude 注记。
          </p>
        </article>
        <div class="scroll">
          <table>
            <thead>
              <tr>
                <th class="r">cast</th>
                <th>行动者</th>
                <th>类型</th>
                <th class="r">命中/目标</th>
                <th class="r">录制伤害</th>
                <th class="r">引擎实例</th>
                <th class="r">引擎伤害</th>
                <th>判定</th>
              </tr>
            </thead>
            <tbody>
              <template v-for="c in report.casts" :key="c.cast">
                <tr class="row" @click="toggleCast(c.cast)">
                  <td class="r">{{ c.cast }}</td>
                  <td>{{ c.actorName }} <small class="dim">#{{ c.actor }}</small></td>
                  <td>{{ c.kind }}</td>
                  <td class="r">{{ c.hits }}h / {{ c.targets }}t</td>
                  <td class="r">{{ fmt(c.captureDamage, 2) }}</td>
                  <td class="r">{{ c.engineInstances }}</td>
                  <td class="r">{{ fmt(c.engineDamage, 2) }}</td>
                  <td><span class="verdict" :class="c.agrees ? 'ok' : 'bad'">{{ c.verdict }}</span></td>
                </tr>
                <tr v-if="openedCast.has(c.cast)" class="detailrow">
                  <td colspan="8">
                    <p><b>capture bases</b> {{ basesText(c.captureBases) }}</p>
                    <p><b>engine bases</b> {{ basesText(c.engineBases) }}</p>
                    <p v-for="(n, ni) in c.notes" :key="ni" class="hint">{{ n }}</p>
                  </td>
                </tr>
              </template>
            </tbody>
          </table>
        </div>

        <h2 class="blocktitle">全部技能施放（OnUseSkill {{ report.uses.length }} 条）</h2>
        <div class="scroll">
          <table>
            <thead>
              <tr>
                <th class="r">cast_index</th>
                <th class="r">turn</th>
                <th>角色</th>
                <th>技能</th>
                <th class="r">slot</th>
                <th>category</th>
                <th class="r">该 cast 的伤害条数</th>
                <th class="r">该 cast 伤害合计</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="u in usePageRows" :key="u.i">
                <td class="r">{{ u.cast }}</td>
                <td class="r">{{ u.turn }}</td>
                <td>{{ ownerName(u.uid) }}</td>
                <td>{{ u.name || '—' }} <small class="dim">#{{ u.skillId }}</small></td>
                <td class="r">{{ u.slot }}</td>
                <td>{{ u.category }}</td>
                <td class="r">{{ castDamageByIndex[u.cast] ? castDamageByIndex[u.cast].count : 0 }}</td>
                <td class="r">{{ fmt(castDamageByIndex[u.cast] ? castDamageByIndex[u.cast].damage : 0, 1) }}</td>
              </tr>
            </tbody>
          </table>
        </div>
        <div class="pager">
          <button :disabled="usePage <= 1" @click="usePage -= 1">上一页</button>
          <span>第 {{ usePage }} / {{ usePages }} 页</span>
          <button :disabled="usePage >= usePages" @click="usePage += 1">下一页</button>
        </div>
      </div>

      <!-- ============================================================ 治疗护盾 -->
      <div v-else-if="tab === 'heal'" class="pane">
        <div class="quick small">
          <div class="q"><span>治疗量</span><b>{{ fmt(report.totals.heal, 0) }}</b><small>{{ report.totals.healCount }} 条</small></div>
          <div class="q"><span>过量治疗</span><b>{{ fmt(report.totals.overheal, 0) }}</b><small>overheal</small></div>
          <div class="q"><span>护盾获得</span><b>{{ fmt(report.totals.shieldGained, 0) }}</b><small>{{ report.totals.shieldCount }} 条</small></div>
        </div>

        <h2 class="blocktitle">治疗来源（按 skill_id 聚合）</h2>
        <div class="chips">
          <span v-for="h in healBySkill" :key="h.skillId" class="chip">
            {{ skillNameOf(h.skillId) }} · {{ fmt(h.amount, 0) }} <small>{{ h.count }} 条</small>
          </span>
        </div>

        <h2 class="blocktitle">治疗事件（{{ report.heals.length }} 条）</h2>
        <div class="scroll">
          <table>
            <thead>
              <tr>
                <th class="r">seq</th>
                <th class="r">cast</th>
                <th>目标</th>
                <th>来源</th>
                <th class="r">治疗量</th>
                <th class="r">HP before</th>
                <th class="r">HP after</th>
                <th class="r">过量</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="h in healPageRows" :key="h.i">
                <td class="r">{{ h.seq }}</td>
                <td class="r">{{ h.cast }}</td>
                <td>{{ h.team === 'Enemy' ? enemyName(h.uid) : entityName(h.uid) }} <small class="dim">{{ h.uid }}</small></td>
                <td>{{ h.skillId === null ? '—' : skillNameOf(h.skillId) }} <small class="dim">{{ h.skillId }}</small></td>
                <td class="r"><b>{{ fmt(h.amount, 1) }}</b></td>
                <td class="r">{{ fmt(h.hpBefore, 1) }}</td>
                <td class="r">{{ fmt(h.hpAfter, 1) }}</td>
                <td class="r">{{ fmt(h.overheal, 1) }}</td>
              </tr>
            </tbody>
          </table>
        </div>
        <div class="pager">
          <button :disabled="healPage <= 1" @click="healPage -= 1">上一页</button>
          <span>第 {{ healPage }} / {{ healPages }} 页</span>
          <button :disabled="healPage >= healPages" @click="healPage += 1">下一页</button>
        </div>

        <h2 class="blocktitle">护盾事件（{{ report.shields.length }} 条）</h2>
        <div class="scroll">
          <table>
            <thead>
              <tr>
                <th class="r">seq</th>
                <th class="r">cast</th>
                <th>目标</th>
                <th class="r">delta</th>
                <th class="r">before</th>
                <th class="r">after</th>
                <th class="r">max</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="s in shieldPageRows" :key="s.i">
                <td class="r">{{ s.seq }}</td>
                <td class="r">{{ s.cast }}</td>
                <td>{{ s.team === 'Enemy' ? enemyName(s.uid) : entityName(s.uid) }} <small class="dim">{{ s.uid }}</small></td>
                <td class="r">{{ fmt(s.delta, 1) }}</td>
                <td class="r">{{ fmt(s.before, 1) }}</td>
                <td class="r">{{ fmt(s.after, 1) }}</td>
                <td class="r">{{ fmt(s.max, 1) }}</td>
              </tr>
            </tbody>
          </table>
        </div>
        <div class="pager">
          <button :disabled="shieldPage <= 1" @click="shieldPage -= 1">上一页</button>
          <span>第 {{ shieldPage }} / {{ shieldPages }} 页</span>
          <button :disabled="shieldPage >= shieldPages" @click="shieldPage += 1">下一页</button>
        </div>
      </div>

      <!-- ============================================================ 状态与行动 -->
      <div v-else-if="tab === 'state'" class="pane">
        <div class="quick small">
          <div class="q"><span>状态变化</span><b>{{ fmt(report.totals.statChanges) }}</b><small>OnStatChange</small></div>
          <div class="q"><span>Modifier 变化</span><b>{{ fmt(report.totals.modifierCount) }}</b><small>OnModifierChange</small></div>
          <div class="q"><span>行动提前</span><b>{{ fmt(report.totals.advanceCount) }}</b><small>OnActionAdvance</small></div>
          <div class="q"><span>RNG</span><b>{{ fmt(report.totals.rngDraws) }}</b><small>draw · {{ fmt(report.totals.critRolls) }} crit roll · {{ report.totals.rngDecisions }} decision</small></div>
        </div>

        <h2 class="blocktitle">行动条变化（OnActionAdvance，{{ report.advances.length }} 条）</h2>
        <div class="scroll">
          <table>
            <thead>
              <tr>
                <th class="r">seq</th>
                <th class="r">cast</th>
                <th>目标</th>
                <th class="r">delta</th>
                <th class="r">before</th>
                <th class="r">after</th>
                <th class="r">reason</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="a in advPageRows" :key="a.i">
                <td class="r">{{ a.seq }}</td>
                <td class="r">{{ a.cast }}</td>
                <td>{{ a.team === 'Enemy' ? enemyName(a.uid) : entityName(a.uid) }} <small class="dim">{{ a.uid }}</small></td>
                <td class="r">{{ fmt(a.delta, 2) }}</td>
                <td class="r">{{ fmt(a.before, 2) }}</td>
                <td class="r">{{ fmt(a.after, 2) }}</td>
                <td class="r">{{ a.reason }}</td>
              </tr>
            </tbody>
          </table>
        </div>
        <div class="pager">
          <button :disabled="advPage <= 1" @click="advPage -= 1">上一页</button>
          <span>第 {{ advPage }} / {{ advPages }} 页</span>
          <button :disabled="advPage >= advPages" @click="advPage += 1">下一页</button>
        </div>

        <h2 class="blocktitle">Modifier 变化（{{ report.modifiers.length }} 条）</h2>
        <div class="scroll">
          <table>
            <thead>
              <tr>
                <th class="r">seq</th>
                <th class="r">cast</th>
                <th>动作</th>
                <th>名称</th>
                <th>目标</th>
                <th class="r">stacks</th>
                <th class="r">turns_left</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="m in modPageRows" :key="m.i">
                <td class="r">{{ m.seq }}</td>
                <td class="r">{{ m.cast }}</td>
                <td>{{ m.action }}</td>
                <td class="mono">{{ m.name }}</td>
                <td>{{ m.team === 'Enemy' ? enemyName(m.uid) : entityName(m.uid) }} <small class="dim">{{ m.uid }}</small></td>
                <td class="r">{{ m.stacks ?? '—' }}</td>
                <td class="r">{{ m.turnsLeft ?? '—' }}</td>
              </tr>
            </tbody>
          </table>
        </div>
        <div class="pager">
          <button :disabled="modPage <= 1" @click="modPage -= 1">上一页</button>
          <span>第 {{ modPage }} / {{ modPages }} 页</span>
          <button :disabled="modPage >= modPages" @click="modPage += 1">下一页</button>
        </div>
      </div>

      <!-- ============================================================ 原始事件 -->
      <div v-else-if="tab === 'raw'" class="pane">
        <p class="hint">
          原始录制是 gzip JSONL（{{ fmt(report.manifest.packet_count) }} 行）。选择事件类型后浏览器直接解压并按类型过滤；
          数量大的类型只保留前 {{ RAW_KEEP }} 条供预览，完整数据请下载原始文件。
        </p>
        <div class="rawtypes">
          <button
            v-for="[name, count] in rawTypes"
            :key="name"
            :class="{ on: raw.type === name }"
            @click="loadRaw(name)"
          >
            {{ name }} <small>{{ fmt(count) }}</small>
          </button>
        </div>

        <p v-if="raw.loading" class="hint">解压并过滤中…</p>
        <p v-else-if="raw.error" class="error">{{ raw.error }}</p>
        <template v-else-if="raw.type">
          <p class="hint">
            匹配 <b>{{ fmt(raw.total) }}</b> 条 · 展示前 {{ fmt(raw.kept) }} 条 · 第 {{ raw.page }} / {{ rawPages }} 页
          </p>
          <div class="scroll">
            <table>
              <thead>
                <tr>
                  <th class="r">seq</th>
                  <th class="r">t_ms</th>
                  <th>事件</th>
                  <th>摘要</th>
                </tr>
              </thead>
              <tbody>
                <template v-for="e in rawPageRows" :key="e.seq">
                  <tr>
                    <td class="r">{{ e.seq }}</td>
                    <td class="r">{{ fmt(e.t_ms, 2) }}</td>
                    <td class="mono">{{ e.name }}</td>
                    <td>{{ rawSummary(e) }}</td>
                  </tr>
                  <tr>
                    <td colspan="4">
                      <details>
                        <summary class="dim">查看 JSON</summary>
                        <pre class="rawjson">{{ JSON.stringify(e.payload, null, 1) }}</pre>
                      </details>
                    </td>
                  </tr>
                </template>
              </tbody>
            </table>
          </div>
          <div class="pager">
            <button :disabled="raw.page <= 1" @click="raw.page -= 1">上一页</button>
            <span>第 {{ raw.page }} / {{ rawPages }} 页</span>
            <button :disabled="raw.page >= rawPages" @click="raw.page += 1">下一页</button>
          </div>
        </template>
        <p v-else class="hint">点上面的类型开始读取。</p>
      </div>
    </template>
  </section>
</template>

<style scoped>
.report {
  display: grid;
  gap: 12px;
}
.rhead {
  display: flex;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
  background: var(--panel);
  border: 1px solid var(--line);
  border-radius: 10px;
  padding: 12px 16px;
}
.rtitle {
  flex: 1;
  display: flex;
  align-items: baseline;
  gap: 10px;
}
.rtitle h1 {
  margin: 0;
  font-size: 20px;
  letter-spacing: 0.06em;
}
.rid {
  color: var(--dim);
  font-family: ui-monospace, Consolas, monospace;
  font-size: 12px;
}
.dl {
  color: var(--ours);
  font-size: 12px;
}
.loading {
  padding: 30px 0;
  text-align: center;
}
.quick {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 10px;
}
.quick.small {
  grid-template-columns: repeat(auto-fit, minmax(150px, 1fr));
}
.q {
  background: var(--panel);
  border: 1px solid var(--line);
  border-radius: 10px;
  padding: 10px 14px;
  display: grid;
  gap: 2px;
}
.q span {
  color: var(--dim);
  font-size: 12px;
}
.q b {
  font-size: 20px;
  letter-spacing: 0.02em;
}
.q small {
  color: var(--dim);
  font-size: 11.5px;
}
.q.good b {
  color: var(--ours);
}
.tabs {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  background: var(--panel);
  border: 1px solid var(--line);
  border-radius: 10px;
  padding: 6px;
}
.tabs button.on {
  border-color: var(--ours);
  background: #24384a;
  color: #fff;
}
.pane {
  display: grid;
  gap: 12px;
}
.two {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(320px, 1fr));
  gap: 12px;
}
.card {
  background: var(--panel);
  border: 1px solid var(--line);
  border-radius: 10px;
  padding: 12px 16px;
}
.card.slim {
  padding: 8px 16px;
}
.card h2 {
  margin: 0 0 8px;
  font-size: 15px;
}
.kv {
  display: grid;
  grid-template-columns: max-content 1fr;
  gap: 2px 14px;
  font-size: 12.5px;
  margin: 0;
}
.kv dt {
  color: var(--dim);
  font-family: ui-monospace, Consolas, monospace;
  font-size: 11.5px;
}
.kv dd {
  margin: 0;
  word-break: break-all;
}
.verdict-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
  margin-bottom: 8px;
}
.verdict-grid > div {
  background: #171a1f;
  border: 1px solid var(--line);
  border-radius: 8px;
  padding: 8px 10px;
  display: grid;
}
.verdict-grid b {
  font-size: 18px;
  color: var(--ours);
}
.verdict-grid span {
  color: var(--dim);
  font-size: 11.5px;
}
.blocktitle {
  margin: 8px 0 0;
  font-size: 15px;
  border-left: 3px solid var(--ours);
  padding-left: 8px;
}
.team {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(230px, 1fr));
  gap: 10px;
}
.member {
  background: var(--panel);
  border: 1px solid var(--line);
  border-radius: 10px;
  padding: 10px 14px;
}
.member h3 {
  margin: 0 0 4px;
  font-size: 15px;
}
.member h3 small {
  color: var(--dim);
  font-weight: 400;
}
.member .meta {
  margin: 2px 0;
  font-size: 12.5px;
}
.member .meta.small,
.member small {
  color: var(--dim);
  font-size: 11.5px;
}
.bars {
  display: grid;
  gap: 6px;
}
.barrow {
  display: grid;
  grid-template-columns: 110px 1fr 220px;
  gap: 10px;
  align-items: center;
  font-size: 12.5px;
}
.track {
  height: 8px;
  background: #171a1f;
  border-radius: 4px;
  overflow: hidden;
}
.track i {
  display: block;
  height: 100%;
  background: linear-gradient(90deg, #3a82a8, var(--ours));
}
.bnum {
  text-align: right;
}
.bnum small {
  color: var(--dim);
  display: block;
  font-size: 11px;
}
.chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 6px;
}
.chip {
  background: #22262d;
  border: 1px solid var(--line);
  border-radius: 999px;
  padding: 2px 10px;
  font-size: 12px;
}
.chip.alt {
  color: var(--dim);
}
.chip small {
  color: var(--dim);
}
.scroll {
  overflow: auto;
  max-height: 640px;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: var(--panel);
}
.turnscroll {
  max-height: 360px;
}
table {
  width: 100%;
  border-collapse: collapse;
  font-size: 12px;
}
th,
td {
  padding: 4px 8px;
  border-bottom: 1px solid #262b33;
  text-align: left;
  white-space: nowrap;
}
th {
  position: sticky;
  top: 0;
  background: #20242b;
  color: var(--dim);
  font-weight: 500;
  z-index: 1;
}
td.r,
th.r {
  text-align: right;
  font-variant-numeric: tabular-nums;
}
tr.row {
  cursor: pointer;
}
tr.row:hover td {
  background: #222732;
}
.detailrow td {
  white-space: normal;
  background: #171a1f;
  border-bottom: 1px solid var(--line);
}
.dgrid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(230px, 1fr));
  gap: 4px 14px;
  font-size: 12px;
}
.dgrid > div {
  display: flex;
  justify-content: space-between;
  gap: 10px;
  border-bottom: 1px dotted #2c313a;
  padding: 2px 0;
}
.dgrid span {
  color: var(--dim);
}
.tag {
  border: 1px solid var(--line);
  border-radius: 4px;
  padding: 0 5px;
  font-size: 11px;
}
.ty-Servant {
  border-color: #3d7a6a;
  color: #5fe0b0;
}
.ty-True {
  border-color: #7a6b3d;
  color: var(--warn);
}
.ty-Additional {
  border-color: #6b4a7a;
  color: #c77dff;
}
.ty-Basic {
  border-color: #3d5a7a;
  color: #6fc7ff;
}
.ty-Ultimate {
  border-color: #7a4a3d;
  color: #ff8b6a;
}
.verdict {
  font-size: 11.5px;
  border-radius: 4px;
  padding: 0 5px;
  border: 1px solid var(--line);
}
.verdict.ok {
  color: #72d6a8;
  border-color: #2f6a52;
}
.verdict.bad {
  color: var(--foe);
  border-color: #7a3434;
}
.dim {
  color: var(--dim);
}
.mono {
  font-family: ui-monospace, Consolas, monospace;
  font-size: 11.5px;
}
.filters {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  align-items: center;
  background: var(--panel);
  border: 1px solid var(--line);
  border-radius: 10px;
  padding: 8px 12px;
  font-size: 12.5px;
}
.filters label {
  display: flex;
  gap: 6px;
  align-items: center;
}
.filters select {
  background: #20242b;
  color: var(--text);
  border: 1px solid var(--line);
  border-radius: 5px;
  padding: 3px 6px;
}
.pager {
  display: flex;
  gap: 10px;
  align-items: center;
  justify-content: center;
  font-size: 12.5px;
}
.rawtypes {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.rawtypes button small {
  color: var(--dim);
  margin-left: 4px;
}
.rawtypes button.on {
  border-color: var(--ours);
  background: #24384a;
}
.rawjson {
  max-height: 300px;
  overflow: auto;
  background: #121419;
  border: 1px solid var(--line);
  border-radius: 6px;
  padding: 8px 10px;
  font-size: 11px;
  white-space: pre-wrap;
  word-break: break-all;
}
details summary {
  cursor: pointer;
  font-size: 11.5px;
}
</style>

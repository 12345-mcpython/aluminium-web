<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import {
  snap,
  busy,
  auto,
  phase,
  advance,
  forget,
  filter,
  ultra,
  order,
  toggleAuto,
  closeBattle,
  startBattle,
  memberName
} from '../composables/useSession'
import { useBattleFx } from '../composables/useBattleFx'
import { useEndgame } from '../composables/useEndgame'
import { useGear } from '../composables/useGear'
import { useLibrary } from '../composables/useLibrary'
import { keyOf, labelsByName } from '../utils/format'
import AxisBar from './AxisBar.vue'
import CommandPanel from './CommandPanel.vue'
import LogPanel from './LogPanel.vue'
import StrikeLayer from './StrikeLayer.vue'
import UnitCard from './UnitCard.vue'
import UnitSheet from './UnitSheet.vue'

const { epoch, losing, losingT, shaking, acting, strikes, quake, roundBanner, floatsFor } = useBattleFx()
const { currentStageLabel } = useEndgame()
// The standby screen names the light cones and the relic sets, which only the catalog knows; the pieces
// themselves are the library's.
const { loadCatalog, weaponNameOf, setName } = useGear()
const { wornPieces } = useLibrary()

const chosenSlot = ref('')
const panelKey = ref('')
const stageEl = ref(null)

const skills = computed(() => (snap.value ? snap.value.skills : []))
const chosenSkill = computed(() => skills.value.find((s) => s.slot === chosenSlot.value) || null)
const chosenElement = computed(() => (chosenSkill.value ? chosenSkill.value.element : ''))
const nextActor = computed(() => (snap.value ? snap.value.nextActor : ''))

// The label of whoever the engine named, for the rows that carry only the English one.
const labelByName = computed(() =>
  snap.value
    ? labelsByName([...snap.value.party, ...snap.value.summons, ...snap.value.enemies])
    : new Map()
)
const labelOf = (name) => labelByName.value.get(name) || name

// Our own turn has to be ordered before it can be taken: an inserted ultimate is not a turn.
const needsOrder = computed(() => Boolean(snap.value && snap.value.awaitingOrders && !snap.value.hasOrders))

const verdict = computed(() => {
  if (!snap.value) return ''
  if (snap.value.status === 'WIN') return '我方胜利'
  if (snap.value.status === 'LOSE') return '我方失败'
  return ''
})

watch(skills, (list) => {
  if (!list.some((s) => s.slot === chosenSlot.value)) {
    chosenSlot.value = ''
  }
})

// ------------------------------------------------------------------ orders

const targetableIds = computed(() =>
  new Set(chosenSkill.value ? chosenSkill.value.targets.map((t) => t.id) : [])
)

function isTargetable(unit) {
  return targetableIds.value.has(keyOf(unit))
}

function toggleSkill(slot) {
  chosenSlot.value = chosenSlot.value === slot ? '' : slot
}

function pickUnit(unit) {
  if (!isTargetable(unit)) return
  const slot = chosenSlot.value
  chosenSlot.value = ''
  order(slot, keyOf(unit))
}

// ------------------------------------------------------------------- panel

// The unit whose attribute panel is open, kept as a key so the panel follows the battle as it goes on.
const panel = computed(() => {
  if (!snap.value || !panelKey.value) return null
  const all = [...snap.value.party, ...snap.value.summons, ...snap.value.enemies]
  return all.find((u) => keyOf(u) === panelKey.value) || null
})

const openPanel = (unit) => {
  panelKey.value = keyOf(unit)
}

// A fight that is destroyed takes its open panel with it.
watch(epoch, () => {
  panelKey.value = ''
  chosenSlot.value = ''
})

onMounted(() => {
  loadCatalog()
})

const pips = computed(() => {
  if (!snap.value) return []
  const out = []
  for (let i = 0; i < snap.value.maxSkillPoints; i += 1) {
    out.push(i < snap.value.skillPoints)
  }
  return out
})
</script>

<template>
  <Transition name="view" mode="out-in">
    <!-- Nothing is built until the fight starts: this is the party and the settings it would start with. -->
    <main v-if="phase === 'ARMED'" key="standby" class="page narrow standby">
      <header class="panel hero">
        <h1 class="title">aluminium <small>战斗已打开，尚未开始</small></h1>
        <p class="hint">按「开始」后才会真正构建战场。</p>
        <div class="row">
          <span class="pill ours">入场 {{ memberName(snap.entrant) }} · {{ snap.entryMethod === 'MAP_ATTACK' ? '地图普攻' : '秘技' }}</span>
          <span v-if="snap.stageId != null" class="pill">关卡 {{ currentStageLabel }}</span>
          <span v-else class="pill">敌人等级 {{ snap.enemyLevel }}</span>
          <span v-if="snap.roundLimit != null" class="pill warn">轮次上限 {{ snap.roundLimit }}</span>
        </div>
      </header>

      <ul class="standby-members">
        <li v-for="(m, i) in snap.loadouts || []" :key="m.id" :style="{ '--i': i }">
          <b>{{ memberName(m.id) }}</b>
          <span class="tag">#{{ m.id }}</span>
          <span class="pill">等级 {{ m.level }}</span>
          <span v-if="m.eidolonRank" class="pill">星魂 {{ m.eidolonRank }}</span>
          <span class="pill">{{ m.weaponId ? weaponNameOf(m.weaponId) : '不装备光锥' }}</span>
          <span class="pill">遗器 {{ wornPieces(m.id).length }} 件</span>
          <p v-if="wornPieces(m.id).length" class="hint">
            {{ wornPieces(m.id).map((r) => setName(r.setId)).join(' · ') }}
          </p>
          <span
            v-if="(snap.techniques || []).some((t) => t.characterId === m.id && t.on)"
            class="tag ours"
          >
            秘技
          </span>
          <span v-if="snap.entrant === m.id" class="tag warn">入场者</span>
        </li>
      </ul>

      <div class="row">
        <button class="btn primary lg" :disabled="busy" @click="startBattle">开始</button>
        <button class="btn ghost lg" :disabled="busy" @click="closeBattle">关闭战斗</button>
      </div>
    </main>

    <main v-else key="fight" class="page battle">
      <header class="panel topbar">
        <h1 class="title">aluminium</h1>
        <div class="stats">
          <span class="pill">第 {{ snap.round }} 轮</span>
          <span v-if="snap.stageId != null" class="pill stage-name" :title="currentStageLabel">
            {{ currentStageLabel }}
          </span>
          <span v-if="snap.waveCount > 1" class="pill">波次 {{ snap.wave }}/{{ snap.waveCount }}</span>
          <span v-if="snap.roundLimit != null" class="pill warn">
            剩余轮次 {{ snap.roundsLeft }}/{{ snap.roundLimit }}
          </span>
          <span class="pill">已行动 {{ snap.turnsTaken }}</span>
          <span class="pill ours">
            战技点
            <i class="pips">
              <i v-for="(on, i) in pips" :key="i" :class="{ on }"></i>
            </i>
          </span>
          <span v-if="nextActor" class="pill warn">下一位 {{ labelOf(nextActor) }}</span>
        </div>
        <div class="actions">
          <button class="btn primary" :disabled="busy || snap.over || needsOrder" @click="advance()">
            推进一回合
          </button>
          <button class="btn" :disabled="snap.over" @click="toggleAuto">
            {{ auto ? '停止自动' : '自动打完' }}
          </button>
          <button class="btn danger" :disabled="busy" @click="closeBattle">关闭战斗</button>
        </div>
      </header>

      <div v-if="snap.notice || snap.over" class="notes">
        <p v-if="snap.notice" class="notice">{{ snap.notice }}</p>
        <p v-if="snap.over" class="hint">战斗已结束，稍后自动销毁并回到主界面。</p>
      </div>

      <div class="battle-grid">
        <AxisBar class="axis-area" />

        <div ref="stageEl" class="field-area" :key="'field' + epoch">
          <section class="panel stage foes-side" :class="{ quake }">
            <h2 class="section-title">敌方</h2>
            <TransitionGroup name="cards" tag="div" class="foes">
              <UnitCard
                v-for="(u, i) in snap.enemies"
                :key="keyOf(u)"
                :unit="u"
                variant="foe"
                :index="i"
                :now="u.name === nextActor"
                :targetable="isTargetable(u)"
                :dimmed="Boolean(chosenSkill) && !isTargetable(u)"
                :shaking="Boolean(shaking[keyOf(u)])"
                :acting="Boolean(acting[keyOf(u)])"
                :losing="Boolean(losing[keyOf(u)])"
                :losing-t="Boolean(losingT[keyOf(u)])"
                :chosen-element="chosenElement"
                :floats="floatsFor(u)"
                :busy="busy"
                @pick="pickUnit"
                @open="openPanel"
              />
            </TransitionGroup>
            <p v-if="!snap.enemies.length" class="empty">场上没有敌人。</p>
          </section>

          <section class="panel stage allies-side">
            <h2 class="section-title">我方</h2>
            <TransitionGroup name="cards" tag="div" class="allies">
              <UnitCard
                v-for="(u, i) in snap.party"
                :key="keyOf(u)"
                :unit="u"
                variant="ally"
                :index="i"
                :now="u.name === nextActor"
                :targetable="isTargetable(u)"
                :dimmed="Boolean(chosenSkill) && !isTargetable(u)"
                :shaking="Boolean(shaking[keyOf(u)])"
                :acting="Boolean(acting[keyOf(u)])"
                :losing="Boolean(losing[keyOf(u)])"
                :losing-t="Boolean(losingT[keyOf(u)])"
                :chosen-element="chosenElement"
                :floats="floatsFor(u)"
                :busy="busy"
                @pick="pickUnit"
                @open="openPanel"
                @ultra="ultra"
              />
            </TransitionGroup>

            <!-- What our side summoned. The block is absent for a party that summoned nothing, so a fight
                 without a memosprite is laid out exactly as it would be without it. -->
            <div v-if="snap.summons.length" class="summons">
              <h3 class="section-title">忆灵</h3>
              <TransitionGroup name="cards" tag="div" class="allies">
                <UnitCard
                  v-for="(u, i) in snap.summons"
                  :key="keyOf(u)"
                  :unit="u"
                  variant="summon"
                  :index="i"
                  :now="u.name === nextActor"
                  :targetable="isTargetable(u)"
                  :dimmed="Boolean(chosenSkill) && !isTargetable(u)"
                  :shaking="Boolean(shaking[keyOf(u)])"
                  :acting="Boolean(acting[keyOf(u)])"
                  :losing="Boolean(losing[keyOf(u)])"
                  :losing-t="Boolean(losingT[keyOf(u)])"
                  :chosen-element="chosenElement"
                  :floats="floatsFor(u)"
                  :busy="busy"
                  @pick="pickUnit"
                  @open="openPanel"
                  @ultra="ultra"
                />
              </TransitionGroup>
            </div>
          </section>
        </div>

        <aside class="side-area">
          <CommandPanel
            :skills="skills"
            :chosen-slot="chosenSlot"
            :awaiting-orders="snap.awaitingOrders"
            :has-orders="snap.hasOrders"
            :needs-order="needsOrder"
            :chosen-element="chosenElement"
            :busy="busy"
            @toggle="toggleSkill"
            @forget="forget"
          />
        </aside>

        <LogPanel
          class="log-area"
          :log="snap.log"
          :opening="snap.opening"
          :trimmed="snap.trimmed"
          :filter="snap.filter"
          @filter="filter"
        />
      </div>

      <StrikeLayer :strikes="strikes" :root="stageEl" />

      <Transition name="fade">
        <div v-if="roundBanner" :key="roundBanner" class="round-banner">
          <i class="line"></i>
          <span>第 {{ roundBanner }} 轮</span>
          <i class="line"></i>
        </div>
      </Transition>

      <div v-if="verdict" class="verdict-overlay" :class="snap.status.toLowerCase()">
        <i class="rays"></i>
        <span class="verdict-text">{{ verdict }}</span>
      </div>

      <Transition name="modal">
        <UnitSheet v-if="panel" :unit="panel" @close="panelKey = ''" />
      </Transition>
    </main>
  </Transition>
</template>

<style scoped>
.topbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px 14px;
}

/* The stage's full name is the one long pill: it gives way with an ellipsis instead of pushing the
   buttons onto a second line, and the pills only wrap among themselves once nothing else fits. */
.stats {
  display: flex;
  flex: 1 1 320px;
  flex-wrap: wrap;
  gap: 8px;
  min-width: 0;
}

.stage-name {
  flex: 0 1 auto;
  min-width: 0;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
}

.pips {
  display: inline-flex;
  gap: 3px;
}

.pips i {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  border: 1px solid var(--ours);
  transition:
    background var(--t-2) ease,
    transform var(--t-2) var(--ease-spring);
}

.pips i.on {
  background: var(--ours);
  box-shadow: 0 0 8px var(--ours);
  transform: scale(1.15);
}

.actions {
  display: flex;
  flex: none;
  flex-wrap: wrap;
  gap: 8px;
}

.notes {
  display: grid;
  gap: 4px;
}

/* ------------------------------------------------------------------ grid */

.battle-grid {
  display: grid;
  gap: clamp(10px, 1.4vw, 16px);
  grid-template-columns: minmax(0, 1fr) minmax(300px, 380px);
  grid-template-areas:
    'axis axis'
    'field side'
    'log side';
  align-items: start;
}

.axis-area {
  grid-area: axis;
}

.field-area {
  grid-area: field;
  display: grid;
  gap: clamp(10px, 1.4vw, 16px);
  min-width: 0;
}

.side-area {
  grid-area: side;
  position: sticky;
  top: var(--gutter);
  min-width: 0;
}

.log-area {
  grid-area: log;
}

/* --------------------------------------------------------------- the field */

.stage {
  display: grid;
  gap: 10px;
  min-height: 160px;
  background:
    radial-gradient(ellipse at 50% 0%, rgba(255, 107, 107, 0.1), transparent 62%),
    radial-gradient(ellipse at 50% 100%, rgba(0, 0, 0, 0.45), transparent 70%),
    linear-gradient(180deg, var(--panel-2), var(--panel));
}

.allies-side {
  background:
    radial-gradient(ellipse at 50% 0%, rgba(86, 200, 245, 0.1), transparent 62%),
    radial-gradient(ellipse at 50% 100%, rgba(0, 0, 0, 0.45), transparent 70%),
    linear-gradient(180deg, var(--panel-2), var(--panel));
}

.stage.quake {
  animation: quake 420ms cubic-bezier(0.36, 0.07, 0.19, 0.97) both;
}

.foes {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(270px, 1fr));
  gap: 12px;
}

.allies {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(250px, 1fr));
  gap: 12px;
}

.summons {
  display: grid;
  gap: 10px;
  padding-top: 10px;
  border-top: 1px dashed var(--line);
}

/* ---------------------------------------------------------------- banners */

.round-banner {
  position: fixed;
  top: 40%;
  left: 50%;
  z-index: 45;
  display: flex;
  align-items: center;
  gap: 18px;
  font-size: clamp(26px, 5vw, 46px);
  font-weight: 800;
  color: #fff;
  text-shadow: 0 4px 30px rgba(0, 0, 0, 0.9);
  pointer-events: none;
  transform: translate(-50%, -50%);
  animation: banner 1600ms var(--ease-out) both;
}

.round-banner .line {
  width: clamp(40px, 12vw, 140px);
  height: 2px;
  background: linear-gradient(90deg, transparent, var(--warn));
  animation: bannerLine 1600ms var(--ease-out) both;
}

.round-banner .line:last-child {
  background: linear-gradient(270deg, transparent, var(--warn));
}

.verdict-overlay {
  position: fixed;
  inset: 0;
  z-index: 50;
  display: grid;
  place-items: center;
  overflow: hidden;
  pointer-events: none;
}

.rays {
  position: absolute;
  top: 50%;
  left: 50%;
  width: 220vmax;
  height: 220vmax;
  background: repeating-conic-gradient(
    from 0deg,
    rgba(255, 212, 121, 0.16) 0deg 6deg,
    transparent 6deg 18deg
  );
  mask-image: radial-gradient(circle, #000 0%, transparent 62%);
  -webkit-mask-image: radial-gradient(circle, #000 0%, transparent 62%);
  animation: rays 40s linear infinite;
}

.verdict-overlay.lose .rays {
  background: repeating-conic-gradient(
    from 0deg,
    rgba(255, 107, 107, 0.14) 0deg 6deg,
    transparent 6deg 18deg
  );
}

.verdict-text {
  position: absolute;
  top: 50%;
  left: 50%;
  font-size: clamp(34px, 8vw, 84px);
  font-weight: 900;
  letter-spacing: 0.2em;
  color: #fff;
  text-shadow:
    0 0 40px rgba(255, 212, 121, 0.7),
    0 6px 40px rgba(0, 0, 0, 0.9);
  white-space: nowrap;
  animation: verdictIn 620ms var(--ease-out) both;
}

.verdict-overlay.lose .verdict-text {
  text-shadow:
    0 0 40px rgba(255, 107, 107, 0.7),
    0 6px 40px rgba(0, 0, 0, 0.9);
}

/* --------------------------------------------------------------- standby */

.hero {
  display: grid;
  gap: 10px;
}

.standby-members {
  display: grid;
  gap: 8px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.standby-members li {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  padding: 10px 14px;
  border: 1px solid var(--line);
  border-radius: var(--r);
  background: linear-gradient(180deg, var(--panel-2), var(--panel));
  animation: rise 460ms var(--ease-out) both;
  animation-delay: calc(var(--i, 0) * 70ms);
}

/* -------------------------------------------------------------- one column */

@media (max-width: 1080px) {
  .battle-grid {
    grid-template-columns: minmax(0, 1fr);
    grid-template-areas:
      'axis'
      'field'
      'log';
  }

  /* The command dock stays under the thumb: it floats over the field instead of scrolling away. */
  .side-area {
    position: fixed;
    inset: auto 0 0 0;
    z-index: 30;
  }

  .side-area :deep(.command) {
    border-radius: var(--r-lg) var(--r-lg) 0 0;
    background: rgba(20, 24, 33, 0.95);
    backdrop-filter: blur(10px);
    -webkit-backdrop-filter: blur(10px);
    box-shadow: 0 -10px 30px rgba(0, 0, 0, 0.5);
    padding-bottom: calc(12px + var(--safe-bottom));
  }

  .battle {
    padding-bottom: calc(190px + var(--safe-bottom));
  }
}

@media (max-width: 560px) {
  .actions {
    width: 100%;
  }

  .actions .btn {
    flex: 1 1 auto;
  }

  .foes,
  .allies {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>

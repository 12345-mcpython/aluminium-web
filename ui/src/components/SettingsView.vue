<script setup>
import { computed } from 'vue'
import {
  snap,
  busy,
  partyMembers,
  applyEnemyLevel,
  toggleTechnique,
  toggleExRank,
  applyEidolon,
  applyEntrant,
  applyEntryMethod
} from '../composables/useSession'
import { useNav } from '../composables/useNav'
import { useEndgame } from '../composables/useEndgame'
import { whoLabel } from '../utils/format'

const { go } = useNav()
const {
  picker,
  modes,
  pickedMode,
  pickerSeasons,
  pickerEntries,
  pickerNodes,
  pickedRounds,
  pickedEffects,
  currentStageLabel,
  chooseMode,
  chooseStarward,
  chooseSeason,
  chooseEntry,
  commitStage,
  useDemoStage
} = useEndgame()

const enemyLevels = computed(() => (snap.value ? snap.value.enemyLevels : []))
const exRanks = computed(() => (snap.value ? snap.value.exRanks || [] : []))

const eidolonOf = (id) => {
  const member = (snap.value ? snap.value.loadouts || [] : []).find((one) => one.id === id)
  return member ? Number(member.eidolonRank) || 0 : 0
}

const entrantTechniqueOn = computed(() =>
  (snap.value ? snap.value.techniques : []).some(
    (t) => t.characterId === snap.value?.entrant && t.on
  )
)
</script>

<template>
  <main class="page narrow settings">
    <header class="panel head">
      <h1 class="title">设定 <small>全部在开始战斗时生效</small></h1>
      <button class="btn ghost" @click="go('menu')">返回主界面</button>
    </header>

    <section class="panel stack">
      <h2 class="section-title">关卡</h2>
      <div class="row">
        <button
          v-for="m in modes"
          :key="m.id"
          class="btn"
          :class="{ chosen: pickedMode && pickedMode.id === m.id }"
          :disabled="busy"
          @click="chooseMode(m.id)"
        >
          {{ m.name }}
        </button>
      </div>

      <div v-if="pickedMode && pickedMode.starward" class="row">
        <label class="check">
          <input
            type="radio"
            name="starward"
            :checked="!picker.starward"
            :disabled="busy"
            @change="chooseStarward(false)"
          />
          常规模式
        </label>
        <label class="check">
          <input
            type="radio"
            name="starward"
            :checked="picker.starward"
            :disabled="busy"
            @change="chooseStarward(true)"
          />
          星启模式
        </label>
      </div>

      <div class="row">
        <label class="field">
          期数
          <select v-model.number="picker.seasonId" :disabled="busy" @change="chooseSeason">
            <option v-for="s in pickerSeasons" :key="s.id" :value="s.id">第 {{ s.id }} 期</option>
          </select>
        </label>
        <label class="field">
          关卡
          <select v-model.number="picker.entryId" :disabled="busy" @change="chooseEntry">
            <option v-for="e in pickerEntries" :key="e.id" :value="e.id">{{ e.name }}</option>
          </select>
        </label>
        <label v-if="pickerNodes.length > 1" class="field">
          节点
          <select v-model.number="picker.nodeIndex" :disabled="busy" @change="commitStage">
            <option v-for="(stage, i) in pickerNodes" :key="stage" :value="i">节点 {{ i + 1 }}</option>
          </select>
        </label>
      </div>

      <p class="hint">
        当前：{{ currentStageLabel }}。常规与星启随时可切换，不需要先通关；星启只出现在带星启变体的关卡上。
      </p>
      <p v-if="pickedRounds != null" class="hint">轮次上限：{{ pickedRounds }} 轮，超过后判负。</p>

      <ul v-if="pickedEffects.length" class="effects">
        <li v-for="b in pickedEffects" :key="b.key">
          <b>{{ b.name || b.key }}</b>
          <span v-if="b.modelled" class="tag ours">已接入</span>
          <small>{{ b.desc }}</small>
        </li>
      </ul>
      <small v-if="pickedEffects.length" class="hint">
        以上关卡效果来自游戏数据。「已接入」的效果由引擎按规则结算；其余仅作展示，实际结算尚未接入。轮次上限已生效。
      </small>

      <div class="row">
        <button class="btn" :disabled="busy || !snap.stageId" @click="useDemoStage">使用演示关卡</button>
      </div>
      <small class="hint">开始战斗时生效。选定关卡后，敌人的等级、波次与每波编成都由该关卡决定。</small>
    </section>

    <section class="panel stack">
      <h2 class="section-title">敌人等级</h2>
      <label class="field">
        <select :value="snap.enemyLevel" :disabled="busy" @change="applyEnemyLevel($event.target.value)">
          <option v-for="lv in enemyLevels" :key="lv" :value="lv">{{ lv }}</option>
        </select>
      </label>
      <small class="hint">开始战斗时生效。只在演示关卡中使用；选定关卡后由关卡决定敌人等级。</small>
    </section>

    <section class="panel stack">
      <h2 class="section-title">秘技开关</h2>
      <div class="row">
        <label v-for="t in snap.techniques" :key="t.characterId" class="check">
          <input
            type="checkbox"
            :checked="t.on"
            :disabled="busy"
            @change="toggleTechnique(t.characterId)"
          />
          {{ whoLabel(t) }}
        </label>
      </div>
      <small class="hint">开始战斗时生效。</small>
    </section>

    <section class="panel stack">
      <h2 class="section-title">星魂</h2>
      <div class="row">
        <label v-for="m in partyMembers" :key="m.id" class="field">
          {{ m.name }}
          <select :value="eidolonOf(m.id)" :disabled="busy" @change="applyEidolon(m.id, $event.target.value)">
            <option v-for="n in 7" :key="n" :value="n - 1">
              {{ n === 1 ? '未激活' : '星魂 ' + (n - 1) }}
            </option>
          </select>
        </label>
      </div>
      <small class="hint">普通星魂 0–6 魂，逐级生效；与奇缘星魂独立，开始战斗时生效。</small>
    </section>

    <section v-if="exRanks.length" class="panel stack">
      <h2 class="section-title">奇缘星魂</h2>
      <div class="row">
        <label v-for="e in exRanks" :key="e.characterId" class="check" :title="e.rankDesc">
          <input
            type="checkbox"
            :checked="e.on"
            :disabled="busy"
            @change="toggleExRank(e.characterId, $event.target.checked)"
          />
          {{ whoLabel(e) }} · {{ e.rankName }}
        </label>
      </div>
      <small class="hint">奇缘星魂独立于普通星魂，开始战斗时生效。</small>
    </section>

    <section class="panel stack">
      <h2 class="section-title">入场者与入场方式</h2>
      <div class="row">
        <label class="field">
          入场者
          <select :value="snap.entrant" :disabled="busy" @change="applyEntrant($event.target.value)">
            <option
              v-for="t in snap.techniques"
              :key="t.characterId"
              :value="t.characterId"
              :disabled="snap.entryMethod === 'TECHNIQUE' && !t.on"
            >
              {{ whoLabel(t) }}
            </option>
          </select>
        </label>
        <label class="field">
          入场方式
          <select :value="snap.entryMethod" :disabled="busy" @change="applyEntryMethod($event.target.value)">
            <option value="TECHNIQUE" :disabled="!entrantTechniqueOn">秘技</option>
            <option value="MAP_ATTACK">地图普攻</option>
          </select>
        </label>
      </div>
      <small class="hint">
        入场者是开战时实际行动的队友，可以与施放秘技的角色不同；开始战斗时生效。地图普攻入场会削减敌人的对应韧性。
      </small>
    </section>

    <div class="row">
      <button class="btn ghost" @click="go('menu')">返回主界面</button>
    </div>
  </main>
</template>

<style scoped>
.head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.effects {
  display: grid;
  gap: 6px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.effects li {
  display: grid;
  gap: 2px;
  padding: 8px 12px;
  border-left: 3px solid var(--warn);
  border-radius: 0 var(--r-sm) var(--r-sm) 0;
  background: rgba(245, 185, 66, 0.07);
}

.effects b {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.effects small {
  color: var(--dim);
  font-size: 12px;
}
</style>

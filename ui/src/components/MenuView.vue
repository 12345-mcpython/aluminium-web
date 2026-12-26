<script setup>
import { ref } from 'vue'
import { snap, busy, phase, locked, techniques, maxMembers, openBattle } from '../composables/useSession'
import { useNav } from '../composables/useNav'
import { useEndgame } from '../composables/useEndgame'
import { useGear } from '../composables/useGear'
import { useLibrary } from '../composables/useLibrary'
import { useSkills } from '../composables/useSkills'
import { whoLabel } from '../utils/format'
import PartySheet from './PartySheet.vue'
import ArchiveImport from './ArchiveImport.vue'

const { go } = useNav()
const { currentStageLabel } = useEndgame()
const { openWeapon, openRelic } = useGear()
const { openLibrary } = useLibrary()
const { openSkills } = useSkills()

const showPicker = ref(false)
const showAccount = ref(false)
const note = ref('')
</script>

<template>
  <main class="page narrow menu">
    <section class="panel hero">
      <h1 class="title">aluminium <small>本地战斗模拟：打一局，也看一局。</small></h1>
      <div class="row">
        <span class="hint">当前队伍</span>
        <span v-for="t in techniques" :key="t.characterId" class="pill ours">
          {{ whoLabel(t) }} #{{ t.characterId }}
        </span>
        <span v-if="snap.stageId != null" class="pill">关卡 {{ currentStageLabel }}</span>
        <span v-else class="pill">敌人等级 {{ snap.enemyLevel }}</span>
        <span class="pill">最多 {{ maxMembers }} 人</span>
      </div>
    </section>

    <nav class="tiles">
      <button class="tile primary" :disabled="busy || phase !== 'IDLE'" @click="openBattle">
        <b>打开战斗</b>
        <small>开一局新的；队伍与设定沿用上一局</small>
      </button>
      <button class="tile" :disabled="locked" @click="showPicker = true">
        <b>编队</b>
        <small>选出下一局的队伍与秘技；新建与删除角色副本</small>
      </button>
      <button class="tile" :disabled="locked" @click="go('settings')">
        <b>设定</b>
        <small>关卡、敌人等级、星魂与入场方式</small>
      </button>
      <button class="tile" :disabled="locked" @click="openWeapon">
        <b>光锥</b>
        <small>给每位队员换上光锥</small>
      </button>
      <button class="tile" :disabled="locked" @click="openRelic">
        <b>遗器</b>
        <small>六个部位与套装效果</small>
      </button>
      <button class="tile" :disabled="locked" @click="openLibrary">
        <b>遗器背包</b>
        <small>保存、修改、装备与卸下</small>
      </button>
      <button class="tile" :disabled="locked" @click="openSkills">
        <b>技能</b>
        <small>技能等级与数据行</small>
      </button>
      <button class="tile" @click="go('report')">
        <b>战报</b>
        <small>一次录制的伤害与复现对照</small>
      </button>
      <button class="tile" :disabled="locked" @click="showAccount = true">
        <b>导入账号</b>
        <small>从归档导入角色、光锥与遗器</small>
      </button>
    </nav>

    <p v-if="note" class="hint">{{ note }}</p>

    <p class="hint">
      打开战斗后按「开始」才真正进行；关闭战斗或战斗结束会直接销毁它，队伍与设定留作下一局。
    </p>

    <Transition name="modal">
      <ArchiveImport
        v-if="showAccount"
        kind="account"
        @close="showAccount = false"
        @done="note = $event"
      />
    </Transition>

    <Transition name="modal">
      <PartySheet v-if="showPicker" @close="showPicker = false" />
    </Transition>
  </main>
</template>

<style scoped>
.hero {
  display: grid;
  gap: 12px;
  padding: clamp(18px, 3vw, 30px);
  background:
    radial-gradient(ellipse at 0% 0%, rgba(86, 200, 245, 0.16), transparent 60%),
    linear-gradient(180deg, var(--panel-2), var(--panel));
}

.tiles {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(210px, 1fr));
  gap: 10px;
}

.tile {
  display: grid;
  gap: 4px;
  align-content: start;
  padding: 14px 16px;
  border: 1px solid var(--line);
  border-radius: var(--r);
  background: linear-gradient(180deg, var(--panel-2), var(--panel));
  text-align: left;
  cursor: pointer;
  animation: rise 460ms var(--ease-out) both;
  transition:
    transform var(--t-2) var(--ease-out),
    border-color var(--t-2) ease,
    box-shadow var(--t-2) ease,
    background var(--t-2) ease;
}

.tiles .tile:nth-child(1) { animation-delay: 0ms; }
.tiles .tile:nth-child(2) { animation-delay: 40ms; }
.tiles .tile:nth-child(3) { animation-delay: 80ms; }
.tiles .tile:nth-child(4) { animation-delay: 120ms; }
.tiles .tile:nth-child(5) { animation-delay: 160ms; }
.tiles .tile:nth-child(6) { animation-delay: 200ms; }
.tiles .tile:nth-child(7) { animation-delay: 240ms; }
.tiles .tile:nth-child(8) { animation-delay: 280ms; }
.tiles .tile:nth-child(9) { animation-delay: 320ms; }

.tile b {
  font-size: 15px;
  letter-spacing: 0.06em;
}

.tile small {
  color: var(--dim);
  font-size: 12px;
  line-height: 1.45;
}

.tile:hover:not(:disabled) {
  border-color: var(--ours);
  box-shadow:
    0 0 0 1px rgba(86, 200, 245, 0.25),
    0 12px 26px rgba(0, 0, 0, 0.45);
  transform: translateY(-3px);
}

.tile:active:not(:disabled) {
  transform: translateY(0) scale(0.99);
}

.tile:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.tile.primary {
  border-color: rgba(86, 200, 245, 0.55);
  background:
    radial-gradient(ellipse at 100% 0%, rgba(86, 200, 245, 0.22), transparent 60%),
    linear-gradient(180deg, #1b3547, #142532);
}

@media (max-width: 560px) {
  .tiles {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>

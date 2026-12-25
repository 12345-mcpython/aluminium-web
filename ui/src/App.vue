<script setup>
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { snap, error, phase, auto, boot, reboot, shutdown } from './composables/useSession'
import { useNav } from './composables/useNav'
import { useBattleFx } from './composables/useBattleFx'
import { useEndgame } from './composables/useEndgame'
import { useSkills } from './composables/useSkills'
import BattleView from './components/BattleView.vue'
import GearView from './components/GearView.vue'
import LibraryView from './components/LibraryView.vue'
import MenuView from './components/MenuView.vue'
import ReportView from './components/ReportView.vue'
import SettingsView from './components/SettingsView.vue'
import SkillsView from './components/SkillsView.vue'

const { view } = useNav()
const { startEpoch } = useBattleFx()
const { initPicker } = useEndgame()
const { stop: stopSkillPreview } = useSkills()

const SCREENS = {
  menu: MenuView,
  settings: SettingsView,
  weapon: GearView,
  relic: GearView,
  library: LibraryView,
  skills: SkillsView,
  report: ReportView,
  battle: BattleView
}

const current = computed(() => SCREENS[view.value] || MenuView)

// The server owns the battle's life, so the screen follows it: a battle that was started, closed or destroyed
// puts the screen where that battle is, and a page opened in the middle of one lands on it.
watch(phase, (now, before) => {
  if (now === 'IDLE') {
    view.value = 'menu'
    auto.value = false
  } else {
    view.value = 'battle'
  }
  if (now !== before && (now === 'IDLE' || now === 'RUNNING')) {
    startEpoch()
  }
})

// Leaving the skills screen drops the pending preview it may still be waiting for.
watch(view, (next) => {
  if (next !== 'skills') stopSkillPreview()
})

// ------------------------------------------------------------------ toasts

const toasts = ref([])
let toastId = 0

watch(error, (message) => {
  if (!message) return
  const id = ++toastId
  toasts.value.push({ id, message })
  setTimeout(() => {
    toasts.value = toasts.value.filter((t) => t.id !== id)
  }, 4600)
})

const dismiss = (id) => {
  toasts.value = toasts.value.filter((t) => t.id !== id)
}

onMounted(async () => {
  await boot()
  initPicker(snap.value ? snap.value.stageId : null)
  // A report link can name its screen: /?view=report opens the captured-battle page directly.
  const wanted = new URLSearchParams(location.search).get('view')
  if (wanted === 'report') {
    view.value = 'report'
  }
})

onUnmounted(() => {
  shutdown()
})
</script>

<template>
  <div class="app">
    <div class="ambient" aria-hidden="true"></div>

    <div v-if="!snap" class="boot">
      <div v-if="!error" class="spinner"></div>
      <p class="hint">{{ error ? '读取失败：' + error : '读取中…' }}</p>
      <button v-if="error" class="btn" @click="reboot">重试</button>
    </div>

    <Transition v-else name="view" mode="out-in">
      <component :is="current" :key="view" />
    </Transition>

    <div class="toasts" role="status" aria-live="polite">
      <TransitionGroup name="pop">
        <div v-for="t in toasts" :key="t.id" class="toast">
          <span>{{ t.message }}</span>
          <button class="toast-x" aria-label="关闭" @click="dismiss(t.id)">×</button>
        </div>
      </TransitionGroup>
    </div>
  </div>
</template>

<style scoped>
.boot {
  display: grid;
  place-items: center;
  gap: 12px;
  min-height: 100dvh;
  padding: 24px;
  text-align: center;
}

.toasts {
  position: fixed;
  top: calc(var(--gutter) + env(safe-area-inset-top, 0px));
  right: var(--gutter);
  z-index: 80;
  display: grid;
  gap: 8px;
  justify-items: end;
  max-width: min(420px, calc(100vw - 2 * var(--gutter)));
  pointer-events: none;
}

.toast {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 10px 12px;
  border: 1px solid rgba(255, 107, 107, 0.5);
  border-radius: var(--r-sm);
  background: rgba(38, 20, 22, 0.95);
  box-shadow: var(--shadow-2);
  color: #ffd3d1;
  font-size: 13px;
  pointer-events: auto;
}

.toast-x {
  flex: none;
  border: 0;
  background: transparent;
  color: inherit;
  font-size: 16px;
  line-height: 1;
  cursor: pointer;
  opacity: 0.7;
}

.toast-x:hover {
  opacity: 1;
}
</style>

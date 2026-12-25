<script setup>
import { elLabel, elStyle } from '../utils/format'

defineProps({
  skills: { type: Array, default: () => [] },
  chosenSlot: { type: String, default: '' },
  awaitingOrders: { type: Boolean, default: false },
  hasOrders: { type: Boolean, default: false },
  needsOrder: { type: Boolean, default: false },
  chosenElement: { type: String, default: '' },
  busy: { type: Boolean, default: false }
})

defineEmits(['toggle', 'forget'])
</script>

<template>
  <section class="panel command">
    <h2 class="section-title">指令</h2>

    <p v-if="!awaitingOrders" class="hint">现在不是我方回合。</p>

    <template v-else>
      <div class="skills">
        <button
          v-for="s in skills"
          :key="s.slot"
          class="btn skill"
          :class="{ chosen: s.slot === chosenSlot }"
          :disabled="!s.usable || busy"
          @click="$emit('toggle', s.slot)"
        >
          <span class="slot">{{ s.slot }}</span>
          <span v-if="s.element" class="el" :style="elStyle(s.element)">{{ elLabel(s.element) }}</span>
          <small v-if="!s.usable">{{ s.why }}</small>
        </button>
      </div>

      <p v-if="chosenSlot" class="hint pick">
        点场上高亮的单位卡片作为目标。
        <template v-if="chosenElement">带金圈的弱点就是这一击能削韧的属性。</template>
      </p>
      <p v-else-if="needsOrder" class="hint">先选技能，再点高亮的单位，然后才能推进。</p>
      <p v-else-if="hasOrders" class="hint">
        已下达指令。
        <button class="btn sm ghost" :disabled="busy" @click="$emit('forget')">撤销</button>
      </p>
    </template>
  </section>
</template>

<style scoped>
.command {
  display: grid;
  gap: 10px;
  align-content: start;
  min-width: 0;
}

.skills {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(120px, 1fr));
  gap: 8px;
}

.skill {
  flex-direction: column;
  gap: 4px;
  min-height: 52px;
  padding: 8px 10px;
  white-space: normal;
}

.slot {
  font-weight: 600;
}

.hint.pick {
  color: var(--ours);
}

/* On a phone the dock has to stay short: the skills sit in one scrollable row and the title goes. */
@media (max-width: 720px) {
  .command {
    gap: 8px;
  }

  .section-title {
    display: none;
  }

  .skills {
    grid-template-columns: none;
    grid-auto-flow: column;
    grid-auto-columns: minmax(112px, 1fr);
    overflow-x: auto;
    padding-bottom: 2px;
    scrollbar-width: none;
  }

  .skills::-webkit-scrollbar {
    display: none;
  }

  .skill {
    min-height: 46px;
  }
}
</style>

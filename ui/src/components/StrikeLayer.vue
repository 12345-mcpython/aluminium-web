<script setup>
import { ref, watch } from 'vue'

const props = defineProps({
  // { id, from, to, kind } with from / to the data-key of a unit card.
  strikes: { type: Array, default: () => [] },
  // The element the cards live in, so a strike can find where they are on screen.
  root: { type: Object, default: null }
})

const beams = ref([])

function centerOf(key) {
  const host = props.root
  if (!host) return null
  const el = host.querySelector('[data-key="' + key + '"]')
  if (!el) return null
  const box = el.getBoundingClientRect()
  return { x: box.left + box.width / 2, y: box.top + box.height / 2 }
}

watch(
  () => props.strikes,
  (list) => {
    for (const strike of list) {
      if (beams.value.some((b) => b.id === strike.id)) continue
      const from = centerOf(strike.from)
      const to = centerOf(strike.to)
      if (!from || !to) continue
      const dx = to.x - from.x
      const dy = to.y - from.y
      const id = strike.id
      beams.value.push({
        id,
        kind: strike.kind,
        x: from.x,
        y: from.y,
        tx: to.x,
        ty: to.y,
        len: Math.max(24, Math.hypot(dx, dy)),
        angle: (Math.atan2(dy, dx) * 180) / Math.PI
      })
      setTimeout(() => {
        beams.value = beams.value.filter((b) => b.id !== id)
      }, 700)
    }
  },
  { deep: true }
)
</script>

<template>
  <div class="fx" aria-hidden="true">
    <template v-for="b in beams" :key="b.id">
      <i
        class="beam"
        :class="b.kind"
        :style="{ left: b.x + 'px', top: b.y + 'px', width: b.len + 'px', '--a': b.angle + 'deg' }"
      ></i>
      <i class="ring" :class="b.kind" :style="{ left: b.tx + 'px', top: b.ty + 'px' }"></i>
      <i
        v-for="n in 8"
        :key="n"
        class="spark"
        :class="b.kind"
        :style="{
          left: b.tx + 'px',
          top: b.ty + 'px',
          '--a': n * 45 + 12 + 'deg',
          '--d': 34 + (n % 3) * 16 + 'px'
        }"
      ></i>
    </template>
  </div>
</template>

<style scoped>
.fx {
  position: fixed;
  inset: 0;
  z-index: 40;
  overflow: hidden;
  pointer-events: none;
}

.beam {
  --c: #ff9b8f;
  position: absolute;
  height: 3px;
  margin-top: -1.5px;
  border-radius: var(--r-full);
  background: linear-gradient(90deg, transparent, var(--c) 35%, #fff);
  box-shadow: 0 0 16px var(--c);
  transform-origin: 0 50%;
  animation: beam 620ms var(--ease-out) both;
}

.ring {
  --c: #ff9b8f;
  position: absolute;
  width: 72px;
  height: 72px;
  border: 2px solid var(--c);
  border-radius: 50%;
  box-shadow: 0 0 20px var(--c);
  animation: ring 540ms var(--ease-out) both;
}

.spark {
  --c: #ff9b8f;
  position: absolute;
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: var(--c);
  box-shadow: 0 0 10px var(--c);
  animation: sparks 500ms var(--ease-out) both;
}

.heal {
  --c: var(--heal);
}

.shield {
  --c: var(--shield);
}

.break {
  --c: var(--gold);
}
</style>

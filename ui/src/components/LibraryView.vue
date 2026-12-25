<script setup>
import { computed } from 'vue'
import { busy, locked } from '../composables/useSession'
import { useNav } from '../composables/useNav'
import { useLibrary } from '../composables/useLibrary'
import RelicFields from './RelicFields.vue'

const { go } = useNav()
const lib = useLibrary()

// The server refuses every change while a battle is running or finished, so the buttons say so first.
const disabled = computed(() => locked.value || busy.value)
</script>

<template>
  <main class="page library">
    <header class="panel head">
      <h1 class="title">
        遗器背包
        <small>共 {{ lib.total.value }} 件 · 已装备 {{ lib.wornCount.value }} 件；战斗进行中不可改动</small>
      </h1>
      <div class="row">
        <button class="btn primary" :disabled="disabled" @click="lib.openCreate()">新建遗器</button>
        <button class="btn ghost" @click="go('menu')">返回主界面</button>
      </div>
    </header>

    <div class="panel filters">
      <div class="chips">
        <button
          class="btn sm"
          :class="{ chosen: !lib.slotFilter.value }"
          @click="lib.pickSlot('')"
        >
          全部（{{ lib.total.value }}）
        </button>
        <button
          v-for="slot in lib.slotList.value"
          :key="slot"
          class="btn sm"
          :class="{ chosen: lib.slotFilter.value === slot }"
          @click="lib.pickSlot(slot)"
        >
          {{ lib.slotName(slot) }}（{{ lib.slotCount(slot) }}）
        </button>
      </div>
      <div class="chips">
        <button class="btn sm" :class="{ chosen: !lib.wornFilter.value }" @click="lib.pickWorn('')">
          全部
        </button>
        <button
          class="btn sm"
          :class="{ chosen: lib.wornFilter.value === 'free' }"
          @click="lib.pickWorn('free')"
        >
          未装备
        </button>
        <button
          class="btn sm"
          :class="{ chosen: lib.wornFilter.value === 'worn' }"
          @click="lib.pickWorn('worn')"
        >
          已装备
        </button>
      </div>
    </div>

    <section class="panel stack">
      <label class="check">
        <input
          type="checkbox"
          :checked="lib.unboundedRelics.value"
          :disabled="disabled"
          @change="lib.setUnboundedRelics($event.target.checked)"
        />
        解除强化与词条等级上限
      </label>
      <p class="hint">
        <template v-if="lib.unboundedRelics.value">
          已解除：强化次数、主词条等级与副词条等级不再受限；副词条仍遵守引擎自己的「词条等级 ≤ (强化 +
          1) × 2」。
        </template>
        <template v-else>默认按规则：每个遗器最多强化 5 次，主词条等级最高 15，副词条等级最高 12。</template>
      </p>
    </section>

    <p v-if="!lib.pieces.value.length" class="empty">
      {{ lib.total.value ? '没有符合筛选条件的遗器。' : '背包里还没有遗器。' }}
    </p>

    <TransitionGroup v-else appear name="cards" tag="div" class="pieces">
      <article
        v-for="(item, i) in lib.pieces.value"
        :key="item.id"
        class="panel piece"
        :style="{ '--i': Math.min(i, 9) }"
      >
        <div class="piece-head">
          <span class="tag gold">#{{ item.id }}</span>
          <b>{{ lib.slotName(item.slot) }}</b>
          <span class="stars">{{ '★'.repeat(item.star) }}</span>
          <span class="tag">等级 {{ item.level }}</span>
          <span v-if="lib.worn(item)" class="pill ours">{{ lib.wearerName(item.equippedBy) }}</span>
          <span v-else class="pill">未装备</span>
        </div>

        <p class="set">{{ lib.setName(item.setId) }}</p>
        <p class="hint">主词条 {{ lib.attrName(item.main) }}</p>

        <ul class="lines">
          <li v-for="(sub, j) in item.subs" :key="j">
            <span>{{ lib.attrName(sub.type) }}</span>
            <span class="hint">强化 {{ sub.promoteLevel }} · 词条等级 {{ sub.attributeLevel }}</span>
          </li>
          <li v-if="!item.subs.length" class="hint">没有副词条</li>
        </ul>

        <div class="row">
          <button class="btn sm" :disabled="disabled" @click="lib.openEdit(item)">修改</button>
          <button
            v-if="!lib.worn(item)"
            class="btn sm"
            :class="{ chosen: lib.equipFor.value === item.id }"
            :disabled="disabled"
            @click="lib.toggleEquipFor(item.id)"
          >
            装备
          </button>
          <button v-else class="btn sm" :disabled="disabled" @click="lib.unequip(item.id)">卸下</button>

          <template v-if="lib.confirmId.value === item.id">
            <button class="btn sm danger" :disabled="disabled" @click="lib.remove(item.id)">确认删除</button>
            <button class="btn sm ghost" @click="lib.askRemove(item.id)">取消</button>
          </template>
          <button
            v-else
            class="btn sm danger"
            :disabled="disabled || lib.worn(item)"
            @click="lib.askRemove(item.id)"
          >
            删除
          </button>
        </div>

        <p v-if="lib.worn(item)" class="hint">已装备的遗器要先卸下才能删除。</p>

        <div v-if="lib.equipFor.value === item.id" class="pick">
          <span class="hint">装备给（会换下该队员同部位的遗器）</span>
          <div v-if="lib.wearers.value.length" class="row tight">
            <button
              v-for="m in lib.wearers.value"
              :key="m.cid"
              class="btn sm"
              :disabled="disabled"
              @click="lib.equip(item.id, m.cid)"
            >
              {{ m.name }}
            </button>
          </div>
          <p v-else class="hint">队伍里还没有人。</p>
        </div>
      </article>
    </TransitionGroup>

    <Transition name="modal">
      <div v-if="lib.editing.value" class="modal" @click.self="lib.closeEditor()">
        <div class="sheet">
          <div class="sheet-head">
            <h2 class="title">
              {{ lib.editing.value.id === null ? '新建遗器' : '修改遗器 #' + lib.editing.value.id }}
            </h2>
            <button class="btn sm ghost" @click="lib.closeEditor()">取消</button>
          </div>

          <label v-if="lib.editing.value.id === null" class="field">
            部位
            <select
              :value="lib.editing.value.relic.slot"
              @change="lib.changeSlot($event.target.value)"
            >
              <option v-for="slot in lib.slotList.value" :key="slot" :value="slot">
                {{ lib.slotName(slot) }}
              </option>
            </select>
            <span class="hint">换部位会重置下面的词条。</span>
          </label>
          <p v-else class="hint">
            部位 {{ lib.slotName(lib.editing.value.relic.slot) }} 不可更改。
            <template v-if="lib.worn(lib.editing.value)">
              这件正被 {{ lib.wearerName(lib.editing.value.equippedBy) }} 装备，修改后同步生效。
            </template>
          </p>

          <RelicFields :relic="lib.editing.value.relic" />

          <p v-if="lib.saveError.value" class="error">{{ lib.saveError.value }}</p>

          <div class="row end">
            <button class="btn ghost" @click="lib.closeEditor()">取消</button>
            <button class="btn primary" :disabled="busy" @click="lib.save()">保存</button>
          </div>
        </div>
      </div>
    </Transition>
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

.filters {
  display: grid;
  gap: 8px;
}

.chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.pieces {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(min(100%, 340px), 1fr));
  gap: clamp(10px, 1.4vw, 16px);
  align-items: start;
}

.piece {
  display: grid;
  gap: 8px;
}

.piece-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 10px;
}

.piece-head b {
  letter-spacing: 0.04em;
}

.stars {
  color: var(--gold);
  font-size: 11px;
  letter-spacing: 1px;
}

.set {
  font-weight: 600;
}

.lines {
  display: grid;
  gap: 4px;
  margin: 0;
  padding: 8px 10px;
  border: 1px solid var(--line-soft);
  border-radius: var(--r-sm);
  background: var(--inset);
  font-size: 12.5px;
  list-style: none;
}

.lines li {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 4px 10px;
}

.pick {
  display: grid;
  gap: 6px;
  padding: 8px 10px;
  border: 1px solid var(--line);
  border-radius: var(--r-sm);
  background: var(--panel-2);
  animation: pop 240ms var(--ease-spring) both;
}

.sheet-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
}
</style>

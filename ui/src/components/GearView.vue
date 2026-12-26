<script setup>
import { computed, ref } from 'vue'
import { useNav } from '../composables/useNav'
import { useGear } from '../composables/useGear'
import { useLibrary } from '../composables/useLibrary'
import { locked } from '../composables/useSession'
import { whole } from '../utils/format'
import RelicPicker from './RelicPicker.vue'

const { view, go } = useNav()
const gear = useGear()
const lib = useLibrary()

const isRelic = computed(() => view.value === 'relic')

const statText = (row) =>
  row.percent ? (row.value * 100).toFixed(1).replace(/\.0$/, '') + '%' : whole(row.value)

// The server refuses every change while a battle is running or finished, so the controls say so first.
const disabled = computed(() => locked.value || gear.busy.value)

// The saved piece this member wears in one slot, and what the engine built for it. Relics are not drafted here:
// a piece is put on with the library's own command, so it keeps its id and the one it replaces stays in the bag.
const pieceIn = (slot) => lib.pieceIn(gear.gearId.value, slot)
const affixOf = (slot) => gear.previewRelic(slot)

// The sheet that puts a piece on: which slot it was opened for, and whether it is up at all.
const picking = ref(false)
const pickSlot = ref('')

function openPicker(slot) {
  pickSlot.value = slot
  picking.value = true
}

async function takeOff(slot) {
  const item = pieceIn(slot)
  if (!item) return
  const ok = await lib.unequip(item.id)
  if (ok) gear.requestPreview()
}
</script>

<template>
  <main class="page gear">
    <header class="panel head">
      <h1 class="title">
        {{ isRelic ? '遗器' : '光锥' }}
        <small>{{ isRelic ? '遗器在开始战斗时生效' : '光锥在开始战斗时生效' }}</small>
      </h1>
      <div class="row">
        <button class="btn" :class="{ chosen: !isRelic }" @click="gear.openWeapon()">光锥</button>
        <button class="btn" :class="{ chosen: isRelic }" @click="gear.openRelic()">遗器</button>
        <button v-if="isRelic" class="btn ghost" @click="lib.openLibrary()">遗器背包</button>
        <button class="btn ghost" @click="go('menu')">返回主界面</button>
      </div>
    </header>

    <div class="panel members">
      <button
        v-for="m in gear.gearMembers.value"
        :key="m.id"
        class="btn"
        :class="{ chosen: m.id === gear.gearId.value }"
        @click="gear.pickMember(m.id)"
      >
        {{ m.name }}
        <span class="tag" :class="{ ours: m.inParty }">#{{ m.id }}</span>
      </button>
    </div>

    <p v-if="!gear.draft.value" class="empty">还没有创建任何角色。</p>

    <!-- ------------------------------------------------------------ 光锥 -->
    <div v-else-if="!isRelic" class="panel stack">
      <div class="row">
        <label class="field">
          搜索
          <input v-model="gear.weaponQuery.value" type="search" placeholder="名字或职业" />
        </label>
        <label class="field">
          职业
          <select v-model="gear.weaponPath.value">
            <option value="">全部（{{ gear.catalog.value.weapons.length }}）</option>
            <option v-for="p in gear.weaponPaths.value" :key="p.type" :value="p.type">
              {{ p.label }}（{{ p.count }}）
            </option>
          </select>
        </label>
        <label class="field grow">
          选择
          <select
            :value="gear.draft.value.weapon ? gear.draft.value.weapon.id : ''"
            @change="gear.pickWeapon($event.target.value)"
          >
            <option value="">不装备光锥</option>
            <optgroup v-for="g in gear.weaponGroups.value" :key="g.type" :label="g.label">
              <option v-for="w in g.items" :key="w.id" :value="w.id">
                {{ w.nameCn || w.name }} · {{ w.name }} · {{ w.rarity }}星
              </option>
            </optgroup>
          </select>
        </label>
      </div>

      <template v-if="gear.draft.value.weapon">
        <div class="row">
          <label class="field">
            等级
            <input
              type="number"
              min="1"
              max="80"
              :value="gear.draft.value.weapon.level"
              @change="gear.setWeaponLevel($event.target.value)"
            />
          </label>
          <label class="check">
            <input
              type="checkbox"
              :checked="gear.draft.value.weapon.promoted"
              @change="gear.setWeaponPromoted($event.target.checked)"
            />
            已突破
          </label>
          <label class="field">
            叠影
            <select
              :value="gear.draft.value.weapon.rank"
              @change="gear.setWeaponRank($event.target.value)"
            >
              <option v-for="r in [1, 2, 3, 4, 5]" :key="r" :value="r">{{ r }} 叠</option>
            </select>
          </label>
        </div>

        <div v-if="gear.weaponRankInfo.value" class="card inset">
          <p class="gear-title">
            {{ gear.weaponInfo.value.nameCn || gear.weaponInfo.value.name }}
            <small>
              {{ gear.weaponInfo.value.name }} · {{ gear.pathLabel(gear.weaponInfo.value.type) }} ·
              {{ gear.weaponInfo.value.rarity }}星
            </small>
          </p>
          <p>{{ gear.weaponRankInfo.value.description }}</p>
          <ul v-if="gear.weaponRankInfo.value.grants.length" class="grants">
            <li v-for="g in gear.weaponRankInfo.value.grants" :key="g.attribute">
              {{ g.label }} {{ gear.grantText(g) }}
            </li>
          </ul>
          <p v-if="gear.preview.value && gear.preview.value.weapon" class="hint">
            装备后：生命 {{ whole(gear.preview.value.weapon.health) }} · 攻击
            {{ whole(gear.preview.value.weapon.attack) }} · 防御 {{ whole(gear.preview.value.weapon.defence) }}
          </p>
        </div>
      </template>

      <h2 class="section-title">角色属性（装备后）</h2>
      <p v-if="gear.previewBusy.value" class="hint">计算中…</p>
      <p v-if="gear.previewError.value" class="error">{{ gear.previewError.value }}</p>
      <dl v-if="gear.preview.value" class="stats">
        <div v-for="row in gear.preview.value.stats" :key="row.key">
          <dt>{{ row.label }}</dt>
          <dd>{{ statText(row) }}</dd>
        </div>
      </dl>
    </div>

    <!-- ------------------------------------------------------------ 遗器 -->
    <div v-else class="stack">
      <section class="panel stack">
        <p class="hint">
          遗器在背包里新建与修改；点「换遗器」从背包里挑一件穿上，数值由引擎算出。
        </p>
        <div class="row">
          <button class="btn" @click="lib.openLibrary()">打开遗器背包</button>
        </div>
      </section>

      <div class="relics">
        <article v-for="slot in gear.slotList.value" :key="slot" class="panel relic">
          <div class="relic-head">
            <b>{{ gear.slotName(slot) }}</b>
            <template v-if="pieceIn(slot)">
              <span class="tag gold">#{{ pieceIn(slot).id }}</span>
              <span class="hint">{{ gear.setName(pieceIn(slot).setId) }}</span>
              <span class="stars">{{ '★'.repeat(pieceIn(slot).star) }}</span>
              <span class="tag">等级 {{ pieceIn(slot).level }}</span>
            </template>
            <span v-else class="hint">未装备</span>
          </div>

          <div class="row">
            <button
              class="btn sm"
              :disabled="disabled"
              @click="openPicker(slot)"
            >
              换遗器
            </button>
            <button
              v-if="pieceIn(slot)"
              class="btn sm"
              :disabled="disabled"
              @click="takeOff(slot)"
            >
              卸下
            </button>
            <span v-if="!lib.slotCount(slot)" class="hint">背包里没有这个部位的遗器</span>
          </div>

          <template v-if="pieceIn(slot)">
            <p class="hint">
              主词条 {{ gear.attrName(pieceIn(slot).main) }}
              <span v-if="affixOf(slot)" class="value">{{ gear.affixText(affixOf(slot).main) }}</span>
            </p>
            <ul class="lines">
              <li v-for="(sub, i) in pieceIn(slot).subs" :key="i">
                <span>{{ gear.attrName(sub.type) }}</span>
                <span class="hint">强化 {{ sub.promoteLevel }} · 词条等级 {{ sub.attributeLevel }}</span>
                <span v-if="affixOf(slot) && affixOf(slot).subs[i]" class="value">
                  {{ gear.affixText(affixOf(slot).subs[i]) }}
                </span>
              </li>
              <li v-if="!pieceIn(slot).subs.length" class="hint">没有副词条</li>
            </ul>
          </template>
        </article>
      </div>

      <section class="panel stack">
        <h2 class="section-title">已生效的套装效果</h2>
        <p v-if="gear.preview.value && !gear.preview.value.effects.length" class="hint">
          当前没有满足件数的套装效果。
        </p>
        <ul v-if="gear.preview.value" class="effects">
          <li v-for="(e, i) in gear.preview.value.effects" :key="i">
            <b>{{ e.setNameCn || e.setName }} · {{ e.require }} 件</b>
            <p>{{ e.desc }}</p>
            <ul v-if="e.grants.length" class="grants">
              <li v-for="g in e.grants" :key="g.attribute">{{ g.label }} {{ gear.grantText(g) }}</li>
            </ul>
            <p v-if="e.unmodelled" class="notice">引擎未实现这条效果：{{ e.unmodelled }}</p>
          </li>
        </ul>
      </section>
    </div>

    <div class="row">
      <button
        v-if="!isRelic"
        class="btn primary lg"
        :disabled="gear.busy.value || !gear.draft.value"
        @click="gear.applyGear()"
      >
        应用光锥
      </button>
      <button class="btn ghost lg" @click="go('menu')">返回主界面</button>
      <span v-if="gear.gearApplied.value" class="hint">已应用，开始战斗时生效。</span>
      <span v-else class="hint">只应用上面选中的角色；其他角色保持各自的配置。</span>
    </div>

    <Transition name="modal">
      <RelicPicker
        v-if="picking"
        :slot="pickSlot"
        :character-id="gear.gearId.value"
        @close="picking = false"
      />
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

.members {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  padding: 10px 12px;
}

.field.grow {
  flex: 1 1 260px;
}

.field.grow select {
  flex: 1 1 200px;
  min-width: 0;
}

.gear-title {
  font-weight: 600;
}

.gear-title small {
  margin-left: 6px;
  color: var(--dim);
  font-weight: 400;
}

.grants {
  display: grid;
  gap: 2px;
  margin: 6px 0 0;
  padding-left: 16px;
  color: #a8d5a2;
  font-size: 12px;
  list-style: disc;
}

.stats {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(150px, 1fr));
  gap: 6px;
  margin: 0;
}

.stats > div {
  display: flex;
  justify-content: space-between;
  gap: 8px;
  padding: 5px 10px;
  border: 1px solid var(--line-soft);
  border-radius: var(--r-sm);
  background: var(--inset);
  font-size: 12.5px;
}

.stats dt {
  color: var(--dim);
}

.stats dd {
  margin: 0;
  font-variant-numeric: tabular-nums;
}

.relics {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 360px), 1fr));
  gap: clamp(10px, 1.4vw, 16px);
  align-items: start;
}

.relic {
  display: grid;
  gap: 10px;
  animation: rise 460ms var(--ease-out) both;
}

.relic-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 12px;
}

.relic-head b {
  letter-spacing: 0.04em;
}

.stars {
  color: var(--gold);
  font-size: 11px;
  letter-spacing: 1px;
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

.value {
  color: var(--ours);
  font-size: 13px;
  font-variant-numeric: tabular-nums;
}

.effects {
  display: grid;
  gap: 8px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.effects > li {
  padding: 8px 12px;
  border: 1px solid var(--line);
  border-radius: var(--r-sm);
  background: var(--panel-2);
}

.effects p {
  margin: 4px 0;
  font-size: 13px;
}
</style>

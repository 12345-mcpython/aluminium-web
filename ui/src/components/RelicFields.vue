<script setup>
// The fields of one relic piece: set, star, main-attribute level, main attribute and sub-attributes. A piece is
// only ever edited here, in the library, so what the fields allow is stated once.
import { useLibrary } from '../composables/useLibrary'

const props = defineProps({
  relic: { type: Object, required: true }
})

const {
  attrName,
  setOptionsFor,
  starOptions,
  levelMax,
  mainOptions,
  subOptions,
  promoteUsed,
  promoteMax,
  levelCap,
  unboundedRelics,
  MAX_RELIC_PROMOTE,
  editSet,
  editStar,
  editRelicLevel,
  editRelicLevelLive,
  editMain,
  addSub,
  removeSub,
  editSubType,
  editSubPromote,
  editSubPromoteLive,
  editSubLevel,
  editSubLevelLive
} = useLibrary()

const onSet = (event) => editSet(props.relic, event.target.value)
const onStar = (event) => editStar(props.relic, event.target.value)
const onLevel = (event) => editRelicLevel(props.relic, event)
const onLevelInput = (event) => editRelicLevelLive(props.relic, event.target.value)
const onMain = (event) => editMain(props.relic, event.target.value)
const onAddSub = () => addSub(props.relic)
const onRemoveSub = (index) => removeSub(props.relic, index)
const onSubType = (index, event) => editSubType(props.relic, index, event.target.value)
const onSubPromote = (index, event) => editSubPromote(props.relic, index, event)
const onSubPromoteInput = (index, event) => editSubPromoteLive(props.relic, index, event.target.value)
const onSubLevel = (index, event) => editSubLevel(props.relic, index, event)
const onSubLevelInput = (index, event) => editSubLevelLive(props.relic, index, event.target.value)
</script>

<template>
  <div class="relic-body">
    <label class="field grow">
      套装
      <select :value="relic.setId" @change="onSet">
        <option :value="0">无套装</option>
        <option v-for="s in setOptionsFor(relic.slot)" :key="s.id" :value="s.id">
          {{ s.nameCn || s.name }} · {{ s.name }}
        </option>
      </select>
    </label>

    <div class="row">
      <label class="field">
        星级
        <select :value="relic.star" @change="onStar">
          <option v-for="star in starOptions(relic)" :key="star" :value="star">{{ star }} 星</option>
        </select>
      </label>
      <label class="field">
        主词条等级
        <input
          type="number"
          min="0"
          :max="levelMax(relic)"
          :value="relic.level"
          @input="onLevelInput"
          @change="onLevel"
        />
      </label>
      <span class="tag ours">
        强化 {{ promoteUsed(relic) }} / {{ unboundedRelics ? '不限' : MAX_RELIC_PROMOTE }}
      </span>
    </div>

    <label class="field grow">
      主词条
      <select :value="relic.main" @change="onMain">
        <option v-for="t in mainOptions(relic)" :key="t" :value="t">{{ attrName(t) }}</option>
      </select>
    </label>

    <div class="subs">
      <div v-for="(sub, i) in relic.subs" :key="i" class="sub">
        <select :value="sub.type" @change="onSubType(i, $event)">
          <option v-for="t in subOptions(relic, i)" :key="t" :value="t">{{ attrName(t) }}</option>
        </select>
        <label class="field">
          强化
          <input
            type="number"
            min="0"
            :max="promoteMax(relic, i)"
            :value="sub.promoteLevel"
            @input="onSubPromoteInput(i, $event)"
            @change="onSubPromote(i, $event)"
          />
        </label>
        <label class="field">
          词条等级
          <input
            type="number"
            min="0"
            :max="levelCap(sub.promoteLevel)"
            :value="sub.attributeLevel"
            @input="onSubLevelInput(i, $event)"
            @change="onSubLevel(i, $event)"
          />
        </label>
        <button class="btn sm danger" @click="onRemoveSub(i)">删除</button>
      </div>
      <button
        class="btn sm ghost"
        :disabled="relic.subs.length >= 4 || !subOptions(relic, -1).length"
        @click="onAddSub"
      >
        加一条副词条
      </button>
    </div>
  </div>
</template>

<style scoped>
.relic-body {
  display: grid;
  gap: 10px;
}

.field.grow {
  flex: 1 1 260px;
}

.field.grow select {
  flex: 1 1 200px;
  min-width: 0;
}

.subs {
  display: grid;
  gap: 6px;
}

.sub {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 10px;
  padding: 8px 10px;
  border: 1px solid var(--line);
  border-radius: var(--r-sm);
  background: var(--inset);
  animation: pop 260ms var(--ease-spring) both;
}

.sub select {
  min-width: 110px;
}

.sub .btn {
  margin-left: auto;
}
</style>

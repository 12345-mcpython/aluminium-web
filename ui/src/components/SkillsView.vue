<script setup>
import { characters, busy } from '../composables/useSession'
import { useNav } from '../composables/useNav'
import { useSkills } from '../composables/useSkills'
import { attackTypeCn, effectCn, elLabel, elStyle, whoLabel } from '../utils/format'

const { go } = useNav()
const skills = useSkills()

// What a row's own attack type and effect are, in the words the tables carry; a row that states neither
// (a memosprite level row, say) has no such line.
const kindLine = (s) => {
  const parts = []
  if (s.attackType) parts.push('类型 ' + attackTypeCn(s.attackType))
  if (s.effect) parts.push('效果 ' + effectCn(s.effect))
  return parts.join(' · ')
}
</script>

<template>
  <main class="page skills">
    <header class="panel head">
      <h1 class="title">技能 <small>技能等级在开始战斗时生效</small></h1>
      <button class="btn ghost" @click="go('menu')">返回主界面</button>
    </header>

    <div class="panel members">
      <button
        v-for="m in characters"
        :key="m.id"
        class="btn"
        :class="{ chosen: m.id === skills.skillId.value }"
        @click="skills.pickSkillMember(m.id)"
      >
        {{ whoLabel(m) }}
        <span class="tag" :class="{ ours: m.inParty }">#{{ m.id }}</span>
      </button>
    </div>

    <div v-if="skills.skillBusy.value && !skills.skillBook.value" class="loading">
      <div class="spinner"></div>
      <p class="hint">读取中…</p>
    </div>
    <p v-if="skills.skillError.value" class="error">{{ skills.skillError.value }}</p>

    <template v-if="skills.skillBook.value">
      <p class="hint">
        {{ skills.memberName(skills.skillId.value) }} #{{ skills.skillId.value }} · 等级
        {{ skills.skillBook.value.level }} · 共
        {{ skills.skillBook.value.skills.length }} 条技能数据
      </p>

      <div class="skill-cards">
        <article
          v-for="(s, i) in skills.skillBook.value.skills"
          :key="s.dataSlot"
          class="panel skill-card"
          :style="{ '--i': i }"
        >
          <div class="skill-head">
            <span class="tag">{{ s.slotLabel || '数据槽 ' + s.dataSlot }}</span>
            <b>{{ s.nameCn || s.name }}</b>
            <small v-if="s.name && s.name !== s.nameCn">{{ s.name }}</small>
            <span v-if="s.element" class="el" :style="elStyle(s.element)">{{ elLabel(s.element) }}</span>
            <label v-if="s.slot && s.maxLevel" class="field level">
              等级
              <input
                type="number"
                min="1"
                :max="s.maxLevel"
                :value="skills.shownSkillLevel(s)"
                @change="skills.setSkillLevel(s.slot, $event.target.value, $event.target)"
              />
              <small>/ {{ s.maxLevel }}</small>
            </label>
            <span v-else class="tag">等级 {{ s.level }}/{{ s.maxLevel }}</span>
            <span v-if="!s.equipped && s.slot" class="tag warn">战斗开始时附加</span>
            <span v-if="!s.slot" class="tag">无对应槽位的数据行</span>
          </div>

          <p>{{ s.description }}</p>
          <p v-if="kindLine(s)" class="hint">{{ kindLine(s) }}</p>
          <p v-if="s.params.length" class="hint">参数行 {{ s.params.join(' / ') }}</p>
          <p
            v-if="
              s.stanceSingle ||
              s.stanceAll ||
              s.stanceSpread ||
              s.spNeed !== null ||
              s.spBase !== null ||
              s.bpAdd !== null
            "
            class="hint"
          >
            <template v-if="s.stanceSingle">单体削韧 {{ s.stanceSingle }} · </template>
            <template v-if="s.stanceAll">全体削韧 {{ s.stanceAll }} · </template>
            <template v-if="s.stanceSpread">相邻削韧 {{ s.stanceSpread }} · </template>
            <template v-if="s.spNeed !== null">需要能量 {{ s.spNeed }} · </template>
            <template v-if="s.spBase !== null">回复能量 {{ s.spBase }} · </template>
            <template v-if="s.bpAdd !== null">回复战技点 {{ s.bpAdd }}</template>
          </p>
        </article>
      </div>
    </template>

    <div class="row">
      <button
        class="btn primary lg"
        :disabled="busy || !skills.skillBook.value"
        @click="skills.applySkills()"
      >
        应用技能等级
      </button>
      <button class="btn ghost lg" @click="go('menu')">返回主界面</button>
      <span v-if="skills.skillApplied.value" class="hint">已应用到当前角色，开始战斗时生效。</span>
      <span v-else class="hint">只应用上面选中的角色；其他角色保持各自的等级。</span>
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

.members {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  padding: 10px 12px;
}

.skill-cards {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 340px), 1fr));
  gap: clamp(10px, 1.4vw, 16px);
  align-items: start;
}

.skill-card {
  display: grid;
  gap: 6px;
  animation: rise 460ms var(--ease-out) both;
  animation-delay: calc(var(--i, 0) * 40ms);
}

.skill-card p {
  margin: 0;
  font-size: 13px;
}

.skill-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 8px;
}

.skill-head b {
  font-size: 14px;
}

.skill-head small {
  color: var(--dim);
}

.level input {
  width: 68px;
}
</style>

<script setup>
import { computed, ref } from 'vue'
import { api } from '../api'
import { busy, locked, error, roster, run } from '../composables/useSession'
import { whoLabel } from '../utils/format'

// One sheet for both archive imports. The archive is sent exactly as it was read: the server does every
// conversion and validates the whole batch before anything changes, so this side only checks that the file is
// JSON and that the parts the endpoint needs are there.
const props = defineProps({
  // 'relics' reads only relics[]; 'account' reads characters[], light_cones[] and relics[] together.
  kind: { type: String, required: true }
})
const emit = defineEmits(['close', 'done'])

const account = computed(() => props.kind === 'account')

const mode = ref('append')
const raw = ref('')
const source = ref('')
const parsed = ref(null)
const parseError = ref('')
const armed = ref(false)
const failed = ref('')

const disabled = computed(() => locked.value || busy.value)

const title = computed(() => (account.value ? '导入账号' : '导入遗器'))
const subtitle = computed(() =>
  account.value
    ? '读取归档里的 characters[]、light_cones[] 与 relics[]'
    : '只读取归档里的 relics[]'
)
const placeholder = computed(() =>
  account.value
    ? '{ "source": "reliquary_archiver", "characters": [ … ], "light_cones": [ … ], "relics": [ … ] }'
    : '{ "source": "reliquary_archiver", "relics": [ … ] }'
)
const appendLabel = computed(() =>
  account.value ? '保留现有角色、队伍、遗器与装备关系' : '保留现有遗器与装备关系'
)
const overwriteLabel = computed(() =>
  account.value ? '整体替换角色池与遗器库' : '清空现有遗器库后整体替换'
)
const overwriteWarning = computed(() =>
  account.value
    ? '覆盖会用归档里的角色与遗器整体替换现有角色池和遗器库；当前队伍按相同模板映射到新副本，映射不到的角色会移出队伍。'
    : '覆盖会清空背包里的全部遗器，原有的装备关系随之失效，导入的遗器全部从「未装备」开始。'
)

const missing = (name) => '不是 reliquary-archiver 归档：缺少 ' + name + '[]'

function inspect() {
  armed.value = false
  parsed.value = null
  parseError.value = ''
  if (!raw.value.trim()) return
  let data
  try {
    data = JSON.parse(raw.value)
  } catch (broken) {
    parseError.value = '不是合法的 JSON：' + broken.message
    return
  }
  const isObject = data !== null && typeof data === 'object' && !Array.isArray(data)
  if (isObject && typeof data.source === 'string' && data.source.trim() && data.source !== 'reliquary_archiver') {
    parseError.value = '归档来源不是 reliquary_archiver：' + data.source
    return
  }
  if (!account.value) {
    const relics = Array.isArray(data) ? data : isObject && Array.isArray(data.relics) ? data.relics : null
    if (!relics) {
      parseError.value = missing('relics')
      return
    }
  } else {
    if (!isObject) {
      parseError.value = '账号导入需要完整的导出对象，不能只给 relics[]'
      return
    }
    for (const name of ['characters', 'light_cones', 'relics']) {
      if (!Array.isArray(data[name])) {
        parseError.value = missing(name)
        return
      }
    }
  }
  parsed.value = data
}

const text = (entry, field) =>
  entry && entry[field] !== undefined && entry[field] !== null ? String(entry[field]).trim() : ''

// What the archive holds, counted the way the endpoint will read it: a piece is worn when it names a wearer.
const summary = computed(() => {
  const data = parsed.value
  if (!data) return null
  const relics = Array.isArray(data) ? data : data.relics || []
  if (!account.value) {
    return {
      relics: relics.length,
      head: relics.slice(0, 5).map((entry) => ({
        left: (text(entry, 'slot') || '?') + ' · 套装 ' + (text(entry, 'set_id') || '?'),
        right: (text(entry, 'rarity') || '?') + ' 星 · 等级 ' + (text(entry, 'level') || '?')
      }))
    }
  }
  const characters = data.characters || []
  const cones = data.light_cones || []
  const worn = relics.filter((entry) => text(entry, 'location')).length
  const coneOwners = new Set(cones.map((cone) => text(cone, 'location')).filter(Boolean))
  return {
    characters: characters.length,
    cones: cones.length,
    relics: relics.length,
    worn,
    head: characters.slice(0, 5).map((entry) => {
      const cid = text(entry, 'id')
      const template = roster.value.find((one) => String(one.id) === cid)
      const parts = []
      if (entry && entry.level !== undefined) parts.push('等级 ' + entry.level)
      if (entry && entry.eidolon !== undefined) parts.push('星魂 ' + entry.eidolon)
      const affinitive = entry ? entry.affinitive_eidolons : null
      if (Array.isArray(affinitive) ? affinitive.length : affinitive !== null && affinitive !== undefined) {
        parts.push('奇缘星魂')
      }
      parts.push(coneOwners.has(cid) ? '有光锥' : '无光锥')
      return {
        left: template ? whoLabel(template) : '模板 ' + (cid || '?'),
        right: parts.join(' · ')
      }
    })
  }
})

const total = computed(() => {
  const data = summary.value
  if (!data) return 0
  return account.value ? data.characters : data.relics
})

async function onFile(event) {
  const file = event.target.files && event.target.files[0]
  if (!file) return
  source.value = file.name
  raw.value = await file.text()
  // The same file can be picked again, which fires no change event while the field still names it.
  event.target.value = ''
  inspect()
}

function pickMode(next) {
  mode.value = next
  armed.value = false
}

function doneMessage() {
  const data = summary.value
  const verb = mode.value === 'overwrite' ? '已覆盖导入 ' : '已追加导入 '
  if (!account.value) return verb + data.relics + ' 件遗器，全部未装备。'
  const tail = mode.value === 'overwrite' ? '队伍已按相同模板重新映射。' : '新角色未加入当前队伍。'
  return (
    verb + data.characters + ' 个角色、' + data.relics + ' 件遗器（其中 ' + data.worn + ' 件戴在新角色身上）；' + tail
  )
}

async function submit() {
  if (!parsed.value) return
  // Overwriting throws away what is saved now, so it takes a second click.
  if (mode.value === 'overwrite' && !armed.value) {
    armed.value = true
    return
  }
  const archive = parsed.value
  const send = account.value ? api.importArchive : api.importRelics
  failed.value = ''
  const ok = await run(() => send(mode.value, archive))
  if (!ok) {
    failed.value = error.value
    return
  }
  emit('done', doneMessage())
  emit('close')
}
</script>

<template>
  <div class="modal" @click.self="emit('close')">
    <div class="sheet">
      <div class="sheet-head">
        <h2 class="title">{{ title }} <small>{{ subtitle }}</small></h2>
        <button class="btn sm ghost" @click="emit('close')">取消</button>
      </div>

      <div class="row">
        <label class="check">
          <input
            type="radio"
            :name="'import-mode-' + kind"
            :checked="mode === 'append'"
            @change="pickMode('append')"
          />
          追加：{{ appendLabel }}
        </label>
        <label class="check">
          <input
            type="radio"
            :name="'import-mode-' + kind"
            :checked="mode === 'overwrite'"
            @change="pickMode('overwrite')"
          />
          覆盖：{{ overwriteLabel }}
        </label>
      </div>
      <p v-if="mode === 'overwrite'" class="notice">{{ overwriteWarning }}</p>

      <label class="field">
        选择归档文件
        <input type="file" accept=".json,application/json" @change="onFile" />
      </label>
      <label class="field grow">
        或粘贴 JSON
        <textarea
          v-model="raw"
          rows="6"
          :placeholder="placeholder"
          @input="inspect"
        ></textarea>
      </label>

      <p v-if="source" class="hint">文件：{{ source }}</p>
      <p v-if="parseError" class="error">{{ parseError }}</p>
      <template v-else-if="summary">
        <p v-if="account" class="hint">
          解析出 {{ summary.characters }} 个角色、{{ summary.cones }} 把光锥、{{ summary.relics }} 件遗器（其中
          {{ summary.worn }} 件已装备）。
        </p>
        <p v-else class="hint">解析出 {{ summary.relics }} 件遗器。</p>
        <ul v-if="summary.head.length" class="lines">
          <li v-for="(row, i) in summary.head" :key="i">
            <span>{{ row.left }}</span>
            <span class="hint">{{ row.right }}</span>
          </li>
        </ul>
        <p v-if="summary.head.length < total" class="hint">…等共 {{ total }} 项</p>
      </template>

      <p v-if="failed" class="error">{{ failed }}</p>

      <div class="row end">
        <button class="btn ghost" @click="emit('close')">取消</button>
        <button v-if="armed" class="btn danger" :disabled="disabled" @click="submit">
          确认清空并覆盖
        </button>
        <button v-else class="btn primary" :disabled="disabled || !parsed" @click="submit">
          {{ mode === 'overwrite' ? '覆盖导入' : '追加导入' }}
        </button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.sheet-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
}

.field.grow {
  display: grid;
  gap: 6px;
}

.field.grow textarea {
  width: 100%;
  font-family: var(--mono);
  font-size: 12px;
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
</style>

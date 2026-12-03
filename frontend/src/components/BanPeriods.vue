<script setup>
import { computed } from 'vue'
import TimeField from './TimeField.vue'

/**
 * 禁用时段编辑器：把 [[120,480],[750,840]] 这种分钟区间数组
 * 渲染成"开始-结束"时间行，管理员直接选时间，保存时自动转回数组。
 */
const props = defineProps({ modelValue: { type: String, default: '[]' } })
const emit = defineEmits(['update:modelValue'])

const MIN = (h, m) => h * 60 + m
const toHM = (mins) => {
  const h = Math.floor(mins / 60) % 24
  const m = mins % 60
  return String(h).padStart(2, '0') + ':' + String(m).padStart(2, '0')
}
const toMin = (hm) => {
  if (!hm || !hm.includes(':')) return null
  const [h, m] = hm.split(':').map(Number)
  if (Number.isNaN(h) || Number.isNaN(m)) return null
  return h * 60 + m
}

const rows = computed(() => {
  let arr = []
  try { arr = JSON.parse(props.modelValue || '[]') } catch (e) { arr = [] }
  if (!Array.isArray(arr)) arr = []
  return arr.map(p => ({
    start: toHM(Number(p[0]) || 0),
    end: toHM(Number(p[1]) || 0)
  }))
})

function emitRows(list) {
  const arr = list
    .map(r => [toMin(r.start), toMin(r.end)])
    .filter(p => p[0] !== null && p[1] !== null && p[1] > p[0])
  emit('update:modelValue', JSON.stringify(arr))
}

function update(i, key, val) {
  const list = rows.value.map(r => ({ ...r }))
  list[i][key] = val
  emitRows(list)
}

function add() {
  const list = rows.value.map(r => ({ ...r }))
  list.push({ start: '12:00', end: '13:00' })
  emitRows(list)
}

function remove(i) {
  const list = rows.value.map(r => ({ ...r }))
  list.splice(i, 1)
  emitRows(list)
}
</script>

<template>
  <div class="bp">
    <div v-for="(r, i) in rows" :key="i" class="bp-row">
      <TimeField :model-value="r.start" @update:model-value="update(i, 'start', $event)" />
      <span class="bp-dash">至</span>
      <TimeField :model-value="r.end" @update:model-value="update(i, 'end', $event)" />
      <button class="bp-del" title="删除该时段" @click="remove(i)">×</button>
    </div>
    <button class="bp-add" @click="add">+ 添加禁用时段</button>
  </div>
</template>

<style>
.bp { display: flex; flex-direction: column; gap: 6px; }
.bp-row { display: flex; align-items: center; gap: 6px; }
.bp-row .tf { width: 128px; flex: 0 0 128px; }
.bp-row .tf-sel { min-width: 44px; }
.bp-dash { color: var(--text-3); font-size: 12px; }
.bp-del {
  width: 24px; height: 24px; border-radius: 6px; border: 1px solid var(--line);
  background: transparent; color: var(--text-3); cursor: pointer;
}
.bp-del:hover { color: var(--danger); border-color: var(--danger); }
.bp-add {
  align-self: flex-start; margin-top: 2px; padding: 2px 8px; font-size: 12px;
  border: 1px dashed var(--line-strong); border-radius: 6px;
  background: transparent; color: var(--text-2); cursor: pointer;
}
.bp-add:hover { border-color: var(--accent); color: var(--accent-text); }
</style>

<script setup>
import { ref, watch } from 'vue'
import TimeRangePicker from './TimeRangePicker.vue'

/**
 * 禁用时段编辑器：把 [[120,480],[750,840]] 这种分钟区间数组
 * 渲染成"开始-结束"时间行，管理员直接选时间，保存时自动转回数组。
 * 新增行默认不填时间，由用户自己选择；未填完整的行不会被提交。
 */
const props = defineProps({
  modelValue: { type: String, default: '[]' },
  /** 删除前拦截：返回 true / Promise<true> 才真正删除（用于二次确认） */
  beforeRemove: { type: Function, default: null }
})
const emit = defineEmits(['update:modelValue'])

const toHM = (mins) => {
  if (mins >= 1440) return '24:00'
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

const rows = ref([])
let lastEmitted = null

function fromModel(v) {
  let arr = []
  try { arr = JSON.parse(v || '[]') } catch (e) { arr = [] }
  if (!Array.isArray(arr)) arr = []
  return arr.map(p => ({ start: toHM(Number(p[0]) || 0), end: toHM(Number(p[1]) || 0) }))
}

watch(() => props.modelValue, (v) => {
  if (v === lastEmitted) return
  rows.value = fromModel(v)
}, { immediate: true })

function emitRows() {
  const arr = rows.value
    .map(r => [toMin(r.start), toMin(r.end)])
    .filter(p => p[0] !== null && p[1] !== null && p[1] > p[0])
  const json = JSON.stringify(arr)
  lastEmitted = json
  emit('update:modelValue', json)
}

function update(i, key, val) {
  rows.value[i][key] = val
  emitRows()
}

function add() {
  rows.value.push({ start: '', end: '' })
}

async function remove(i) {
  const row = rows.value[i]
  if (props.beforeRemove) {
    let ok = false
    try { ok = await props.beforeRemove({ ...row }, i) } catch (e) { ok = false }
    if (!ok) return
  }
  rows.value.splice(i, 1)
  emitRows()
}
</script>

<template>
  <div class="bp">
    <div v-for="(r, i) in rows" :key="i" class="bp-row">
      <TimeRangePicker :start="r.start" :end="r.end" allow-end-of-day
                       @update:start="update(i, 'start', $event)"
                       @update:end="update(i, 'end', $event)" />
      <button class="bp-del" title="删除该时段" @click="remove(i)">×</button>
    </div>
    <button class="bp-add" @click="add">+ 添加禁用时段</button>
  </div>
</template>

<style>
.bp { display: flex; flex-direction: column; gap: 6px; }
.bp-row { display: flex; align-items: center; gap: 6px; }
.bp-row .trp { width: 210px; flex: 0 0 210px; height: var(--ctl-h-sm); }
.bp-del {
  width: 24px; height: 24px; border: none; border-radius: 6px;
  background: transparent; color: var(--text-3); cursor: pointer; font-size: 16px;
}
.bp-del:hover { background: var(--danger-dim); color: var(--danger); }
.bp-add {
  align-self: flex-start; height: 26px; padding: 0 10px; margin-top: 2px;
  border: 1px dashed var(--line-strong); border-radius: 6px; background: transparent;
  color: var(--text-2); font-size: 12px; cursor: pointer;
}
.bp-add:hover { border-color: var(--accent); color: var(--accent-text); }
</style>

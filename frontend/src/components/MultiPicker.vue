<script setup>
import { computed, ref, watch } from 'vue'

/**
 * 可搜索多选：既能输入关键字模糊筛选，也能直接点选；已选项以标签形式回显。
 * options: [{ value, label }]
 */
const props = defineProps({
  modelValue: { type: Array, default: () => [] },
  options: { type: Array, default: () => [] },
  placeholder: { type: String, default: '输入关键字搜索，或点击下方选项' },
  max: { type: Number, default: 0 }
})
const emit = defineEmits(['update:modelValue'])

const keyword = ref('')
const open = ref(false)

const selected = computed(() => props.modelValue || [])

const filtered = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  const chosen = new Set(selected.value.map(String))
  return props.options
    .filter(o => !chosen.has(String(o.value)))
    .filter(o => !kw || String(o.label).toLowerCase().includes(kw))
    .slice(0, 50)
})

function add(o) {
  if (props.max && selected.value.length >= props.max) return
  emit('update:modelValue', [...selected.value, String(o.value)])
  keyword.value = ''
  open.value = true
}

function remove(v) {
  emit('update:modelValue', selected.value.filter(x => String(x) !== String(v)))
}

function labelOf(v) {
  const o = props.options.find(x => String(x.value) === String(v))
  return o ? o.label : String(v)
}

watch(keyword, () => { open.value = true })
</script>

<template>
  <div class="mp" @focusout="open = false">
    <div class="mp-box" @click="open = true">
      <span v-for="v in selected" :key="v" class="mp-chip">
        {{ labelOf(v) }}
        <i class="mp-x" @click.stop="remove(v)">×</i>
      </span>
      <input v-model="keyword" class="mp-input" :placeholder="selected.length ? '' : placeholder"
             @focus="open = true" />
    </div>
    <div v-if="open && filtered.length" class="mp-menu">
      <div v-for="o in filtered" :key="o.value" class="mp-opt" @mousedown.prevent="add(o)">
        {{ o.label }}
      </div>
    </div>
    <div v-else-if="open && keyword && !filtered.length" class="mp-menu">
      <div class="mp-empty">没有匹配项</div>
    </div>
  </div>
</template>

<style>
.mp { position: relative; }
.mp-box {
  display: flex; flex-wrap: wrap; align-items: center; gap: 6px;
  min-height: 34px; padding: 4px 8px; cursor: text;
  background: var(--surface-3); border: 1px solid var(--line); border-radius: 8px;
}
.mp-box:focus-within { border-color: var(--accent); }
.mp-chip {
  display: inline-flex; align-items: center; gap: 4px;
  padding: 1px 8px; border-radius: 10px; font-size: 12px;
  background: var(--accent-dim); color: var(--accent-text);
}
.mp-x { cursor: pointer; font-style: normal; opacity: .7; }
.mp-x:hover { opacity: 1; }
.mp-input {
  flex: 1; min-width: 120px; border: 0; outline: none; background: transparent;
  color: var(--text); font-size: var(--fs-sm); height: 24px;
}
.mp-menu {
  position: absolute; left: 0; right: 0; top: calc(100% + 4px); z-index: 80;
  max-height: 220px; overflow-y: auto; padding: 4px;
  background: var(--surface); border: 1px solid var(--line-strong);
  border-radius: 8px; box-shadow: var(--shadow-pop);
}
.mp-opt { padding: 6px 10px; border-radius: 6px; cursor: pointer; font-size: var(--fs-sm); }
.mp-opt:hover { background: var(--surface-3); color: var(--accent-text); }
.mp-empty { padding: 8px 10px; color: var(--text-3); font-size: var(--fs-sm); }
</style>

<script setup>
import { computed } from 'vue'

/** 半小时粒度时间选择：小时 00-23，分钟只有 00 / 30（原生 time 控件无法限制分钟步进） */
const props = defineProps({
  modelValue: { type: String, default: '' },
  disabled: Boolean,
  placeholder: { type: String, default: '--:--' }
})
const emit = defineEmits(['update:modelValue', 'change'])

const HOURS = Array.from({ length: 24 }, (_, i) => String(i).padStart(2, '0'))
const MINUTES = ['00', '30']

const hh = computed(() => (props.modelValue || '').slice(0, 2))
const mm = computed(() => {
  const m = (props.modelValue || '').slice(3, 5)
  return m === '00' || m === '30' ? m : ''
})

function set(part, v) {
  const h = part === 'h' ? v : hh.value || '00'
  const m = part === 'm' ? v : mm.value || '00'
  const val = v === '' ? '' : `${h}:${m}`
  emit('update:modelValue', val)
  emit('change', val)
}
</script>

<template>
  <div class="tf" :class="{ disabled }">
    <select class="tf-sel" :value="hh" :disabled="disabled" @change="set('h', $event.target.value)">
      <option value="">{{ placeholder }}</option>
      <option v-for="h in HOURS" :key="h" :value="h">{{ h }}</option>
    </select>
    <span class="tf-colon">:</span>
    <select class="tf-sel tf-mm" :value="mm" :disabled="disabled" @change="set('m', $event.target.value)">
      <option value="">--</option>
      <option v-for="m in MINUTES" :key="m" :value="m">{{ m }}</option>
    </select>
  </div>
</template>

<style>
.tf {
  display: inline-flex; align-items: center; gap: 2px;
  height: 32px; padding: 0 6px; width: 100%;
  background: var(--surface-3); border: 1px solid var(--line); border-radius: 8px;
}
.tf.disabled { opacity: .6; cursor: not-allowed; }
.tf-sel, .tf-sel option {
  color-scheme: dark;
  background-color: var(--surface);
  color: var(--text);
}
[data-theme="light"] .tf-sel, [data-theme="light"] .tf-sel option { color-scheme: light; }
.tf-sel {
  flex: 1; min-width: 40px; height: 28px; border: 0; background: transparent;
  color: var(--text); font-size: var(--fs-sm); font-family: inherit; text-align: center;
  cursor: pointer; outline: none;
}
.tf-mm { flex: 0 0 52px; }
.tf-colon { color: var(--text-3); font-size: var(--fs-sm); }
</style>

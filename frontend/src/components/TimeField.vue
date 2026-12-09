<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import Icon from './Icon.vue'
import WheelColumn from './WheelColumn.vue'

/**
 * 单时间选择器（iOS 闹钟滚轮）：一个输入框 + 时/分两列滚轮浮层
 * - step=30：分钟只有 00/30（加班/调休）
 * - step=1：分钟 00-59（打卡时间）
 * - 浮层 Teleport 到 body + fixed，边缘自动翻转
 */
const props = defineProps({
  modelValue: { type: String, default: '' },
  step: { type: Number, default: 30 },
  disabled: Boolean,
  placeholder: { type: String, default: '--:--' },
  width: { type: String, default: '100%' }
})
const emit = defineEmits(['update:modelValue', 'change'])

const open = ref(false)
const root = ref(null)
const pop = ref(null)
const popStyle = ref({})

const HOURS = Array.from({ length: 24 }, (_, i) => String(i).padStart(2, '0'))
const MINUTES = computed(() => {
  const step = Math.min(Math.max(props.step, 1), 60)
  const out = []
  for (let m = 0; m < 60; m += step) out.push(String(m).padStart(2, '0'))
  return out
})
const hh = computed(() => (props.modelValue || '').slice(0, 2))
const mm = computed(() => (props.modelValue || '').slice(3, 5))
// 本地暂存，保证同一帧内先选时、再选分也能基于刚选的小时计算
const hhT = ref('')
const mmT = ref('')
watch(() => props.modelValue, (v) => {
  hhT.value = (v || '').slice(0, 2)
  mmT.value = (v || '').slice(3, 5)
}, { immediate: true })

function setHour(h) {
  const m = MINUTES.value.includes(mmT.value) ? mmT.value : MINUTES.value[0]
  hhT.value = h; mmT.value = m
  emitValue(`${h}:${m}`)
}
function setMinute(m) {
  const h = hhT.value || '00'
  hhT.value = h; mmT.value = m
  emitValue(`${h}:${m}`)
}
function emitValue(v) {
  emit('update:modelValue', v)
  emit('change', v)
}

function place() {
  const anchor = root.value
  if (!anchor) return
  const r = anchor.getBoundingClientRect()
  const gap = 6
  const w = (pop.value && pop.value.offsetWidth) || 200
  const h = (pop.value && pop.value.offsetHeight) || 240
  let left = r.left
  if (left + w > window.innerWidth - 8) left = Math.max(8, window.innerWidth - w - 8)
  let top = r.bottom + gap
  if (top + h > window.innerHeight - 8) {
    const up = r.top - h - gap
    top = up >= 8 ? up : Math.max(8, window.innerHeight - h - 8)
  }
  popStyle.value = { left: left + 'px', top: top + 'px' }
}

function toggle() {
  if (props.disabled) return
  open.value = !open.value
  if (open.value) {
    nextTick(() => {
      place()
      requestAnimationFrame(place)
    })
  }
}
function close() { open.value = false }

function onDoc(e) {
  if (!open.value) return
  if (root.value?.contains(e.target) || pop.value?.contains(e.target)) return
  close()
}
function onViewport() { if (open.value) place() }

onMounted(() => {
  document.addEventListener('mousedown', onDoc)
  window.addEventListener('scroll', onViewport, true)
  window.addEventListener('resize', onViewport)
})
onBeforeUnmount(() => {
  document.removeEventListener('mousedown', onDoc)
  window.removeEventListener('scroll', onViewport, true)
  window.removeEventListener('resize', onViewport)
})
watch(open, (v) => { if (v) nextTick(place) })
</script>

<template>
  <div ref="root" class="tf" :class="{ active: open, disabled }" :style="{ width }" @click="toggle">
    <Icon name="Clock" :size="14" class="tf-ico" />
    <span class="tf-txt" :class="{ ph: !modelValue }">{{ modelValue || placeholder }}</span>
  </div>

  <Teleport to="body">
    <div v-if="open" ref="pop" class="tf-pop" :style="popStyle">
      <div class="tf-col">
        <div class="tf-lb">时</div>
        <WheelColumn :model-value="hh" :options="HOURS" width="52px"
                     :item-height="32" label="小时" @change="setHour" />
      </div>
      <div class="tf-col tf-col-mm">
        <div class="tf-lb">分</div>
        <WheelColumn :model-value="mm" :options="MINUTES" width="52px"
                     :item-height="32" label="分钟" @change="setMinute" />
      </div>
    </div>
  </Teleport>
</template>

<style scoped>
.tf {
  display: flex; align-items: center; gap: 7px;
  height: var(--ctl-h); padding: 0 11px;
  background: var(--surface-3); border: 1px solid var(--line); border-radius: 8px;
  color: var(--text); font-size: var(--fs-sm); cursor: pointer;
  transition: border-color .15s, box-shadow .15s, background .15s;
}
.tf:hover { border-color: var(--line-strong); }
.tf.active { border-color: var(--accent); box-shadow: 0 0 0 3px var(--accent-soft); background: var(--surface); }
.tf.disabled { cursor: not-allowed; opacity: .6; }
.tf-ico { color: var(--text-3); flex: 0 0 auto; }
.tf.active .tf-ico { color: var(--accent-text); }
.tf-txt { flex: 1; min-width: 0; font-variant-numeric: tabular-nums; letter-spacing: .2px; }
.tf-txt.ph { color: var(--text-3); }
</style>

<style>
/* 浮层放在 body 上，样式不能 scoped */
.tf-pop {
  position: fixed; z-index: 900;
  display: flex; align-items: flex-start; gap: 4px; padding: 10px;
  background: var(--surface); border: 1px solid var(--line-strong); border-radius: 10px;
  box-shadow: var(--shadow-pop);
}
.tf-col { display: flex; flex-direction: column; min-width: 0; }
.tf-col-mm { border-left: 1px solid var(--line); padding-left: 4px; }
.tf-lb {
  font-size: 10px; color: var(--text-3); text-align: center;
  padding-bottom: 4px; letter-spacing: .5px;
}
</style>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import Icon from './Icon.vue'
import WheelColumn from './WheelColumn.vue'

/**
 * 时间范围选择器（iOS 闹钟滚轮）：一个输入框展示「开始 → 结束」，浮层内左右两组滚轮（时 / 分）
 * - 选中项固定在中间高亮带内，上下项渐隐；滚轮/拖动/方向键换值，松手吸附到整格
 * - 不自动排序：结束早于开始表示跨天（次日）
 * - 选完开始时间后自动滚动并聚焦结束列；仅当结束为空时才同步滚到同值，避免覆盖已填的结束时间
 */
const props = defineProps({
  start: { type: String, default: '' },
  end: { type: String, default: '' },
  step: { type: Number, default: 30 },
  disabled: Boolean,
  width: { type: String, default: '100%' },
  placeholder: { type: Array, default: () => ['开始时间', '结束时间'] },
  /** 结束后小时允许选 24:00（仅禁用时段这类“到当天结束”的场景使用） */
  allowEndOfDay: Boolean
})
const emit = defineEmits(['update:start', 'update:end', 'change'])

const open = ref(false)
const root = ref(null)
const pop = ref(null)
const popStyle = ref({})

const startH = ref(null), startM = ref(null), endH = ref(null), endM = ref(null)

const HOURS = Array.from({ length: 24 }, (_, i) => String(i).padStart(2, '0'))
/** 结束小时允许选 24:00（用于“到当天结束”的禁用时段） */
const END_HOURS = computed(() => (props.allowEndOfDay ? [...HOURS, '24'] : HOURS))
const MINUTES = computed(() => {
  const step = Math.min(Math.max(props.step, 1), 60)
  const out = []
  for (let m = 0; m < 60; m += step) out.push(String(m).padStart(2, '0'))
  return out
})
const sh = computed(() => (props.start || '').slice(0, 2))
const sm = computed(() => (props.start || '').slice(3, 5))
const eh = computed(() => (props.end || '').slice(0, 2))
const em = computed(() => (props.end || '').slice(3, 5))
const cross = computed(() => !!(props.start && props.end && props.end < props.start))

// 本地暂存，避免同一帧内连续选时/分读不到刚更新的值
const shT = ref(''), smT = ref(''), ehT = ref(''), emT = ref('')
/** 24:00 只有 00 分钟 */
const END_MINUTES = computed(() => (props.allowEndOfDay && ehT.value === '24' ? ['00'] : MINUTES.value))
watch(() => props.start, (v) => { shT.value = (v || '').slice(0, 2); smT.value = (v || '').slice(3, 5) }, { immediate: true })
watch(() => props.end, (v) => { ehT.value = (v || '').slice(0, 2); emT.value = (v || '').slice(3, 5) }, { immediate: true })

// 打开时结束时间本就为空，才允许开始时间带动结束滚轮；已有结束时间只聚焦不改值
const followEndWheel = ref(false)

function emitStart(v) { emit('update:start', v); emit('change', { start: v, end: props.end }) }
function emitEnd(v) { emit('update:end', v); emit('change', { start: props.start, end: v }) }

function followEnd(kind, val) {
  const target = kind === 'h' ? endH.value : endM.value
  nextTick(() => {
    if (followEndWheel.value) target?.scrollToValue(val)
    target?.focus()
  })
}

function setStartHour(h) {
  const m = MINUTES.value.includes(smT.value) ? smT.value : MINUTES.value[0]
  shT.value = h; smT.value = m
  emitStart(`${h}:${m}`)
  followEnd('h', h)
}
function setStartMin(m) {
  const h = shT.value || '00'
  shT.value = h; smT.value = m
  emitStart(`${h}:${m}`)
  followEnd('m', m)
}
function setEndHour(h) {
  const m = (h === '24' ? '00' : (MINUTES.value.includes(emT.value) ? emT.value : MINUTES.value[0]))
  ehT.value = h; emT.value = m
  emitEnd(`${h}:${m}`)
}
function setEndMin(m) {
  const h = ehT.value || '00'
  ehT.value = h; emT.value = m
  emitEnd(`${h}:${m}`)
}

function place() {
  const anchor = root.value
  if (!anchor) return
  const r = anchor.getBoundingClientRect()
  const gap = 8
  const w = (pop.value && pop.value.offsetWidth) || 344
  const h = (pop.value && pop.value.offsetHeight) || 300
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
    followEndWheel.value = !props.end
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
  <div ref="root" class="trp" :class="{ active: open, disabled }" :style="{ width }" @click="toggle">
    <Icon name="Clock" :size="14" class="trp-ico" />
    <span class="trp-txt" :class="{ ph: !start }">{{ start || placeholder[0] }}</span>
    <span class="trp-arrow">→</span>
    <span class="trp-txt" :class="{ ph: !end }">{{ end || placeholder[1] }}</span>
  </div>

  <Teleport to="body">
    <div v-if="open" ref="pop" class="trp-pop" :style="popStyle">
      <div class="trp-body">
        <div class="trp-col">
          <div class="trp-head">开始</div>
          <div class="trp-lists">
            <WheelColumn ref="startH" :model-value="sh" :options="HOURS" width="62px"
                         label="开始小时" @change="setStartHour" />
            <WheelColumn ref="startM" :model-value="sm" :options="MINUTES" width="62px"
                         label="开始分钟" @change="setStartMin" />
          </div>
        </div>

        <div class="trp-col">
          <div class="trp-head">结束</div>
          <div class="trp-lists">
            <WheelColumn ref="endH" :model-value="eh" :options="END_HOURS" width="62px"
                         label="结束小时" @change="setEndHour" />
            <WheelColumn ref="endM" :model-value="em" :options="END_MINUTES" width="62px"
                         label="结束分钟" @change="setEndMin" />
          </div>
        </div>
      </div>

      <div class="trp-foot">
        <span class="trp-hint" :class="{ warn: cross }">
          {{ cross ? '结束早于开始，按次日计算' : `按 ${step} 分钟为一跳` }}
        </span>
        <button type="button" class="btn btn-sm" @click="close">完成</button>
      </div>
    </div>
  </Teleport>
</template>

<style scoped>
.trp {
  display: flex; align-items: center; justify-content: center; gap: 10px;
  height: var(--ctl-h); padding: 0 12px;
  background: var(--surface-3); border: 1px solid var(--line); border-radius: 8px;
  color: var(--text); font-size: var(--fs-sm); cursor: pointer;
  transition: border-color .15s, box-shadow .15s, background .15s;
}
.trp:hover { border-color: var(--line-strong); }
.trp.active { border-color: var(--accent); box-shadow: 0 0 0 3px var(--accent-soft); background: var(--surface); }
.trp.disabled { cursor: not-allowed; opacity: .6; }
.trp-ico { color: var(--text-3); flex: 0 0 auto; }
.trp.active .trp-ico { color: var(--accent-text); }
.trp-txt { flex: 0 0 auto; min-width: 46px; text-align: center; font-variant-numeric: tabular-nums; letter-spacing: .2px; }
.trp-txt.ph { color: var(--text-3); }
.trp-arrow { color: var(--text-3); font-size: 12px; flex: 0 0 auto; }
</style>

<style>
.trp-pop {
  position: fixed; z-index: 900; width: 344px;
  background: var(--surface); border: 1px solid var(--line-strong); border-radius: 12px;
  box-shadow: var(--shadow-pop); overflow: hidden;
}
.trp-body { display: flex; }
.trp-col { flex: 1; min-width: 0; padding: 10px 10px 8px; }
.trp-col + .trp-col { border-left: 1px solid var(--line); }
.trp-head {
  font-size: 11px; color: var(--text-3); text-align: center;
  margin-bottom: 6px; letter-spacing: .5px;
}
.trp-lists { display: flex; gap: 4px; justify-content: center; }
.trp-foot {
  display: flex; align-items: center; justify-content: space-between;
  padding: 8px 12px; border-top: 1px solid var(--line);
}
.trp-hint { font-size: 11px; color: var(--text-3); }
.trp-hint.warn { color: var(--warn); }
</style>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'

/**
 * 滚轮列（iOS 闹钟风格）：中间固定高亮带，选中项居中加粗，上下渐隐
 * - 滚动吸附（scroll-snap）后停在整格，居中项即当前值
 * - 鼠标滚轮一次一格、方向键/Home/End 可选，点击任意项滚到中间
 * - 仅在值真正变化时向父级 emit('change', 值)，避免打开浮层就改数据
 */
const props = defineProps({
  modelValue: { type: String, default: '' },
  options: { type: Array, default: () => [] },
  itemHeight: { type: Number, default: 34 },
  rows: { type: Number, default: 5 },
  width: { type: String, default: '62px' },
  label: { type: String, default: '' }
})
const emit = defineEmits(['change'])

const list = ref(null)
const idx = ref(0)
let raf = 0
let settle = 0
let lockUntil = 0
// 平滑滚动目标：动画途中不按 scrollTop 提交，否则动画首帧会把旧值写回去
let animTarget = -1
let animDeadline = 0

const listH = computed(() => props.itemHeight * props.rows)
const clampIdx = (i) => Math.min(Math.max(i, 0), Math.max(props.options.length - 1, 0))

function scrollToIndex(i, smooth = false) {
  const el = list.value
  if (!el) return
  const top = clampIdx(i) * props.itemHeight
  if (smooth) {
    animTarget = clampIdx(i)
    animDeadline = performance.now() + 900
    el.scrollTo({ top, behavior: 'smooth' })
    return
  }
  animTarget = -1
  if (Math.abs(el.scrollTop - top) < 1) return
  el.scrollTop = top
}

function scrollToValue(v, smooth = true) {
  const i = props.options.indexOf(v)
  if (i < 0) return
  idx.value = i
  scrollToIndex(i, smooth)
}

function commit() {
  const v = props.options[idx.value]
  if (v === undefined || v === props.modelValue) return
  emit('change', v)
}

function onScroll() {
  const el = list.value
  if (!el) return
  cancelAnimationFrame(raf)
  raf = requestAnimationFrame(() => {
    const i = clampIdx(Math.round(el.scrollTop / props.itemHeight))
    if (animTarget >= 0) {
      if (i === animTarget) {
        idx.value = i
        animTarget = -1
      } else if (performance.now() < animDeadline) {
        // 还在滚向目标：高亮固定显示目标项，也不提交中间值
        idx.value = animTarget
        clearTimeout(settle)
        return
      } else {
        animTarget = -1
        idx.value = i
      }
    } else {
      idx.value = i
    }
    clearTimeout(settle)
    settle = setTimeout(commit, 140)
  })
}

function pick(i) {
  idx.value = clampIdx(i)
  scrollToIndex(idx.value, true)
  commit()
  list.value?.focus({ preventScroll: true })
}

function stepBy(d) {
  const i = clampIdx(idx.value + d)
  if (i === idx.value) return
  idx.value = i
  scrollToIndex(i, true)
  commit()
}

function onWheel(e) {
  if (Math.abs(e.deltaY) < 1) return
  e.preventDefault()
  const now = Date.now()
  if (now < lockUntil) return
  lockUntil = now + 80
  stepBy(e.deltaY > 0 ? 1 : -1)
}

function onKeydown(e) {
  if (e.key === 'ArrowDown') { e.preventDefault(); stepBy(1) }
  else if (e.key === 'ArrowUp') { e.preventDefault(); stepBy(-1) }
  else if (e.key === 'Home') { e.preventDefault(); pick(0) }
  else if (e.key === 'End') { e.preventDefault(); pick(props.options.length - 1) }
}

function focus() { list.value?.focus({ preventScroll: true }) }
defineExpose({ scrollToValue, focus })

watch(() => props.modelValue, (v) => {
  const i = props.options.indexOf(v)
  if (i < 0 || i === idx.value) return
  idx.value = i
  scrollToIndex(i, false)
}, { immediate: true })

watch(() => props.options, () => {
  const i = props.options.indexOf(props.modelValue)
  idx.value = i >= 0 ? i : clampIdx(idx.value)
  scrollToIndex(idx.value, false)
})

onMounted(() => {
  const i = props.options.indexOf(props.modelValue)
  if (i >= 0) idx.value = i
  // 浮层刚挂载时布局未稳定，下一帧再对齐
  requestAnimationFrame(() => scrollToIndex(idx.value, false))
})

onBeforeUnmount(() => {
  cancelAnimationFrame(raf)
  clearTimeout(settle)
})
</script>

<template>
  <div class="wc" :style="{ width, '--wc-item': itemHeight + 'px', '--wc-h': listH + 'px' }">
    <div class="wc-band"></div>
    <div ref="list" class="wc-list" tabindex="0" role="listbox"
         :aria-label="label || undefined" @scroll="onScroll" @wheel="onWheel" @keydown="onKeydown">
      <button v-for="(o, i) in options" :key="o" type="button" class="wc-opt"
              role="option" :aria-selected="i === idx" :class="{ on: i === idx }"
              @mousedown.prevent @click="pick(i)">{{ o }}</button>
    </div>
  </div>
</template>

<style scoped>
.wc {
  position: relative;
  --wc-item: 34px;
  --wc-h: 170px;
  flex: 0 0 auto;
}
.wc-band {
  position: absolute; left: 0; right: 0; top: 50%;
  height: var(--wc-item); transform: translateY(-50%);
  background: var(--surface-3); border: 1px solid var(--line);
  border-radius: 10px; pointer-events: none;
  transition: border-color .15s, box-shadow .15s;
}
.wc:focus-within .wc-band {
  border-color: var(--accent);
  box-shadow: 0 0 0 2px var(--accent-soft);
}
.wc-list {
  position: relative; z-index: 1;
  height: var(--wc-h);
  padding: calc((var(--wc-h) - var(--wc-item)) / 2) 0;
  overflow-y: auto; overscroll-behavior: contain;
  scroll-snap-type: y mandatory;
  scrollbar-width: none;
  outline: none; border-radius: 10px;
  -webkit-mask-image: linear-gradient(to bottom,
    transparent 0, rgba(0, 0, 0, .18) 12%, #000 34%, #000 66%, rgba(0, 0, 0, .18) 88%, transparent 100%);
  mask-image: linear-gradient(to bottom,
    transparent 0, rgba(0, 0, 0, .18) 12%, #000 34%, #000 66%, rgba(0, 0, 0, .18) 88%, transparent 100%);
}
.wc-list::-webkit-scrollbar { display: none; }
.wc-opt {
  display: flex; align-items: center; justify-content: center;
  width: 100%; height: var(--wc-item);
  border: none; background: transparent;
  color: var(--text-2); font-size: 13px;
  font-variant-numeric: tabular-nums; letter-spacing: .2px;
  cursor: pointer; user-select: none;
  scroll-snap-align: center;
  transition: color .15s;
}
.wc-opt:hover { color: var(--text); }
.wc-opt.on { color: var(--accent-text); font-size: 15px; font-weight: 600; }
</style>

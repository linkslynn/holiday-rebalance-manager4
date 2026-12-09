<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'

/**
 * 统一信息提示气泡（无 UI 库的原生实现）
 * - Teleport 到 body，绝不被 Tabs / 表格 / 滚动容器裁切
 * - position: fixed + getBoundingClientRect 定位，基于触发元素而非父容器
 * - 靠近屏幕边缘自动翻转（上/下/左/右）
 * - z-index 使用 --z-float，永远在最顶层
 */
const props = defineProps({
  content: { type: String, default: '' },
  maxWidth: { type: Number, default: 300 },
  placement: { type: String, default: 'bottom' },  // bottom | top | left | right
  icon: { type: String, default: 'i' }
})

const open = ref(false)
const pinned = ref(false)   // 点击问号后保持显示，点空白解除
const trigger = ref(null)
const bubble = ref(null)
const pos = ref({ left: 0, top: 0, placement: 'bottom' })

const show = () => {
  if (!props.content) return
  open.value = true
  nextTick(place)
}
/** 鼠标移出：仅在未固定时收起 */
const hideSoft = () => { if (!pinned.value) open.value = false }
/** 点击问号：固定/取消固定 */
function togglePin() {
  if (pinned.value) { pinned.value = false; open.value = false; return }
  pinned.value = true
  open.value = true
  nextTick(place)
}

function place() {
  const t = trigger.value
  const b = bubble.value
  if (!t || !b) return
  const tr = t.getBoundingClientRect()
  const bw = b.offsetWidth
  const bh = b.offsetHeight
  const gap = 8
  const pad = 8
  const vw = window.innerWidth
  const vh = window.innerHeight

  let placement = props.placement
  // 垂直方向翻转：下方空间不足则改向上
  if (placement === 'bottom' && tr.bottom + gap + bh > vh - pad) placement = 'top'
  if (placement === 'top' && tr.top - gap - bh < pad) placement = 'bottom'
  // 水平方向翻转：右侧空间不足则改向左
  if (placement === 'right' && tr.right + gap + bw > vw - pad) placement = 'left'
  if (placement === 'left' && tr.left - gap - bw < pad) placement = 'right'

  let left, top
  if (placement === 'bottom' || placement === 'top') {
    left = tr.left + tr.width / 2 - bw / 2
    top = placement === 'bottom' ? tr.bottom + gap : tr.top - gap - bh
  } else {
    top = tr.top + tr.height / 2 - bh / 2
    left = placement === 'right' ? tr.right + gap : tr.left - gap - bw
  }
  // 最后再夹一次，保证完全在视口内
  left = Math.min(Math.max(pad, left), vw - bw - pad)
  top = Math.min(Math.max(pad, top), vh - bh - pad)

  pos.value = { left, top, placement }
}

const hide = () => { open.value = false; pinned.value = false }

function onDocDown(e) {
  if (!open.value) return
  if (trigger.value?.contains(e.target)) return
  if (bubble.value?.contains(e.target)) return
  hide()
}
function onKey(e) { if (e.key === 'Escape') hide() }

/** 滚动/缩放：固定的气泡跟随锚点重新定位；未固定的直接收起 */
let reposPending = false
function onScrollResize() {
  if (!open.value) return
  if (!pinned.value) { hide(); return }
  if (reposPending) return
  reposPending = true
  requestAnimationFrame(() => { reposPending = false; place() })
}

onMounted(() => {
  document.addEventListener('mousedown', onDocDown)
  document.addEventListener('keydown', onKey)
  window.addEventListener('resize', onScrollResize)
  window.addEventListener('scroll', onScrollResize, true)
})
onBeforeUnmount(() => {
  document.removeEventListener('mousedown', onDocDown)
  document.removeEventListener('keydown', onKey)
  window.removeEventListener('resize', onScrollResize)
  window.removeEventListener('scroll', onScrollResize, true)
})

const style = computed(() => ({
  position: 'fixed',
  left: pos.value.left + 'px',
  top: pos.value.top + 'px',
  maxWidth: Math.min(props.maxWidth, 280) + 'px',
  zIndex: 'var(--z-float)'
}))
</script>

<template>
  <span class="it-wrap">
    <button ref="trigger" type="button" class="it-icon"
            :aria-label="'说明：' + content"
            @mouseenter="show" @mouseleave="hideSoft" @focus="show" @click.stop="togglePin">{{ icon }}</button>
    <teleport to="body">
      <div v-if="open" ref="bubble" class="it-bubble" :style="style" @mouseenter="show">
        {{ content }}
      </div>
    </teleport>
  </span>
</template>

<style scoped>
.it-wrap { display: inline-flex; align-items: center; vertical-align: middle; }
.it-icon {
  position: relative;
  width: 17px; height: 17px; padding: 0;
  display: inline-flex; align-items: center; justify-content: center;
  border-radius: 50%; border: 1px solid var(--line-strong);
  background: var(--surface-3); color: var(--text-3);
  font-size: 10px; font-style: italic; font-weight: 700;
  cursor: help; flex: 0 0 17px;
  transition: color .12s, border-color .12s;
}
/* 扩大可悬停区域，但不放大视觉尺寸 */
.it-icon::after { content: ''; position: absolute; inset: -5px; border-radius: 50%; }
.it-icon:hover, .it-icon:focus-visible {
  color: var(--accent-text); border-color: var(--accent); outline: none;
}
</style>

<style>
.it-bubble {
  padding: 7px 10px;
  background: var(--surface); color: var(--text-2);
  border: 1px solid var(--line-strong); border-radius: 7px;
  box-shadow: var(--shadow-pop);
  font-size: 11.5px; line-height: 1.55;
  text-align: left; white-space: pre-line;
  word-break: break-word;
  pointer-events: auto;
}
</style>

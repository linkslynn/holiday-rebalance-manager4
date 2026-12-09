<script setup>
import { computed, nextTick, onActivated, ref } from 'vue'
import Icon from './Icon.vue'

const props = defineProps({
  data: { type: Array, default: () => [] },   // [{label, v, detail?:[{name,v}]}]
  height: { type: Number, default: 280 },
  color: { type: String, default: 'var(--accent)' },
  unit: { type: String, default: 'h' },
  maxVisible: { type: Number, default: 10 },
  full: Boolean
})

const hover = ref(-1)
// keep-alive 场景：标签切回来时强制重算一次尺寸并重绘，避免隐藏期间 SVG 尺寸为 0 导致变形
const redrawTick = ref(0)
onActivated(() => {
  nextTick(() => {
    redrawTick.value++
    if (typeof window !== 'undefined') void window.innerWidth
  })
})
const fullscreen = ref(false)
const tip = ref({ x: 0, y: 0 })

function onEnter(e, i) {
  hover.value = i
  moveTip(e)
}
function moveTip(e) {
  const pad = 14
  const w = 240, h = 160
  let x = e.clientX + pad
  let y = e.clientY + pad
  if (x + w > window.innerWidth - 8) x = e.clientX - w - pad
  if (y + h > window.innerHeight - 8) y = e.clientY - h - pad
  tip.value = { x, y }
}

// 每个分类的最小宽度，保证斜排标签可读；分类多时靠容器横向滚动
const BAR_W = 86
const PAD_L = 72
const PAD_R = 16
const PAD_T = 26

const innerW = computed(() => {
  redrawTick.value   // 依赖：标签激活时重新计算
  const need = props.data.length * BAR_W + PAD_L + PAD_R
  // 分类少（≤ maxVisible）时按容器宽度铺满；多时保留最小宽度并横向滚动
  return props.data.length <= props.maxVisible ? Math.max(props.full ? 1200 : 720, need) : need
})
const padB = 112
const ih = computed(() => props.height - PAD_T - padB)
const max = computed(() => Math.max(1, ...props.data.map(d => Number(d.v) || 0)) * 1.18)
const step = computed(() => (innerW.value - PAD_L - PAD_R) / Math.max(1, props.data.length))
const bw = computed(() => Math.min(step.value * 0.5, 46))
const extra = computed(() => Math.max(0, props.data.length - props.maxVisible))

function label(d) {
  const s = String(d.label || '未设置')
  return s.length > 8 ? s.slice(0, 8) + '…' : s
}
function barX(i) { return PAD_L + step.value * i + (step.value - bw.value) / 2 }
function barY(d) { return PAD_T + ih.value - (Number(d.v) / max.value) * ih.value }
function barH(d) { return Math.max(2, (Number(d.v) / max.value) * ih.value) }
function cx(i) { return PAD_L + step.value * i + step.value / 2 }
</script>

<template>
  <div class="bc-wrap">
    <div class="bc-tools">
      <span v-if="extra" class="xs muted">默认展示前 {{ maxVisible }} 个，共 {{ data.length }} 个，可横向滚动</span>
      <button v-if="!full" class="btn-reset" :title="`全屏查看 ${data.length} 个分类`" @click="fullscreen = true">
        <Icon name="zoom" :size="14" />全屏
      </button>
    </div>

    <div class="chart-scroll" :style="{ '--chart-min-width': innerW + 'px' }">
      <svg :viewBox="`0 0 ${innerW} ${height}`" class="bar-chart"
           :style="{ width: '100%', height: 'auto', display: 'block',
                    minWidth: (data.length > maxVisible ? innerW : 0) + 'px' }">
        <line :x1="PAD_L" :x2="innerW - PAD_R" :y1="PAD_T + ih" :y2="PAD_T + ih" stroke="var(--line-strong)" />

        <g v-for="(d, i) in data" :key="i"
           @mouseenter="onEnter($event, i)" @mousemove="moveTip($event)" @mouseleave="hover = -1">
          <rect :x="PAD_L + step * i" :y="PAD_T" :width="step" :height="ih" fill="transparent" />
          <rect :x="barX(i)" :y="barY(d)" :width="bw" :height="barH(d)" rx="6" :fill="d.color || color"
                :opacity="hover === -1 || hover === i ? 1 : .45" style="transition: opacity .16s">
          </rect>
          <text :x="cx(i)" :y="barY(d) - 8" text-anchor="middle" font-size="11" fill="var(--text-2)">
            {{ d.v }}
          </text>
          <!-- 横轴名称斜向展示，避免长岗位名互相压字 -->
          <text :x="cx(i)" :y="PAD_T + ih + 18" text-anchor="end" font-size="11" fill="var(--text-3)"
                :transform="`rotate(-30 ${cx(i)} ${PAD_T + ih + 18})`">
            {{ label(d) }}
          </text>
        </g>
      </svg>
    </div>

    <teleport to="body">
    <div v-if="hover >= 0 && data[hover]" class="chart-tip"
         :style="{ display: 'block', position: 'fixed', left: tip.x + 'px', top: tip.y + 'px',
                   opacity: 1, transform: 'none', zIndex: 90 }">
      <div class="tip-title">{{ data[hover].label }}</div>
      <div class="tip-row"><span>折算时长</span><b>{{ data[hover].v }} {{ unit }}</b></div>
      <div v-for="(m, i) in (data[hover].detail || [])" :key="i" class="tip-row">
        <span>{{ m.name }}</span><b>{{ m.v }} {{ unit }}</b>
      </div>
      <div v-if="!(data[hover].detail || []).length" class="tip-row muted">
        <span>暂无成员明细</span><b>—</b>
      </div>
    </div>
    </teleport>

    <!-- 全屏查看：同一组件递归渲染，放大尺寸、不滚动 -->
    <teleport v-if="fullscreen" to="body">
      <div class="chart-fullscreen">
        <div class="cf-head">
          <div class="card-title">岗位加班分布 <span class="card-sub">共 {{ data.length }} 个分类</span></div>
          <button class="btn" @click="fullscreen = false"><Icon name="close" :size="16" />关闭</button>
        </div>
        <div class="cf-body">
          <BarChart :data="data" :height="560" :color="color" :unit="unit" full />
        </div>
      </div>
    </teleport>
  </div>
</template>

<style>
.bc-wrap { position: relative; }
.bc-tools { display: flex; align-items: center; justify-content: flex-end; gap: 10px; padding: 0 2px 6px; }
.bc-wrap .chart-tip { pointer-events: none; z-index: var(--z-float); transition: none; }
</style>

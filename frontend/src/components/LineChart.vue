<script setup>
import { computed, nextTick, onActivated, ref, watch } from 'vue'

/**
 * 手写 SVG 折线图（不依赖任何图表库）
 * - 直线段连接，绝不产生超出真实数据上下限的假波峰
 * - 线下方半透明渐变面积
 * - Y 轴整数刻度（动态 nicify），浅色虚线网格
 * - 数据锚点圆点 + 悬停十字准星 + 浮层提示
 */
const props = defineProps({
  series: { type: Array, default: () => [] },   // [{name, color, data:[{label,v}]}]
  height: { type: Number, default: 300 },
  unit: { type: String, default: 'h' }
})

const W = 900
const P = { l: 52, r: 22, t: 18, b: 34 }
const hover = ref(-1)
const redrawTick = ref(0)
onActivated(() => {
  nextTick(() => {
    redrawTick.value++
    if (typeof window !== 'undefined') void window.innerWidth
  })
})

const n = computed(() => (props.series[0]?.data.length) || 0)
const ih = computed(() => props.height - P.t - P.b)
const iw = computed(() => { redrawTick.value; return W - P.l - P.r })

/** 取一个“好看的”整数步长，使刻度落在 1/2/2.5/5/10 的整倍数上 */
function niceStep(raw) {
  if (raw <= 0) return 1
  const mag = Math.pow(10, Math.floor(Math.log10(raw)))
  const norm = raw / mag
  const mult = norm <= 1 ? 1 : norm <= 2 ? 2 : norm <= 2.5 ? 2.5 : norm <= 5 ? 5 : 10
  return mult * mag
}
const rawMax = computed(() => {
  const all = props.series.flatMap(s => s.data.map(d => Number(d.v) || 0))
  return Math.max(0, ...all)
})
const step = computed(() => niceStep(rawMax.value / 4 || 1))
const max = computed(() => Math.max(step.value, Math.ceil(rawMax.value / step.value) * step.value))
const ticks = computed(() => {
  const out = []
  for (let v = 0; v <= max.value + 0.0001; v += step.value) out.push(Math.round(v * 100) / 100)
  return out
})

const xi = i => P.l + (n.value === 1 ? iw.value / 2 : (i * iw.value) / (n.value - 1))
const yi = v => P.t + ih.value - ((Number(v) || 0) / max.value) * ih.value
const baseline = computed(() => yi(0))

/** 直线段折线：绝不越界，也不会有夸张的假波峰 */
function polyline(pts) {
  if (!pts.length) return ''
  return pts.map((p, i) => `${i ? 'L' : 'M'}${p[0].toFixed(1)},${p[1].toFixed(1)}`).join(' ')
}
function areaPath(pts) {
  if (!pts.length) return ''
  const base = baseline.value.toFixed(1)
  return polyline(pts) + ` L${pts[pts.length - 1][0].toFixed(1)},${base} L${pts[0][0].toFixed(1)},${base} Z`
}

const paths = computed(() => props.series.map((s, i) => {
  const pts = s.data.map((d, k) => [xi(k), yi(d.v)])
  return {
    name: s.name,
    color: s.color,
    d: polyline(pts),
    area: areaPath(pts),
    pts,
    gid: `lc-grad-${i}-${s.color ? s.color.replace(/[^a-zA-Z0-9]/g, '') : i}`
  }
}))

const labels = computed(() => (props.series[0]?.data || []).map(d => d.label))
const hoverIdx = computed(() => (hover.value >= 0 && hover.value < n.value ? hover.value : -1))
const hasData = computed(() => n.value > 0)
const stepX = computed(() => (n.value > 1 ? iw.value / (n.value - 1) : iw.value))

const mouse = ref({ x: 0, y: 0 })

let rafPending = false
function onMove(e) {
  const box = e.currentTarget.getBoundingClientRect()
  if (!box.width) return
  mouse.value = { x: e.clientX, y: e.clientY }
  const x = ((e.clientX - box.left) / box.width) * W
  const idx = Math.round((x - P.l) / (stepX.value || 1))
  hover.value = Math.max(0, Math.min(n.value - 1, idx))   // 十字线吸附最近点
  // 卡片位置每帧跟随鼠标（rAF 节流，避免高频 mousemove 堆积 DOM 写入）
  if (!rafPending) {
    rafPending = true
    requestAnimationFrame(() => {
      rafPending = false
      placeTip()
    })
  }
}

/* ---------------- 浮层提示（Teleport + fixed，不被裁切） ---------------- */
const tip = ref({ x: 0, y: 0 })
const tipEl = ref(null)
function placeTip() {
  if (hoverIdx.value < 0) return
  const el = tipEl.value
  if (!el) return
  const w = el.offsetWidth
  const h = el.offsetHeight
  const gap = 14
  let x = mouse.value.x + gap          // 鼠标右下方
  let y = mouse.value.y + gap
  if (x + w > window.innerWidth - 8) x = mouse.value.x - w - gap    // 右侧放不下 → 左翻
  if (y + h > window.innerHeight - 8) y = mouse.value.y - h - gap   // 下方放不下 → 上翻
  x = Math.max(8, x)
  y = Math.max(8, y)
  // 仅在坐标变化时更新，减少高频 mousemove 的 DOM 写入
  if (tip.value.x !== x || tip.value.y !== y) tip.value = { x, y }
}
// 悬停下标变化时重算浮层位置
watch(hover, () => nextTick(placeTip))
</script>

<template>
  <div class="lc-wrap" style="position:relative">
    <svg :viewBox="`0 0 ${W} ${height}`" class="line-chart"
         style="width:100%;height:auto;display:block;overflow:visible"
         @mousemove="onMove" @mouseleave="hover = -1">
      <defs>
        <linearGradient v-for="(p, i) in paths" :id="p.gid" :key="'g' + i" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" :stop-color="p.color" stop-opacity="0.28" />
          <stop offset="100%" :stop-color="p.color" stop-opacity="0.02" />
        </linearGradient>
      </defs>

      <!-- 网格 + Y 轴刻度 -->
      <g v-for="(t, i) in ticks" :key="'g' + i">
        <line :x1="P.l" :x2="W - P.r" :y1="yi(t)" :y2="yi(t)"
              stroke="var(--line)" stroke-width="1" stroke-dasharray="3 5" opacity=".7" />
        <text :x="P.l - 10" :y="yi(t) + 4" text-anchor="end" font-size="11" fill="var(--text-3)">{{ t }}</text>
      </g>

      <!-- 面积渐变 -->
      <path v-for="(p, i) in paths" :key="'a' + i" :d="p.area" :fill="`url(#${p.gid})`" />

      <!-- 十字准星 -->
      <g v-if="hoverIdx >= 0">
        <line :x1="xi(hoverIdx)" :x2="xi(hoverIdx)" :y1="P.t" :y2="P.t + ih"
              stroke="var(--line-strong)" stroke-width="1" stroke-dasharray="3 4" />
        <line v-for="(p, i) in paths" :key="'hl' + i"
              :x1="P.l" :x2="xi(hoverIdx)" :y1="p.pts[hoverIdx][1]" :y2="p.pts[hoverIdx][1]"
              stroke="var(--line-strong)" stroke-width="1" stroke-dasharray="3 4" opacity=".55" />
      </g>

      <!-- 折线 -->
      <path v-for="(p, i) in paths" :key="'p' + i" :d="p.d" fill="none" :stroke="p.color"
            stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" />

      <!-- 数据锚点 -->
      <template v-for="(p, si) in paths" :key="'d' + si">
        <circle v-for="(pt, pi) in p.pts" :key="pi"
                :cx="pt[0]" :cy="pt[1]"
                :r="hoverIdx === pi ? 5 : 2.6"
                :fill="hoverIdx === pi ? p.color : 'var(--surface)'"
                :stroke="p.color" stroke-width="2" />
      </template>

      <!-- 悬停高亮光晕 -->
      <template v-if="hoverIdx >= 0">
        <circle v-for="(p, i) in paths" :key="'h' + i" v-show="p.pts[hoverIdx]"
                :cx="p.pts[hoverIdx][0]" :cy="p.pts[hoverIdx][1]" r="6.5"
                :fill="p.color" opacity=".22" />
      </template>

      <!-- X 轴 -->
      <text v-for="(l, i) in labels" :key="'l' + i" :x="xi(i)" :y="height - 12"
            text-anchor="middle" font-size="11" fill="var(--text-3)">{{ l }}</text>
    </svg>

    <teleport to="body">
      <div v-if="hasData && hoverIdx >= 0" ref="tipEl" class="lc-tip"
           :style="{ left: tip.x + 'px', top: tip.y + 'px' }">
        <div class="lc-tip-title">{{ labels[hoverIdx] }}</div>
        <div v-for="(p, i) in paths" :key="'r' + i" class="lc-tip-row">
          <span><i :style="{ background: p.color }"></i>{{ p.name }}</span>
          <b>{{ ((series[i] && series[i].data[hoverIdx]) || {}).v || 0 }} {{ unit }}</b>
        </div>
      </div>
    </teleport>

    <div v-if="!hasData" class="chart-empty">
      <span class="xs muted">该区间暂无数据</span>
    </div>
  </div>
</template>

<style>
.lc-wrap .chart-empty {
  position: absolute; inset: 0; display: flex; align-items: center; justify-content: center;
  pointer-events: none;
}
.lc-tip {
  position: fixed; z-index: var(--z-float);
  min-width: 152px; padding: 9px 11px;
  background: rgba(24, 28, 34, .86);
  border: 1px solid rgba(120, 140, 180, .28);
  border-radius: 8px;
  box-shadow: 0 10px 28px rgba(0, 0, 0, .45);
  -webkit-backdrop-filter: blur(4px); backdrop-filter: blur(4px);
  font-size: 12px; color: var(--text-2); pointer-events: none;
  transition: left .04s linear, top .04s linear;
}
.lc-tip-title {
  font-size: 12px; color: var(--text); font-weight: 600;
  padding-bottom: 6px; margin-bottom: 6px; border-bottom: 1px solid var(--line);
}
.lc-tip-row { display: flex; align-items: center; justify-content: space-between; gap: 14px; padding: 2px 0; }
.lc-tip-row i { display: inline-block; width: 8px; height: 8px; border-radius: 50%; margin-right: 6px; }
.lc-tip-row b { color: var(--text); font-variant-numeric: tabular-nums; }
</style>

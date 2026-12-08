<script setup>
import { computed, ref } from 'vue'

/**
 * 手写 SVG 环形图
 * 交互要点：不依赖 path 的 mouseenter/mouseleave（扇区放大会导致命中区抖动 → 疯狂闪烁），
 * 改为在整个 SVG 上监听 mousemove，用极坐标（半径 + 角度）判定命中扇区，命中区域恒定。
 */
const props = defineProps({
  data: { type: Array, default: () => [] },  // [{name, v, color?}]
  size: { type: Number, default: 260 }
})

const hover = ref(-1)
const svgEl = ref(null)

const CX = 130, CY = 130, R_OUT = 92, R_IN = 62
const TOL = 6                     // 内外半径容差，避免贴边丢事件

const total = computed(() => props.data.reduce((a, d) => a + Number(d.v || 0), 0) || 1)
const palette = ['var(--accent)', 'var(--warn)', 'var(--info)', 'var(--blue)', 'var(--violet)', 'var(--danger)', 'var(--text-3)']

const arcs = computed(() => {
  let acc = 0
  return props.data.map((d, i) => {
    const frac = Number(d.v || 0) / total.value
    const f0 = acc
    acc += frac
    const f1 = acc
    const a0 = f0 * Math.PI * 2 - Math.PI / 2
    const a1 = f1 * Math.PI * 2 - Math.PI / 2
    const large = a1 - a0 > Math.PI ? 1 : 0
    const p = (rad, ang) => [CX + rad * Math.cos(ang), CY + rad * Math.sin(ang)]
    const [x0, y0] = p(R_OUT, a0), [x1, y1] = p(R_OUT, a1)
    const [x2, y2] = p(R_IN, a1), [x3, y3] = p(R_IN, a0)
    return {
      name: d.name,
      v: d.v,
      pctv: Math.round(frac * 1000) / 10,
      color: d.color || palette[i % palette.length],
      d: `M${x0},${y0} A${R_OUT},${R_OUT} 0 ${large} 1 ${x1},${y1} L${x2},${y2} A${R_IN},${R_IN} 0 ${large} 0 ${x3},${y3} Z`,
      f0, f1,
      i
    }
  })
})

let rafPending = false
let pending = null

function onMove(e) {
  pending = e
  if (rafPending) return
  rafPending = true
  requestAnimationFrame(() => {
    rafPending = false
    const evt = pending
    if (!evt) return
    hitTest(evt)
  })
}

function hitTest(e) {
  const el = svgEl.value
  if (!el) return
  const box = el.getBoundingClientRect()
  if (!box.width || !box.height) return
  // 视口坐标 → viewBox 坐标（viewBox 为 260×260，等比缩放）
  const x = ((e.clientX - box.left) / box.width) * 260
  const y = ((e.clientY - box.top) / box.height) * 260
  const dx = x - CX
  const dy = y - CY
  const rad = Math.hypot(dx, dy)

  // 1) 半径命中判定（含容差，且圆心空白区不算）
  if (rad < R_IN - TOL || rad > R_OUT + TOL) {
    if (hover.value !== -1) hover.value = -1
    return
  }
  // 2) 角度命中判定
  let t = Math.atan2(dy, dx) + Math.PI / 2      // 以 12 点方向为 0
  if (t < 0) t += Math.PI * 2
  const frac = t / (Math.PI * 2)
  const hit = arcs.value.findIndex(a => frac >= a.f0 && frac < a.f1)
  const idx = hit >= 0 ? hit : (arcs.value.length ? arcs.value.length - 1 : -1)
  if (hover.value !== idx) hover.value = idx
}

function onLeave() { hover.value = -1 }
</script>

<template>
  <div class="donut-wrap">
    <svg ref="svgEl" viewBox="0 0 260 260" class="donut-chart"
         style="width:100%;max-width:260px;height:auto;overflow:visible"
         @mousemove="onMove" @mouseleave="onLeave">
      <!-- 扇区：只做绘制，不接收鼠标事件（命中由 svg 统一极坐标判定） -->
      <g v-for="a in arcs" :key="a.i" class="seg" :class="{ on: hover === a.i }">
        <path :d="a.d" :fill="a.color" style="pointer-events:none" />
      </g>

      <!-- 中心文字：必须穿透鼠标事件 -->
      <g style="pointer-events:none">
        <text :x="CX" y="120" text-anchor="middle" font-size="12" fill="var(--text-3)">
          {{ hover >= 0 ? arcs[hover].name : '合计' }}
        </text>
        <text :x="CX" y="146" text-anchor="middle" font-size="20" font-weight="700" fill="var(--text)">
          {{ hover >= 0 ? arcs[hover].v : total }}
        </text>
        <text :x="CX" y="166" text-anchor="middle" font-size="11" fill="var(--text-3)">
          {{ hover >= 0 ? arcs[hover].pctv + '%' : '小时' }}
        </text>
      </g>
    </svg>

    <div class="donut-legend">
      <div v-for="a in arcs" :key="a.i" class="donut-leg-row" :class="{ on: hover === a.i }"
           @mouseenter="hover = a.i" @mouseleave="onLeave">
        <i :style="{ background: a.color }"></i>
        <span class="sm donut-leg-name">{{ a.name }}</span>
        <b class="tabnum sm">{{ a.v }}</b>
        <span class="xs muted donut-leg-pct">{{ a.pctv }}%</span>
      </div>
    </div>
  </div>
</template>

<style>
.donut-wrap { display: flex; gap: 18px; align-items: center; flex-wrap: wrap; }

/* 高亮：只用 opacity + scale，平滑过渡，scene 不重绘 */
.donut-chart .seg {
  transform-box: view-box;
  transform-origin: 130px 130px;
  transition: opacity .18s ease-out, transform .18s ease-out;
}
.donut-chart .seg path { transition: opacity .18s ease-out; }
.donut-chart .seg { opacity: 1; }
.donut-chart .seg.on { transform: scale(1.035); }
.donut-chart:hover .seg:not(.on) path { opacity: .45; }

.donut-legend { display: flex; flex-direction: column; gap: 6px; min-width: 220px; flex: 1; }
.donut-leg-row {
  display: flex; align-items: center; gap: 8px;
  padding: 3px 6px; border-radius: 6px; cursor: pointer;
  transition: background .12s;
}
.donut-leg-row:hover, .donut-leg-row.on { background: var(--surface-3); }
.donut-leg-row i { width: 8px; height: 8px; border-radius: 50%; display: inline-block; flex: 0 0 8px; }
.donut-leg-name { flex: 1; }
.donut-leg-pct { width: 44px; text-align: right; }
</style>

<script setup>
import { computed, ref } from 'vue'

const props = defineProps({
  data: { type: Array, default: () => [] },  // [{name, v, color?}]
  size: { type: Number, default: 260 }
})

const hover = ref(-1)
const total = computed(() => props.data.reduce((a, d) => a + Number(d.v || 0), 0) || 1)
const palette = ['var(--accent)', 'var(--warn)', 'var(--info)', 'var(--blue)', 'var(--violet)', 'var(--danger)', 'var(--text-3)']

const arcs = computed(() => {
  let acc = 0
  const cx = 130, cy = 130, R = 92, r = 62
  return props.data.map((d, i) => {
    const frac = Number(d.v || 0) / total.value
    const a0 = acc * Math.PI * 2 - Math.PI / 2
    acc += frac
    const a1 = acc * Math.PI * 2 - Math.PI / 2
    const large = a1 - a0 > Math.PI ? 1 : 0
    const p = (rad, ang) => [cx + rad * Math.cos(ang), cy + rad * Math.sin(ang)]
    const [x0, y0] = p(R, a0), [x1, y1] = p(R, a1)
    const [x2, y2] = p(r, a1), [x3, y3] = p(r, a0)
    return {
      name: d.name, v: d.v, pctv: Math.round(frac * 1000) / 10,
      color: d.color || palette[i % palette.length],
      d: `M${x0},${y0} A${R},${R} 0 ${large} 1 ${x1},${y1} L${x2},${y2} A${r},${r} 0 ${large} 0 ${x3},${y3} Z`,
      i
    }
  })
})
</script>

<template>
  <div class="donut-wrap">
    <svg viewBox="0 0 260 260" class="donut-chart" style="width:100%;max-width:260px;height:auto">
      <g v-for="a in arcs" :key="a.i" class="seg" :class="{ on: hover === a.i }"
         @mouseenter="hover = a.i" @mouseleave="hover = -1" style="cursor:pointer">
        <path :d="a.d" :fill="a.color" :opacity="hover === -1 || hover === a.i ? 1 : .4" />
      </g>
      <text x="130" y="124" text-anchor="middle" font-size="12" fill="var(--text-3)">
        {{ hover >= 0 ? arcs[hover].name : '合计' }}
      </text>
      <text x="130" y="148" text-anchor="middle" font-size="20" font-weight="700" fill="var(--text)">
        {{ hover >= 0 ? arcs[hover].v : total }}
      </text>
      <text x="130" y="166" text-anchor="middle" font-size="11" fill="var(--text-3)">
        {{ hover >= 0 ? arcs[hover].pctv + '%' : '小时' }}
      </text>
    </svg>
    <div class="donut-legend">
      <div v-for="a in arcs" :key="a.i" class="flex flex-center gap2"
           style="cursor:pointer" @mouseenter="hover = a.i" @mouseleave="hover = -1">
        <i :style="{ background: a.color, width: '8px', height: '8px', borderRadius: '50%', display: 'inline-block' }"></i>
        <span class="sm" style="flex:1">{{ a.name }}</span>
        <b class="tabnum sm">{{ a.v }}</b>
        <span class="xs muted" style="width:44px;text-align:right">{{ a.pctv }}%</span>
      </div>
    </div>
  </div>
</template>

<style>
.donut-wrap { display: flex; gap: 18px; align-items: center; flex-wrap: wrap; }
</style>

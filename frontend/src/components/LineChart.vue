<script setup>
import { computed, ref } from 'vue'

const props = defineProps({
  series: { type: Array, default: () => [] },   // [{name, color, data:[{label,v}]}]
  height: { type: Number, default: 300 },
  unit: { type: String, default: 'h' }
})

const W = 900
const P = { l: 46, r: 20, t: 18, b: 34 }
const hover = ref(-1)

const n = computed(() => (props.series[0]?.data.length) || 0)
const ih = computed(() => props.height - P.t - P.b)
const iw = W - P.l - P.r

const max = computed(() => {
  const all = props.series.flatMap(s => s.data.map(d => Number(d.v) || 0))
  return Math.max(1, ...all) * 1.18
})

const xi = i => P.l + (n.value === 1 ? iw / 2 : (i * iw) / (n.value - 1))
const yi = v => P.t + ih.value - ((Number(v) || 0) / max.value) * ih.value

function smooth(pts) {
  if (pts.length < 2) return ''
  let d = `M${pts[0][0]},${pts[0][1]}`
  for (let i = 0; i < pts.length - 1; i++) {
    const p0 = pts[i - 1] || pts[i]
    const p1 = pts[i]
    const p2 = pts[i + 1]
    const p3 = pts[i + 2] || p2
    const c1x = p1[0] + (p2[0] - p0[0]) / 6
    const c1y = p1[1] + (p2[1] - p0[1]) / 6
    const c2x = p2[0] - (p3[0] - p1[0]) / 6
    const c2y = p2[1] - (p3[1] - p1[1]) / 6
    d += ` C${c1x},${c1y} ${c2x},${c2y} ${p2[0]},${p2[1]}`
  }
  return d
}

const paths = computed(() => props.series.map(s => {
  const pts = s.data.map((d, i) => [xi(i), yi(d.v)])
  return { name: s.name, color: s.color, d: smooth(pts), pts }
}))

const labels = computed(() => (props.series[0]?.data || []).map(d => d.label))
const step = computed(() => (n.value > 1 ? iw / (n.value - 1) : iw))

function onMove(e) {
  const box = e.currentTarget.getBoundingClientRect()
  const x = ((e.clientX - box.left) / box.width) * W
  let idx = Math.round((x - P.l) / (step.value || 1))
  hover.value = Math.max(0, Math.min(n.value - 1, idx))
}

const tipStyle = computed(() => {
  if (hover.value < 0) return { display: 'none' }
  const x = (xi(hover.value) / W) * 100
  return { left: x + '%', display: 'block' }
})
</script>

<template>
  <div class="lc-wrap" style="position:relative">
    <svg :viewBox="`0 0 ${W} ${height}`" class="line-chart"
         style="width:100%;height:auto;display:block"
         @mousemove="onMove" @mouseleave="hover = -1">
      <line v-for="g in 4" :key="g"
            :x1="P.l" :x2="W - P.r"
            :y1="P.t + (ih / 3) * (g - 1)" :y2="P.t + (ih / 3) * (g - 1)"
            stroke="var(--line)" stroke-width="1" stroke-dasharray="4 6" />
      <text v-for="g in 4" :key="'t' + g" :x="P.l - 10" :y="P.t + (ih / 3) * (g - 1) + 4"
            text-anchor="end" font-size="11" fill="var(--text-3)">
        {{ Math.round(max / 1.18 * (1 - (g - 1) / 3) * 10) / 10 }}
      </text>

      <path v-for="(p, i) in paths" :key="i" :d="p.d" fill="none" :stroke="p.color"
            stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" />

      <circle v-for="(p, si) in paths" :key="'c' + si" v-show="hover >= 0"
              :cx="xi(hover < 0 ? 0 : hover)" :cy="yi(p.pts[hover < 0 ? 0 : hover][1])"
              r="4" :fill="p.color" />

      <line v-if="hover >= 0" :x1="xi(hover)" :x2="xi(hover)" :y1="P.t" :y2="P.t + ih"
            stroke="var(--line-strong)" stroke-width="1" />

      <text v-for="(l, i) in labels" :key="'l' + i" :x="xi(i)" :y="height - 12"
            text-anchor="middle" font-size="11" fill="var(--text-3)">{{ l }}</text>
    </svg>

    <div class="chart-tip" :style="tipStyle">
      <div class="tip-title">{{ labels[hover] }}</div>
      <div v-for="(p, i) in paths" :key="i" class="tip-row">
        <span><i :style="{ background: p.color, display: 'inline-block', width: '8px', height: '8px', borderRadius: '50%', marginRight: '6px' }"></i>{{ p.name }}</span>
        <b>{{ (series[i].data[hover] || {}).v || 0 }} {{ unit }}</b>
      </div>
    </div>
  </div>
</template>

<style>
.lc-wrap .chart-tip { position: absolute; top: 8px; transform: translateX(-50%); pointer-events: none; }
</style>

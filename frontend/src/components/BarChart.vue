<script setup>
import { computed, ref } from 'vue'

const props = defineProps({
  data: { type: Array, default: () => [] },   // [{label, v, sub?, detail?:[{name,v}]}]
  height: { type: Number, default: 260 },
  color: { type: String, default: 'var(--accent)' }
})

const W = 900
const P = { l: 48, r: 20, t: 24, b: 40 }
const hover = ref(-1)
const ih = props.height - P.t - P.b
const iw = W - P.l - P.r
const max = computed(() => Math.max(1, ...props.data.map(d => Number(d.v) || 0)) * 1.18)
const step = computed(() => iw / Math.max(1, props.data.length))
const bw = computed(() => Math.min(step.value * 0.46, 58))
</script>

<template>
  <div style="position:relative">
    <svg :viewBox="`0 0 ${W} ${height}`" class="bar-chart" style="width:100%;height:auto;display:block">
      <line :x1="P.l" :x2="W - P.r" :y1="P.t + ih" :y2="P.t + ih" stroke="var(--line-strong)" />
      <g v-for="(d, i) in data" :key="i" @mouseenter="hover = i" @mouseleave="hover = -1">
        <rect :x="P.l + step * i + (step - bw) / 2" :y="P.t"
              :width="bw" :height="ih" fill="transparent" />
        <rect :x="P.l + step * i + (step - bw) / 2"
              :y="P.t + ih - (Number(d.v) / max) * ih"
              :width="bw" :height="Math.max(2, (Number(d.v) / max) * ih)"
              rx="6" :fill="color" :opacity="hover === -1 || hover === i ? 1 : .45"
              style="transition: opacity .16s" />
        <text :x="P.l + step * i + step / 2" :y="height - 14" text-anchor="middle"
              font-size="11" fill="var(--text-3)">{{ d.label }}</text>
        <text :x="P.l + step * i + step / 2" :y="P.t + ih - (Number(d.v) / max) * ih - 8"
              text-anchor="middle" font-size="11" fill="var(--text-2)">{{ d.v }}</text>
      </g>
    </svg>

    <div v-if="hover >= 0 && data[hover]" class="chart-tip"
         :style="{ display: 'block', left: ((P.l + step * hover + step / 2) / W * 100) + '%', top: '6px' }">
      <div class="tip-title">{{ data[hover].label }}</div>
      <div class="tip-row"><span>折算时长</span><b>{{ data[hover].v }} h</b></div>
      <div v-for="(m, i) in (data[hover].detail || [])" :key="i" class="tip-row">
        <span>{{ m.name }}</span><b>{{ m.v }} h</b>
      </div>
    </div>
  </div>
</template>

<style>
.bar-chart + .chart-tip { position: absolute; transform: translateX(-50%); pointer-events: none; }
</style>

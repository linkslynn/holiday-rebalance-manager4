<script setup>
import { computed, onMounted, ref } from 'vue'
import Icon from './Icon.vue'

const props = defineProps({
  earned: { type: Number, default: 0 },
  used: { type: Number, default: 0 },
  balance: { type: Number, default: 0 },
  title: { type: String, default: '全体调休余额合计' },
  small: Boolean,
  clickable: Boolean
})
const emit = defineEmits(['click', 'water'])

const shown = ref(0)
const pctVal = computed(() => (props.earned > 0 ? Math.max(0, Math.min(100, (props.balance / props.earned) * 100)) : 0))
const usedPct = computed(() => (props.earned > 0 ? Math.max(0, Math.min(100, (props.used / props.earned) * 100)) : 0))

onMounted(() => {
  const target = pctVal.value
  const start = performance.now()
  const dur = 900
  const tick = now => {
    const p = Math.min(1, (now - start) / dur)
    shown.value = target * (1 - Math.pow(1 - p, 3))
    if (p < 1) requestAnimationFrame(tick)
  }
  requestAnimationFrame(tick)
})

const f = n => Math.round(Number(n || 0) * 100) / 100
</script>

<template>
  <div v-if="!small" class="stat-card hero hero-battery" :class="{ clickable }" @click="emit('click')">
    <div class="battery-shell">
      <div class="battery-cap-lg"></div>
      <div class="battery-inner">
        <div class="battery-fill" :style="{ width: shown + '%' }"></div>
        <div class="battery-content">
          <div class="battery-side">
            <div class="battery-pct-label">余额占比</div>
            <div class="battery-pct">{{ pctVal.toFixed(1) }}%</div>
          </div>
          <div class="battery-center">
            <div class="stat-label" style="justify-content:center">{{ title }}</div>
            <div class="hero-num">{{ f(balance) }}<span style="font-size:18px;color:var(--text-3)"> h</span></div>
            <div class="xs muted" style="margin-top:2px">累计折算 {{ f(earned) }} h · 已使用 {{ f(used) }} h</div>
          </div>
          <div class="battery-side" style="text-align:right">
            <div class="battery-pct-label">消耗占比</div>
            <div class="battery-pct used">{{ usedPct.toFixed(1) }}%</div>
          </div>
        </div>
      </div>
    </div>
  </div>

  <div v-else class="battery-block">
    <div class="battery">
      <div class="battery-cap"></div>
      <div class="battery-body">
        <i :class="pctVal < 10 ? 'lv-red' : pctVal < 30 ? 'lv-orange' : ''" :style="{ width: shown + '%' }"></i>
      </div>
    </div>
    <div class="battery-meta">
      <b>{{ f(balance) }}</b><span class="muted">h 可用</span>
      <span class="battery-sep">/</span>
      <span class="muted">累计 {{ f(earned) }} h</span>
    </div>
  </div>
</template>

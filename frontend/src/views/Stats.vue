<script setup>
import { computed, onMounted, ref } from 'vue'
import PageHead from '../components/PageHead.vue'
import BarChart from '../components/BarChart.vue'
import DonutChart from '../components/DonutChart.vue'
import LineChart from '../components/LineChart.vue'
import { api } from '../api'
import { fmt } from '../store'

const d = ref(null)
const range = ref('year')
const loading = ref(false)

async function load() {
  loading.value = true
  try { d.value = await api.get('/stats/overview', { range: range.value }) } finally { loading.value = false }
}
onMounted(load)

const posBars = computed(() => (d.value?.positionDist || []).map(r => ({
  label: r.position || '未设置', v: fmt(r.hours),
  detail: (r.members || []).map(m => ({ name: m.name, v: fmt(m.hours) }))
})))

const posDonut = computed(() => (d.value?.positionDist || []).map(r => ({ name: r.position || '未设置', v: fmt(r.hours) })))

const trend = computed(() => {
  const rows = d.value?.monthly || []
  return [
    { name: '加班折算', color: 'var(--accent)', data: rows.map(r => ({ label: r.label, v: r.ot })) },
    { name: '调休消耗', color: 'var(--warn)', data: rows.map(r => ({ label: r.label, v: r.lv })) }
  ]
})
</script>

<template>
  <div>
    <PageHead title="统计分析" desc="余额占比 = 可用余额 / 累计折算；消耗占比 = 已使用 / 累计折算，口径与首页电量一致。">
      <template #actions>
        <select v-model="range" class="select" style="width:150px" @change="load">
          <option value="year">本年度</option>
          <option value="6m">近 6 个月</option>
          <option value="3m">近 3 个月</option>
        </select>
      </template>
    </PageHead>

    <div v-if="d" class="stat-grid">
      <div class="stat-card"><div class="stat-label">累计折算</div>
        <div class="stat-num">{{ fmt(d.earned) }}<span class="unit">h</span></div></div>
      <div class="stat-card"><div class="stat-label">已使用</div>
        <div class="stat-num">{{ fmt(d.used) }}<span class="unit">h</span></div></div>
      <div class="stat-card"><div class="stat-label">可用余额</div>
        <div class="stat-num">{{ fmt(d.balance) }}<span class="unit">h</span></div></div>
      <div class="stat-card"><div class="stat-label">余额占比 / 消耗占比</div>
        <div class="stat-num">{{ d.balancePct }}<span class="unit">%</span></div>
        <div class="stat-trend muted">消耗 {{ d.usedPct }}%</div></div>
    </div>

    <div class="chart-grid" style="margin-top:16px">
      <div class="card">
        <div class="card-head"><div class="card-title">岗位加班分布 <span class="card-sub">折算后 · 悬停看成员</span></div></div>
        <div class="card-body tight">
          <BarChart v-if="posBars.length" :data="posBars" :height="280" />
          <div v-else class="empty"><div class="t1">当前区间没有数据</div></div>
        </div>
      </div>
      <div class="card">
        <div class="card-head"><div class="card-title">岗位余额占比</div></div>
        <div class="card-body">
          <DonutChart v-if="posDonut.length" :data="posDonut" />
          <div v-else class="empty"><div class="t1">暂无数据</div></div>
        </div>
      </div>
    </div>

    <div class="card" style="margin-top:16px">
      <div class="card-head">
        <div class="card-title">加班与调休趋势 <span class="card-sub">近 12 个月</span></div>
        <div class="chart-legend" style="padding:0">
          <span><i style="background:var(--accent)"></i>加班折算</span>
          <span><i style="background:var(--warn)"></i>调休消耗</span>
        </div>
      </div>
      <div class="chart-box"><LineChart :series="trend" :height="320" /></div>
    </div>

    <div class="card" style="margin-top:16px">
      <div class="card-head"><div class="card-title">上月概况 <span class="card-sub">{{ d?.lastMonth?.monthLabel }}</span></div></div>
      <div class="card-body tight">
        <table class="table table-center">
          <thead><tr><th>口径</th><th>折算后加班</th><th>原始加班</th><th>调休消耗</th><th>涉及人数</th></tr></thead>
          <tbody>
            <tr>
              <td class="muted">全部门</td>
              <td class="num num-pos">{{ fmt(d?.lastMonth?.otHours) }} h</td>
              <td class="num">{{ fmt(d?.lastMonth?.otRawHours) }} h</td>
              <td class="num num-neg">{{ fmt(d?.lastMonth?.lvHours) }} h</td>
              <td class="sm">{{ d?.lastMonth?.otPeople }} / {{ d?.lastMonth?.lvPeople }}</td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
  </div>
</template>

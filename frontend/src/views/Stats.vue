<script setup>
import { computed, onMounted, ref } from 'vue'
import PageHead from '../components/PageHead.vue'
import InfoTooltip from '../components/InfoTooltip.vue'
import BalanceRank from '../components/BalanceRank.vue'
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


const posDonut = computed(() => (d.value?.positionDist || []).map(r => ({ name: r.position || '未设置', v: fmt(r.hours) })))

</script>

<template>
  <div>
    <PageHead title="统计分析">
      <template #title-extra><InfoTooltip content="余额占比 = 可用余额 / 累计折算；消耗占比 = 已使用 / 累计折算，口径与首页电量一致。" :max-width="320" /></template>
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

    <div class="card" style="margin-top:16px">
      <div class="card-body">
        <BalanceRank :limit="10" />
      </div>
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

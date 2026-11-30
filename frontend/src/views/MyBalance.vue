<script setup>
import { computed, onMounted, ref } from 'vue'
import PageHead from '../components/PageHead.vue'
import Battery from '../components/Battery.vue'
import Pager from '../components/Pager.vue'
import Icon from '../components/Icon.vue'
import { api } from '../api'
import { fmt } from '../store'

const totals = ref({ earned: 0, used: 0, balance: 0 })
const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(20)
const loading = ref(false)

const typeLabel = { EARN: '折算入账', USE: '调休扣减', ADJUST: '人工调整' }

async function load() {
  loading.value = true
  try {
    totals.value = await api.get('/balance/me')
    const d = await api.get('/balance/logs', { page: page.value, size: size.value })
    rows.value = d.rows
    total.value = d.total
  } finally {
    loading.value = false
  }
}
onMounted(load)

function changePage(p) { page.value = p; load() }
function changeSize(s) { size.value = s; page.value = 1; load() }
</script>

<template>
  <div>
    <PageHead title="我的余额" desc="累计折算 − 已使用 = 可用余额；下方流水为每一次折算入账与调休扣减的留痕。" />

    <div class="stat-grid">
      <Battery :earned="totals.earned" :used="totals.used" :balance="totals.balance" title="我的可用调休余额" />
      <div class="stat-card">
        <div class="stat-label">累计折算</div>
        <div class="stat-num">{{ fmt(totals.earned) }}<span class="unit">h</span></div>
        <div class="stat-trend muted">全部正常加班折算之和</div>
      </div>
      <div class="stat-card">
        <div class="stat-label">已使用</div>
        <div class="stat-num">{{ fmt(totals.used) }}<span class="unit">h</span></div>
        <div class="stat-trend muted">全部正常调休之和</div>
      </div>
    </div>

    <div class="card" style="margin-top:16px">
      <div class="card-head">
        <div class="card-title">余额流水 <span class="card-sub">共 {{ total }} 条</span></div>
        <button class="icon-btn" title="刷新" @click="load"><Icon name="refresh" :size="16" /></button>
      </div>
      <div class="table-wrap" style="border:none;border-radius:0">
        <table class="table table-center">
          <thead>
            <tr><th>时间</th><th>类型</th><th>变动</th><th>变动后余额</th><th>关联单号</th><th>备注</th></tr>
          </thead>
          <tbody>
            <tr v-for="r in rows" :key="r.id">
              <td class="sm">{{ r.createdAt }}</td>
              <td><span class="tag" :class="r.bizType === 'USE' ? 'tag-warn' : r.bizType === 'EARN' ? 'tag-ok' : 'tag-neutral'">
                {{ typeLabel[r.bizType] || r.bizType }}</span></td>
              <td class="num" :class="Number(r.amount) >= 0 ? 'num-pos' : 'num-neg'">
                {{ Number(r.amount) > 0 ? '+' : '' }}{{ fmt(r.amount) }} h
              </td>
              <td class="num"><b>{{ fmt(r.balanceAfter) }}</b> h</td>
              <td class="mono">{{ r.refNo || '—' }}</td>
              <td class="sm muted">{{ r.remark || '—' }}</td>
            </tr>
            <tr v-if="!rows.length && !loading">
              <td colspan="6"><div class="empty" style="padding:28px 0"><div class="t1">还没有流水</div></div></td>
            </tr>
          </tbody>
        </table>
      </div>
      <Pager :total="total" :page="page" :size="size" @update:page="changePage" @update:size="changeSize" />
    </div>
  </div>
</template>

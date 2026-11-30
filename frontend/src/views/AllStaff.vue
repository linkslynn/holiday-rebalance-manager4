<script setup>
import { onMounted, ref } from 'vue'
import PageHead from '../components/PageHead.vue'
import Battery from '../components/Battery.vue'
import Icon from '../components/Icon.vue'
import { api } from '../api'
import { state, fmt, pct } from '../store'

const rows = ref([])
const totalBalance = ref(0)
const dept = ref('')
const position = ref('')
const kw = ref('')
const earned = ref(0)
const used = ref(0)

async function load() {
  const d = await api.get('/balance/staff', { dept: dept.value, position: position.value })
  rows.value = d.rows
  totalBalance.value = d.totalBalance
  earned.value = d.rows.reduce((a, r) => a + Number(r.earned || 0), 0)
  used.value = d.rows.reduce((a, r) => a + Number(r.used || 0), 0)
}
onMounted(load)

function reset() { dept.value = ''; position.value = ''; kw.value = ''; load() }
</script>

<template>
  <div>
    <PageHead title="调休总览" desc="全员余额总览；离职员工余额已冻结，不参与这里的合计与排名。">
      <template #actions>
        <button class="btn" @click="$router.push('/stats')">看统计图</button>
      </template>
    </PageHead>

    <div class="stat-grid">
      <Battery :earned="earned" :used="used" :balance="totalBalance" title="全部门调休余额合计" />
      <div class="stat-card">
        <div class="stat-label">参与人数</div>
        <div class="stat-num">{{ rows.length }}<span class="unit">人</span></div>
      </div>
      <div class="stat-card">
        <div class="stat-label">人均余额</div>
        <div class="stat-num">{{ rows.length ? fmt(totalBalance / rows.length) : 0 }}<span class="unit">h</span></div>
      </div>
    </div>

    <div class="card" style="margin-top:16px">
      <div class="card-body tight">
        <div class="filter-row">
          <div class="search-box" style="position:relative">
            <Icon name="search" :size="16" />
            <input v-model="kw" class="input" placeholder="按姓名过滤" style="width:180px" />
          </div>
          <select v-model="dept" class="select" style="width:170px" @change="load">
            <option value="">全部部门</option>
            <option v-for="d in state.meta.departments" :key="d" :value="d">{{ d }}</option>
          </select>
          <select v-model="position" class="select" style="width:180px" @change="load">
            <option value="">全部岗位</option>
            <option v-for="p in state.meta.positions" :key="p" :value="p">{{ p }}</option>
          </select>
          <button class="btn-reset" @click="reset"><Icon name="refresh" :size="14" />重置</button>
        </div>
      </div>

      <div class="table-wrap" style="border:none;border-radius:0">
        <table class="table table-center">
          <thead>
            <tr><th>姓名</th><th>部门</th><th>岗位</th><th>累计折算</th><th>已使用</th><th>可用余额</th><th>占全员余额</th></tr>
          </thead>
          <tbody>
            <tr v-for="r in rows.filter(x => !kw || x.name.includes(kw))" :key="r.id">
              <td><b>{{ r.name }}</b></td>
              <td class="sm muted">{{ r.department }}</td>
              <td class="sm muted">{{ r.position }}</td>
              <td class="num">{{ fmt(r.earned) }}</td>
              <td class="num num-neg">{{ fmt(r.used) }}</td>
              <td class="num"><b class="num-pos">{{ fmt(r.balance) }}</b></td>
              <td class="sm">{{ pct(r.balance, totalBalance) }}%</td>
            </tr>
            <tr v-if="!rows.length"><td colspan="7"><div class="empty" style="padding:28px 0"><div class="t1">没有数据</div></div></td></tr>
          </tbody>
        </table>
      </div>
    </div>
  </div>
</template>

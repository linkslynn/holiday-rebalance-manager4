<script setup>
import { onMounted, ref } from 'vue'
import PageHead from '../components/PageHead.vue'
import Pager from '../components/Pager.vue'
import Icon from '../components/Icon.vue'
import DisputeModal from '../components/DisputeModal.vue'
import { api } from '../api'
import { fmt } from '../store'

const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(20)
const sum = ref(0)
const f = ref({ keyword: '', dateFrom: '', dateTo: '' })
const dispute = ref(null)
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    const d = await api.get('/leave', { ...f.value, page: page.value, size: size.value })
    rows.value = d.rows
    total.value = d.total
    sum.value = d.rows.reduce((a, r) => a + Number(r.hours || 0), 0)
  } finally {
    loading.value = false
  }
}
onMounted(load)

function reset() { f.value = { keyword: '', dateFrom: '', dateTo: '' }; page.value = 1; load() }
function changePage(p) { page.value = p; load() }
function changeSize(s) { size.value = s; page.value = 1; load() }

function openDispute(r) {
  dispute.value = {
    type: 'LV', id: r.id, no: r.bizNo, date: r.useDate,
    start: (r.startTime || '').slice(0, 5), end: (r.endTime || '').slice(0, 5),
    clock: '', dayType: 'WORKDAY', converted: 0, hours: fmt(r.hours)
  }
}
</script>

<template>
  <div>
    <PageHead title="我的调休" desc="员工视角只看自己的调休使用记录：姓名、调休日期、开始与结束时间、使用时长、备注。">
      <template #actions>
        <button class="btn" @click="$router.push('/appeal-leave')">补录调休</button>
      </template>
    </PageHead>

    <div class="card">
      <div class="card-body tight">
        <div class="filter-row">
          <div class="search-box" style="position:relative">
            <Icon name="search" :size="16" />
            <input v-model="f.keyword" class="input" placeholder="搜索备注" style="width:200px"
                   @keyup.enter="page = 1; load()" />
          </div>
          <input v-model="f.dateFrom" class="input" type="date" style="width:150px" @change="page = 1; load()" />
          <span class="range-dash">至</span>
          <input v-model="f.dateTo" class="input" type="date" style="width:150px" @change="page = 1; load()" />
          <button class="btn-reset" @click="reset"><Icon name="refresh" :size="14" />重置</button>
          <div style="margin-left:auto" class="sm muted">
            共 {{ total }} 条 · 本页合计 <b class="num-neg">{{ fmt(sum) }}</b> h
          </div>
        </div>
      </div>

      <div class="table-wrap" style="border:none;border-radius:0">
        <table class="table table-center">
          <thead>
            <tr><th>调休日期</th><th>开始时间</th><th>结束时间</th><th>使用时长</th><th>备注</th><th>操作</th></tr>
          </thead>
          <tbody>
            <tr v-for="r in rows" :key="r.id" :class="{ 'row-void': r.status === 'VOID' }">
              <td><b>{{ r.useDate }}</b></td>
              <td class="sm">{{ (r.startTime || '').slice(0, 5) }}</td>
              <td class="sm">{{ (r.endTime || '').slice(0, 5) }}</td>
              <td class="num"><b class="num-neg">{{ fmt(r.hours) }}</b> h</td>
              <td class="sm muted" style="max-width:240px">{{ r.remark || '—' }}</td>
              <td>
                <button v-if="r.status === 'NORMAL'" class="ibtn" title="对这条记录有疑问（举手）" @click="openDispute(r)">
                  <Icon name="hand" :size="16" />
                </button>
                <span v-else class="tag tag-neutral">已作废</span>
              </td>
            </tr>
            <tr v-if="!rows.length && !loading">
              <td colspan="6"><div class="empty" style="padding:32px 0">
                <div class="t1">当前区间没有调休记录</div>
              </div></td>
            </tr>
          </tbody>
        </table>
      </div>
      <Pager :total="total" :page="page" :size="size" @update:page="changePage" @update:size="changeSize" />
    </div>

    <DisputeModal v-if="dispute" :target="dispute" @close="dispute = null" @done="load" />
  </div>
</template>

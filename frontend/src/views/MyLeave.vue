<script setup>
import { computed, onMounted, ref } from 'vue'
import PageHead from '../components/PageHead.vue'
import InfoTooltip from '../components/InfoTooltip.vue'
import Pager from '../components/Pager.vue'
import Icon from '../components/Icon.vue'
import DateRangePicker from '../components/DateRangePicker.vue'
import DisputeModal from '../components/DisputeModal.vue'
import { api } from '../api'
import { flashRowAtRetry, hashParam } from '../utils/flash'
import { fmt } from '../store'

const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(20)
const sum = ref(0)
const ORIGIN_LABEL = { '-1': '作废', '0': '正常录入', '1': '补录', '2': '导入' }
function originLabel(o) { return ORIGIN_LABEL[String(o)] || '正常录入' }

const HOUR_OPTS = ['09:00','09:30','10:00','11:00','12:00','13:00','14:00','14:30','15:00','16:00','17:00','18:00']
const f = ref({ keyword: '', dateFrom: '', dateTo: '', startFrom: '', startTo: '',
                hoursBand: '', hoursFrom: '', hoursTo: '', origin: '', sort: 'date', order: 'desc' })
function applyHoursBand() {
  const v = f.value.hoursBand
  if (!v) { f.value.hoursFrom = ''; f.value.hoursTo = '' }
  else { const [a, b] = v.split('-'); f.value.hoursFrom = a; f.value.hoursTo = b === '99' ? '' : b }
  page.value = 1; load()
}
const dispute = ref(null)
const voidOpen = ref(false)
const loading = ref(false)
const normalRows = computed(() => rows.value.filter(r => r.status !== 'VOID'))
const voidRows = computed(() => rows.value.filter(r => r.status === 'VOID'))

function sortKeys() { return (f.value.sort || '').split(',').filter(Boolean) }
function sortDirs() { return (f.value.order || '').split(',').filter(Boolean) }

/** 该列是否参与排序：返回 asc / desc / '' */
function sortDir(field) {
  const i = sortKeys().indexOf(field)
  return i < 0 ? '' : (sortDirs()[i] || 'desc')
}
function sortIcon(field) {
  const d = sortDir(field)
  return d === 'asc' ? '▲' : d === 'desc' ? '▼' : '⇅'
}

function setSort(field) {
  // 首次点击设为主排序；点另一列追加为次排序；同一列点击切方向；已有两列时替换次列
  const keys = sortKeys(), dirs = sortDirs()
  const i = keys.indexOf(field)
  if (i >= 0) {
    dirs[i] = (dirs[i] || 'desc') === 'asc' ? 'desc' : 'asc'
  } else if (keys.length === 0) {
    keys.push(field); dirs.push('desc')
  } else if (keys.length === 1) {
    keys.push(field); dirs.push('desc')
  } else {
    keys[1] = field; dirs[1] = 'desc'
  }
  f.value.sort = keys.join(',')
  f.value.order = dirs.join(',')
  if (typeof page !== 'undefined' && page.value) page.value = 1
  if (typeof syncUrl === 'function') syncUrl()
  load()
}

function goAppeal(r) {
  if (r.appealId) location.hash = '#/my-applications?appealId=' + r.appealId
  else if (r.disputeId) location.hash = '#/my-applications?disputeId=' + r.disputeId
  else location.hash = '#/my-applications'
}

function flashFromUrl() {
  const aid = hashParam('appealId')
  if (!aid) return
  const idx = (rows.value || []).findIndex(r => String(r.appealId) === aid)
  if (idx >= 0) flashRowAtRetry(idx, 15, aid)
}

async function load() {
  loading.value = true
  try {
    const params = { ...f.value, page: page.value, size: size.value }
    if (!params.hours) delete params.hours
    if (params.origin === '') delete params.origin
    const d = await api.get('/leave', params)
    rows.value = d.rows
    flashFromUrl()
    total.value = d.total
    sum.value = d.rows.reduce((a, r) => a + Number(r.hours || 0), 0)
  } finally {
    loading.value = false
  }
}
onMounted(load)

function reset() {
  f.value = { keyword: '', dateFrom: '', dateTo: '', startFrom: '', startTo: '',
              hoursBand: '', hoursFrom: '', hoursTo: '', origin: '', sort: 'date', order: 'desc' }
  page.value = 1; load()
}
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
    <PageHead title="我的调休">
      <template #title-extra><InfoTooltip content="员工视角只看自己的调休使用记录：姓名、调休日期、开始与结束时间、使用时长、备注。" :max-width="320" /></template>
      <template #actions>
        <button class="btn" @click="$router.push('/appeal-leave')">申请补录调休</button>
      </template>
    </PageHead>

    <div class="card">
      <div class="card-body tight">
        <div class="filter-row">
          <DateRangePicker v-model:start="f.dateFrom" v-model:end="f.dateTo" width="250px" @change="page = 1; load()" />
          <div class="q-range">
            <span class="q-lb">调休时段</span>
            <select v-model="f.startFrom" class="select q-sel" @change="page = 1; load()">
              <option value="">起</option><option v-for="t in HOUR_OPTS" :key="'s'+t" :value="t">{{ t }}</option>
            </select>
            <span class="q-dash">-</span>
            <select v-model="f.startTo" class="select q-sel" @change="page = 1; load()">
              <option value="">止</option><option v-for="t in HOUR_OPTS" :key="'e'+t" :value="t">{{ t }}</option>
            </select>
          </div>
          <select v-model="f.hoursBand" class="select" style="width:130px" @change="applyHoursBand">
            <option value="">使用时长</option>
            <option value="0-2">0 - 2 h</option>
            <option value="2-4">2 - 4 h</option>
            <option value="4-8">4 - 8 h</option>
            <option value="8-99">8 h 以上</option>
          </select>
          <select v-model="f.origin" class="select" title="按来源筛选" style="width:130px" @change="page = 1; load()">
            <option value="">全部来源</option>
            <option value="-1">作废</option>
            <option value="0">正常录入</option>
            <option value="1">补录</option>
            <option value="2">导入</option>
          </select>
          <div class="search-box" style="position:relative">
            <Icon name="search" :size="16" />
            <input v-model="f.keyword" class="input" placeholder="搜索备注" style="width:180px"
                   @keyup.enter="page = 1; load()" />
          </div>
          <button class="btn-reset" style="height:34px" @click="reset"><Icon name="refresh" :size="14" />重置</button>
          <div style="margin-left:auto" class="sm muted">
            共 {{ total }} 条 · 本页合计 <b class="num-neg">{{ fmt(sum) }}</b> h
          </div>
        </div>
      </div>

      <div class="table-wrap" style="border:none;border-radius:0">
        <table class="table table-center">
          <thead>
            <tr><th class="sortable" @click="setSort('date')">调休日期<i class="sort-ind" :class="{ on: sortDir('date') }">{{ sortIcon('date') }}</i></th><th>开始时间</th><th>结束时间</th><th class="sortable" @click="setSort('hours')">使用时长<i class="sort-ind" :class="{ on: sortDir('hours') }">{{ sortIcon('hours') }}</i></th><th>来源</th><th>备注</th><th>操作</th></tr>
          </thead>
          <tbody>
            <tr v-for="r in normalRows" :key="r.id" :class="{ 'row-void': r.status === 'VOID' }" :data-appeal="r.appealId">
              <td><b>{{ r.useDate }}</b></td>
              <td class="sm">{{ (r.startTime || '').slice(0, 5) }}</td>
              <td class="sm">{{ (r.endTime || '').slice(0, 5) }}</td>
              <td class="num"><b class="num-neg">{{ fmt(r.hours) }}</b> h</td>
              <td>
                <span class="tag tag-neutral"
                      :style="{ cursor: r.appealId ? 'pointer' : 'default' }"
                      :title="r.appealId ? '点击查看对应申请' : ''"
                      @click="goAppeal(r)">{{ originLabel(r.origin) }}</span>
              </td>
              <td class="sm muted">
                {{ r.remark || '—' }}
              </td>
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
      <div v-if="voidRows.length" class="void-fold">
        <button class="btn-reset" @click="voidOpen = !voidOpen">
          {{ voidOpen ? '收起' : '展开' }}已作废 {{ voidRows.length }} 条
        </button>
        <div v-if="voidOpen" class="table-wrap" style="margin-top:8px">
          <table class="table table-center">
            <thead><tr><th>日期</th><th>时段</th><th>时长/折算</th><th>作废原因</th><th>操作</th></tr></thead>
            <tbody>
              <tr v-for="r in voidRows" :key="r.id">
                <td class="sm">{{ r.overtimeDate || r.useDate }}</td>
                <td class="sm">{{ (r.startTime || '').slice(0,5) }}-{{ (r.endTime || '').slice(0,5) }}</td>
                <td class="num">{{ r.hours ? fmt(r.hours) : fmt(r.convertedHours) }}</td>
                <td class="sm muted">{{ r.voidReason || '—' }}</td>
                <td><button class="ibtn" title="对作废记录提出疑问（申诉）" @click="openDispute(r)"><Icon name="hand" :size="15" /></button></td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
      <Pager :total="total" :page="page" :size="size" @update:page="changePage" @update:size="changeSize" />
    </div>

    <DisputeModal v-if="dispute" :target="dispute" @close="dispute = null" @done="load" />
  </div>
</template>

<style>
.sortable { cursor: pointer; user-select: none; white-space: nowrap; }
.sortable:hover { color: var(--accent-text); }
.sort-ind { font-style: normal; font-size: 10px; margin-left: 3px; color: var(--text-3); opacity: .55; }
.sort-ind.on { color: var(--accent); opacity: 1; }
</style>

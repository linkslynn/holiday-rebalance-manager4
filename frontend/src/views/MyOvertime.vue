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
import { fmt, toast, DAY_LABEL } from '../store'

const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(20)
const sum = ref(0)
const ORIGIN_LABEL = { '-1': '作废', '0': '正常录入', '1': '补录', '2': '导入' }
function originLabel(o) { return ORIGIN_LABEL[String(o)] || '正常录入' }

const HOUR_OPTS = ['17:00','17:30','18:00','18:30','19:00','19:30','20:00','20:30','21:00','21:30','22:00','22:30','23:00','23:30','00:00','01:00','02:00']
const f = ref({ keyword: '', dateFrom: '', dateTo: '', startFrom: '', startTo: '',
                clockBand: '', clockFrom: '', clockTo: '', hoursBand: '', hoursFrom: '', hoursTo: '',
                ratio: '', convBand: '', convFrom: '', convTo: '', origin: '',
                sort: 'date', order: 'desc' })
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
    const d = await api.get('/overtime', { ...f.value, page: page.value, size: size.value })
    rows.value = d.rows
    flashFromUrl()
    total.value = d.total
    sum.value = d.rows.reduce((a, r) => a + Number(r.convertedHours || 0), 0)
  } finally {
    loading.value = false
  }
}
onMounted(load)

function applyClockBand() {
  const v = f.value.clockBand
  if (!v) { f.value.clockFrom = ''; f.value.clockTo = '' }
  else if (v === '99') { f.value.clockFrom = '23:00'; f.value.clockTo = '' }
  else { f.value.clockFrom = ''; f.value.clockTo = v + ':00' }
  page.value = 1; load()
}
function applyHoursBand() {
  const v = f.value.hoursBand
  if (!v) { f.value.hoursFrom = ''; f.value.hoursTo = '' }
  else { const [a, b] = v.split('-'); f.value.hoursFrom = a; f.value.hoursTo = b === '99' ? '' : b }
  page.value = 1; load()
}
function applyConvBand() {
  const v = f.value.convBand
  if (!v) { f.value.convFrom = ''; f.value.convTo = '' }
  else { const [a, b] = v.split('-'); f.value.convFrom = a; f.value.convTo = b === '99' ? '' : b }
  page.value = 1; load()
}
function reset() {
  f.value = { keyword: '', dateFrom: '', dateTo: '', startFrom: '', startTo: '',
              clockFrom: '', clockTo: '', hoursBand: '', hoursFrom: '', hoursTo: '',
              ratio: '', convBand: '', convFrom: '', convTo: '', origin: '',
              sort: 'date', order: 'desc' }
  page.value = 1; load()
}
function changePage(p) { page.value = p; load() }
function changeSize(s) { size.value = s; page.value = 1; load() }

function openDispute(r) {
  dispute.value = {
    type: 'OT', id: r.id, no: r.bizNo, date: r.overtimeDate,
    start: (r.startTime || '').slice(0, 5), end: (r.endTime || '').slice(0, 5),
    clock: (r.clockTime || '').slice(0, 5), dayType: r.dayType,
    converted: fmt(r.convertedHours), hours: 0
  }
}

function timeText(r) {
  if (r.mode === 'MANUAL') return '手工填报'
  const s = (r.startTime || '').slice(0, 5)
  const e = (r.endTime || '').slice(0, 5)
  return `${s}-${r.crossDay ? '次日 ' : ''}${e}`
}
</script>

<template>
  <div>
    <PageHead title="我的加班">
      <template #title-extra><InfoTooltip content="只展示你本人的正常记录；作废记录不在此显示。对某条有疑问，点击举手提交给管理员核对。" :max-width="320" /></template>
      <template #actions>
        <button class="btn" @click="$router.push('/appeal-overtime')">申请补录加班</button>
      </template>
    </PageHead>

    <div class="card">
      <div class="card-body tight">
        <div class="filter-row">
          <DateRangePicker v-model:start="f.dateFrom" v-model:end="f.dateTo" width="200px" @change="page = 1; load()" />
          <div class="q-range">
            <span class="q-lb">加班时段</span>
            <select v-model="f.startFrom" class="select q-sel" @change="page = 1; load()">
              <option value="">起</option><option v-for="t in HOUR_OPTS" :key="'s'+t" :value="t">{{ t }}</option>
            </select>
            <span class="q-dash">-</span>
            <select v-model="f.startTo" class="select q-sel" @change="page = 1; load()">
              <option value="">止</option><option v-for="t in HOUR_OPTS" :key="'e'+t" :value="t">{{ t }}</option>
            </select>
          </div>
          <select v-model="f.clockBand" class="select" style="width:120px" @change="applyClockBand">
            <option value="">打卡时间</option>
            <option value="20">20:00 前</option>
            <option value="21">21:00 前</option>
            <option value="22">22:00 前</option>
            <option value="23">23:00 前</option>
            <option value="99">23:00 后</option>
          </select>
          <select v-model="f.hoursBand" class="select" style="width:118px" @change="applyHoursBand">
            <option value="">加班时长</option>
            <option value="0-2">0 - 2 h</option>
            <option value="2-4">2 - 4 h</option>
            <option value="4-8">4 - 8 h</option>
            <option value="8-99">8 h 以上</option>
          </select>
          <select v-model="f.ratio" class="select" style="width:100px" @change="page = 1; load()">
            <option value="">折算系数</option><option value="0.5">0.5</option><option value="1">1.0</option>
          </select>
          <select v-model="f.convBand" class="select" style="width:118px" @change="applyConvBand">
            <option value="">折算时长</option>
            <option value="0-1">0 - 1 h</option>
            <option value="1-3">1 - 3 h</option>
            <option value="3-6">3 - 6 h</option>
            <option value="6-99">6 h 以上</option>
          </select>
          <select v-model="f.origin" class="select" style="width:105px" @change="page = 1; load()">
            <option value="">全部来源</option><option value="2">导入</option><option value="1">补录</option><option value="0">正常</option>
          </select>
          <button class="btn-reset" @click="reset"><Icon name="refresh" :size="14" />重置</button>
        </div>
      </div>

      <div class="table-wrap" style="border:none;border-radius:0">
        <table class="table table-center">
          <thead>
            <tr>
              <th class="sortable" @click="setSort('date')">日期<i class="sort-ind" :class="{ on: sortDir('date') }">{{ sortIcon('date') }}</i></th>
              <th>日类型</th><th>加班时段</th><th>打卡时间</th>
              <th class="sortable" @click="setSort('hours')">加班时长<i class="sort-ind" :class="{ on: sortDir('hours') }">{{ sortIcon('hours') }}</i></th>
              <th>折算系数</th>
              <th class="sortable" @click="setSort('converted')">折算时长<i class="sort-ind" :class="{ on: sortDir('converted') }">{{ sortIcon('converted') }}</i></th>
              <th>来源</th><th>备注</th><th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="r in normalRows" :key="r.id" :class="{ 'row-void': r.status === 'VOID' }" :data-appeal="r.appealId">
              <td><b>{{ r.overtimeDate }}</b></td>
              <td><span class="tag tag-neutral">{{ DAY_LABEL[r.dayType] || r.dayType }}</span></td>
              <td class="sm">{{ timeText(r) }}</td>
              <td class="sm muted">{{ r.clockTime ? r.clockTime.slice(0, 5) : '—' }}</td>
              <td class="num">{{ fmt(r.rawHours) }}</td>
              <td class="num">{{ r.ratio === null ? '—' : r.ratio }}</td>
              <td class="num"><b class="num-pos">{{ fmt(r.convertedHours) }}</b></td>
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
              <td colspan="9"><div class="empty" style="padding:32px 0">
                <div class="t1">当前区间没有加班记录</div>
                <div class="t2">如果确实加过班却没记录，可以点右上角「申请补录加班」</div>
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
      <div class="flex" style="align-items:center;justify-content:space-between;padding:0 4px">
        <span class="sm muted">本页折算合计 <b class="num-pos">{{ fmt(sum) }}</b> h</span>
        <div class="flex" style="align-items:center;justify-content:space-between;padding:0 4px">
        <span class="sm muted">本页折算合计 <b class="num-pos">{{ fmt(sum) }}</b> h</span>
        <Pager :total="total" :page="page" :size="size" @update:page="changePage" @update:size="changeSize" />
      </div>
      </div>
    </div>

    <DisputeModal v-if="dispute" :target="dispute" @close="dispute = null" @done="load" />
  </div>
</template>

<style>
tr.row-void td { text-decoration: line-through; color: var(--text-3); }
tr.row-void td .tag { text-decoration: none; }
.sortable { cursor: pointer; user-select: none; white-space: nowrap; }
.sortable:hover { color: var(--accent-text); }
.sort-ind { font-style: normal; font-size: 10px; margin-left: 3px; color: var(--text-3); opacity: .55; }
.sort-ind.on { color: var(--accent); opacity: 1; }
</style>

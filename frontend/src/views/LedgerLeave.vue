<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import PageHead from '../components/PageHead.vue'
import InfoTooltip from '../components/InfoTooltip.vue'
import Pager from '../components/Pager.vue'
import Modal from '../components/Modal.vue'
import TimeField from '../components/TimeField.vue'
import ImportModal from '../components/ImportModal.vue'
import Icon from '../components/Icon.vue'
import DateRangePicker from '../components/DateRangePicker.vue'
import { api, download } from '../api'
import { flashRowAtRetry, hashParam } from '../utils/flash'
import { fmt, toast, state, can } from '../store'

const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(20)
const sum = ref(0)
const loading = ref(false)
const showDept = ref(localStorage.getItem('tx4.col.dept.v2') === '1')
function toggleDept() {
  showDept.value = !showDept.value
  localStorage.setItem('tx4.col.dept.v2', showDept.value ? '1' : '0')
}

const ORIGIN_LABEL = { '-1': '作废', '0': '正常录入', '1': '补录', '2': '导入' }
function goSource(r) {
  if (r.disputeId) { location.hash = '#/approval?disputeId=' + r.disputeId; return }
  if (r.appealId) { location.hash = '#/approval?appealId=' + r.appealId; return }
  location.hash = '#/approval?highlight=' + encodeURIComponent(r.bizNo || '')
}

function originTag(o) {
  o = String(o)
  return o === '-1' ? 'tag-neutral' : o === '1' ? 'tag-info' : o === '2' ? 'tag-warn' : 'tag-ok'
}

const f = ref({ keyword: '', dateFrom: '', dateTo: '', dept: '', position: '', status: 'ALL', sort: 'date', order: 'desc' })

const entryOpen = ref(false)
const importOpen = ref(false)
const editId = ref(null)
const items = ref([])

const DRAFT_KEY = 'tx4.draft.leave'
function saveDraft() { try { sessionStorage.setItem(DRAFT_KEY, JSON.stringify(items.value)) } catch (e) {} }
function readDraft() {
  try {
    const v = JSON.parse(sessionStorage.getItem(DRAFT_KEY) || 'null')
    return Array.isArray(v) && v.length ? v : null
  } catch (e) { return null }
}
function clearDraft() { try { sessionStorage.removeItem(DRAFT_KEY) } catch (e) {} }
const submitting = ref(false)
const voidTarget = ref(null)
const voidReason = ref('')
const restoreTarget = ref(null)
const restoreReason = ref('')

const MAX = state.meta?.rules?.maxLvBatch || 10
const staff = computed(() => state.meta.staff || [])
const depts = computed(() => state.meta.departments || [])
const positions = computed(() => state.meta.positions || [])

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

function syncUrl() {
  const q = new URLSearchParams()
  Object.entries(f.value).forEach(([k, v]) => {
    if (v !== '' && v !== null && v !== undefined && !(k === 'status' && v === 'ALL')) q.set(k, v)
  })
  if (page.value > 1) q.set('page', page.value)
  // 不用 route.path（这两个页面没有注入 useRoute），直接用当前地址的路径部分
  const base = (location.hash.split('?')[0] || '#/')
  const url = base + (q.toString() ? '?' + q.toString() : '')
  if (location.hash !== url) history.replaceState(null, '', url)
}

function readUrl() {
  const q = new URLSearchParams(location.hash.split('?')[1] || '')
  q.forEach((v, k) => { if (k in f.value) f.value[k] = v })
  if (q.get('page')) page.value = Number(q.get('page')) || 1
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
    if (f.value.status === 'ALL') delete params.status
    const d = await api.get('/leave', params)
    rows.value = d.rows
    flashFromUrl()
    total.value = d.total
    sum.value = d.rows.reduce((a, r) => a + Number(r.hours || 0), 0)
  } finally {
    loading.value = false
  }
}
watch(items, () => { if (entryOpen.value) saveDraft() }, { deep: true })

onMounted(() => { readUrl(); load() })

const exporting = ref(false)
async function doExport() {
  exporting.value = true
  try {
    const p = new URLSearchParams()
    Object.entries(f.value).forEach(([k, v]) => { if (v) p.append(k, v) })
    await download('/leave/export?' + p.toString(), '调休台账-' + new Date().toISOString().slice(0, 10) + '.xlsx')
    toast('已导出当前筛选结果')
  } catch (e) { toast(e.message, 'danger') } finally { exporting.value = false }
}

function reset() {
  f.value = { keyword: '', dateFrom: '', dateTo: '', dept: '', position: '', status: 'ALL' }
  page.value = 1; load()
}
function changePage(p) { page.value = p; load() }
function changeSize(s) { size.value = s; page.value = 1; load() }

function blankRow() { return { userId: '', date: '', start: '', end: '', remark: '', calcMode: 'AUTO', err: '', calc: null } }

function openCreate() { editId.value = null; items.value = readDraft() || [blankRow()]; entryOpen.value = true }

function openEdit(r) {
  editId.value = r.id
  items.value = [{
    userId: r.userId, date: r.useDate,
    start: (r.startTime || '').slice(0, 5), end: (r.endTime || '').slice(0, 5),
    remark: r.remark || '', calcMode: r.calcMode || 'AUTO', err: '', calc: null
  }]
  entryOpen.value = true
}

function addRow() {
  if (items.value.length >= MAX) { toast(`一次最多 ${MAX} 条调休记录`, 'warn'); return }
  items.value.push(blankRow())
}
function delRow(i) { items.value.splice(i, 1); if (!items.value.length) items.value.push(blankRow()) }

async function recalc(row) {
  row.err = ''; row.calc = null
  if (!row.start || !row.end) return
  try {
    const r = await api.get('/meta/calc-leave', { start: row.start, end: row.end, date: row.date || '', mode: row.calcMode })
    row.calc = r
    if (r.error) row.err = r.error
    if (row.date && r.rest) row.err = '调休不能选择节假日或周末（补班日除外）'
  } catch (e) {}
}

const canSubmit = computed(() => items.value.every(r => r.userId && r.date && r.start && r.end && !r.err
  && (r.calcMode !== 'STANDARD' || String(r.remark || '').trim())))

async function submit() {
  if (!canSubmit.value) { toast('还有未填完或校验未通过的记录', 'warn'); return }
  submitting.value = true
  try {
    const payload = items.value.map(r => ({
      userId: r.userId, date: r.date, start: r.start, end: r.end, remark: r.remark, calcMode: r.calcMode
    }))
    if (editId.value) {
      await api.put('/leave/' + editId.value, payload[0]); toast('记录已更新')
    } else if (payload.length === 1) {
      await api.post('/leave', payload[0]); toast('已录入 1 条调休')
    } else {
      await api.post('/leave/batch', { items: payload }); toast(`已录入 ${payload.length} 条调休`)
    }
    clearDraft()
    entryOpen.value = false
    load()
  } catch (e) {
    toast(e.message, 'danger')
  } finally {
    submitting.value = false
  }
}

async function doVoid() {
  if (!voidReason.value.trim()) { toast('请填写作废原因', 'warn'); return }
  try {
    await api.post(`/leave/${voidTarget.value.id}/void`, { reason: voidReason.value })
    toast('已作废，余额已回退'); voidTarget.value = null; voidReason.value = ''; load()
  } catch (e) { toast(e.message, 'danger') }
}

async function doRestore() {
  if (!restoreReason.value.trim()) { toast('请填写还原原因', 'warn'); return }
  try {
    await api.post(`/leave/${restoreTarget.value.id}/restore`, { reason: restoreReason.value })
    toast('已还原'); restoreTarget.value = null; restoreReason.value = ''; load()
  } catch (e) { toast(e.message, 'danger') }
}
</script>

<template>
  <div>
    <PageHead title="调休台账">
      <template #title-extra>
        <InfoTooltip content="自动模式扣除午休 12:30-14:00（09:00-18:00 记 7.5 小时）；标准模式按区间总时长计算且备注必填。节假日与周末不可申请（补班日除外），0:00-9:00、18:00-24:00 不可申请，时长 30 分钟一档。" :max-width="360" />
      </template>
      <template #actions>
        <button class="btn" :disabled="exporting" @click="doExport">
          <Icon name="download" :size="16" />{{ exporting ? '导出中…' : '导出' }}
        </button>
        <button v-if="can('ledger-leave', 'create')" class="btn" @click="importOpen = true">
          <Icon name="upload" :size="16" />批量导入
        </button>
        <button v-if="can('ledger-leave', 'create')" class="btn btn-primary" @click="openCreate">
          <Icon name="plus" :size="16" />录入调休
        </button>
      </template>
    </PageHead>

    <div class="card">
      <div class="card-body tight">
        <div class="filter-row">
          <div class="search-box" style="position:relative">
            <Icon name="search" :size="16" />
            <input v-model="f.keyword" class="input" placeholder="姓名 / 备注模糊查询" style="width:210px"
                   @keyup.enter="page = 1; load()" />
          </div>
          <select v-model="f.dept" class="select" style="width:150px" @change="page = 1; load()">
            <option value="">全部部门</option>
            <option v-for="d in depts" :key="d" :value="d">{{ d }}</option>
          </select>
          <select v-model="f.position" class="select" style="width:160px" @change="page = 1; load()">
            <option value="">全部岗位</option>
            <option v-for="p in positions" :key="p" :value="p">{{ p }}</option>
          </select>
          <DateRangePicker v-model:start="f.dateFrom" v-model:end="f.dateTo" width="248px" @change="page = 1; load()" />
          <select v-model="f.status" class="select" style="width:120px" @change="page = 1; load()">
            <option value="ALL">全部状态</option>
            <option value="NORMAL">正常</option>
            <option value="VOID">已作废</option>
          </select>
          <button class="btn-reset" @click="reset"><Icon name="refresh" :size="14" />重置</button>
        </div>
      </div>

      <div class="table-wrap" style="border:none;border-radius:0">
        <table class="table table-center keep-cols" :class="{ 'hide-dept': !showDept }">
          <thead>
            <tr>
              <th class="sortable" @click="setSort('name')">
                员工<i class="sort-ind" :class="{ on: sortDir('name') }">{{ sortIcon('name') }}</i>
                <button type="button" class="dept-toggle" :class="{ on: showDept }"
                        :title="showDept ? '隐藏部门列' : '显示部门列'" @click.stop="toggleDept">
                  <svg width="13" height="11" viewBox="0 0 13 11" aria-hidden="true">
                    <path d="M5.2 1.2L1.4 5.5l3.8 4.3z" fill="currentColor"/>
                    <path d="M7.8 1.2l3.8 4.3-3.8 4.3z" fill="currentColor"/>
                  </svg>
                </button>
              </th>
              <th>部门</th>
              <th class="sortable" @click="setSort('date')">日期<i class="sort-ind" :class="{ on: sortDir('date') }">{{ sortIcon('date') }}</i></th>
              <th>开始</th><th>结束</th>
              <th class="sortable" @click="setSort('hours')">使用时长<i class="sort-ind" :class="{ on: sortDir('hours') }">{{ sortIcon('hours') }}</i></th>
              <th>来源</th><th>备注</th><th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="r in rows" :key="r.id" :class="{ 'row-void': r.status === 'VOID' }" :data-appeal="r.appealId" :data-rowid="r.id">
              <td><b>{{ r.name }}</b><div class="cell-sub">{{ r.position }}</div></td>
              <td class="sm muted">{{ r.department }}</td>
              <td class="sm">{{ r.useDate }}</td>
              <td class="sm">{{ (r.startTime || '').slice(0, 5) }}</td>
              <td class="sm">{{ (r.endTime || '').slice(0, 5) }}</td>
              <td class="num"><b class="num-neg">{{ fmt(r.hours) }}</b></td>
              <td>
                <span class="tag" :class="originTag(r.origin)"
                      :style="{ cursor: (r.appealId || r.disputeId) ? 'pointer' : 'default' }"
                      :title="(r.appealId || r.disputeId) ? '点击查看对应审批单' : ''"
                      @click="(r.appealId || r.disputeId) && goSource(r)">{{ ORIGIN_LABEL[String(r.origin)] || '正常录入' }}</span>
              </td>
              <td class="sm muted" style="max-width:220px">
                {{ r.remark || '—' }}
              </td>
              <td>
                <div class="row-actions">
                  <template v-if="r.status === 'NORMAL'">
                    <button class="ibtn" title="修改" @click="openEdit(r)"><Icon name="edit" :size="15" /></button>
                    <button class="ibtn danger" title="作废" @click="voidTarget = r"><Icon name="trash" :size="15" /></button>
                  </template>
                  <button v-else class="ibtn" title="还原" @click="restoreTarget = r"><Icon name="undo" :size="15" /></button>
                </div>
              </td>
            </tr>
            <tr v-if="!rows.length && !loading"><td colspan="8">
              <div class="empty" style="padding:32px 0"><div class="t1">当前筛选下没有记录</div></div>
            </td></tr>
          </tbody>
        </table>
      </div>
      <div class="flex" style="align-items:center;justify-content:space-between;padding:0 4px">
             <span class="sm muted">本页合计 <b class="num-neg">{{ fmt(sum) }}</b> h</span>
             <Pager :total="total" :page="page" :size="size" @update:page="changePage" @update:size="changeSize" />
           </div>
    </div>

    <Modal v-if="entryOpen" :title="editId ? '修改调休记录' : `录入调休（一次最多 ${MAX} 条）`" width="xxwide"
           @close="entryOpen = false" @ok="submit" :ok-loading="submitting" :ok-text="editId ? '保存修改' : '提交录入'">
      <div v-for="(row, i) in items" :key="i" class="entry-row">
        <div class="entry-head">
          <span class="tag tag-neutral">第 {{ i + 1 }} 条</span>
          <button v-if="!editId && items.length > 1" class="ibtn danger" title="删除这一条" @click="delRow(i)">
            <Icon name="close" :size="14" />
          </button>
        </div>
        <div class="entry-grid">
          <div class="form-item">
            <label class="form-label"><span class="req">*</span>员工</label>
            <select v-model="row.userId" class="select">
              <option value="">请选择员工</option>
              <option v-for="s in staff" :key="s.id" :value="s.id">{{ s.name }}（{{ s.position }}）</option>
            </select>
          </div>
          <div class="form-item">
            <label class="form-label"><span class="req">*</span>调休日期</label>
            <input v-model="row.date" class="input" type="date" @change="recalc(row)" />
          </div>
          <div class="form-item">
            <label class="form-label"><span class="req">*</span>开始时间</label>
            <TimeField v-model="row.start" @change="recalc(row)" />
          </div>
          <div class="form-item">
            <label class="form-label"><span class="req">*</span>结束时间</label>
            <TimeField v-model="row.end" @change="recalc(row)" />
          </div>
          <div class="form-item">
            <label class="form-label">计算模式</label>
            <select v-model="row.calcMode" class="select" @change="recalc(row)">
              <option value="AUTO">自动（扣除午休）</option>
              <option value="STANDARD">标准（不扣除，备注必填）</option>
            </select>
          </div>
          <div class="form-item">
            <label class="form-label">使用时长</label>
            <input class="input" :value="row.calc ? fmt(row.calc.hours) + ' h' : '—'" disabled />
          </div>
          <div class="form-item" style="grid-column:span 2">
            <label class="form-label">
              <span v-if="row.calcMode === 'STANDARD'" class="req">*</span>备注
            </label>
            <input v-model="row.remark" class="input" maxlength="200"
                   :placeholder="row.calcMode === 'STANDARD' ? '标准模式必填：说明休息时间未休息' : '事由（选填）'" />
          </div>
        </div>
        <div v-if="row.err" class="form-error show">{{ row.err }}</div>
        <div v-else-if="row.calc" class="form-tip">
          区间 {{ fmt(row.calc.rawHours) }} h<span v-if="row.calc.deducted > 0">，扣除午休 {{ fmt(row.calc.deducted) }} h</span>
          ，实际使用 <b>{{ fmt(row.calc.hours) }} h</b>，将从余额中扣减
        </div>
      </div>
      <button v-if="!editId && items.length < MAX" class="btn" style="margin-top:10px" @click="addRow">
        <Icon name="plus" :size="16" />再加一条（{{ items.length }}/{{ MAX }}）
      </button>
    </Modal>

    <ImportModal v-if="importOpen" kind="leave" title="批量导入调休台账"
                 @close="importOpen = false" @done="load" />

    <Modal v-if="voidTarget" title="作废调休记录" width="wide" @close="voidTarget = null" @ok="doVoid" ok-text="确认作废">
      <div class="alert" style="margin-bottom:12px"><span class="icon">!</span>
        <div>{{ voidTarget.name }} · {{ voidTarget.useDate }} · {{ fmt(voidTarget.hours) }} h。作废后余额自动回补。</div>
      </div>
      <div class="form-item">
        <label class="form-label"><span class="req">*</span>作废原因</label>
        <textarea v-model="voidReason" class="input" rows="3"></textarea>
      </div>
    </Modal>

    <Modal v-if="restoreTarget" title="还原调休记录" width="wide" @close="restoreTarget = null" @ok="doRestore" ok-text="确认还原">
      <div class="form-item">
        <label class="form-label"><span class="req">*</span>还原原因</label>
        <textarea v-model="restoreReason" class="input" rows="3"></textarea>
      </div>
    </Modal>
  </div>
</template>

<style>
.sortable { cursor: pointer; user-select: none; white-space: nowrap; }
.sortable:hover { color: var(--accent-text); }
.sort-ind { font-style: normal; font-size: 10px; margin-left: 3px; color: var(--text-3); opacity: .55; }
.sort-ind.on { color: var(--accent); opacity: 1; }
</style>

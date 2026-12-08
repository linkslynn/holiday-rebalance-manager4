<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import PageHead from '../components/PageHead.vue'
import Pager from '../components/Pager.vue'
import Modal from '../components/Modal.vue'
import ImportModal from '../components/ImportModal.vue'
import AttachBox from '../components/AttachBox.vue'
import TimeField from '../components/TimeField.vue'
import InfoTooltip from '../components/InfoTooltip.vue'
import Icon from '../components/Icon.vue'
import DateRangePicker from '../components/DateRangePicker.vue'
import { api, download } from '../api'
import { flashRowAtRetry, hashParam } from '../utils/flash'
import { fmt, toast, state, DAY_LABEL, can } from '../store'

const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(20)
const sum = ref(0)
const loading = ref(false)
const SRC_LABEL = { APPEAL: '补录', DISPUTE: '疑问', IMPORT: '导入', SYSTEM: '系统' }
function goSource(r) {
  if (r.source === 'DISPUTE') { location.hash = '#/my-applications?highlight=' + encodeURIComponent(r.bizNo || ''); return }
  if (r.disputeId) { location.hash = '#/approval?disputeId=' + r.disputeId; return }
  if (r.appealId) { location.hash = '#/approval?appealId=' + r.appealId; return }
  location.hash = '#/approval?highlight=' + encodeURIComponent(r.bizNo || '')
}

const showDept = ref(localStorage.getItem('tx4.col.dept.v2') === '1')
function toggleDept() {
  showDept.value = !showDept.value
  localStorage.setItem('tx4.col.dept.v2', showDept.value ? '1' : '0')
}

const ORIGIN_LABEL = { '-1': '作废', '0': '正常录入', '1': '补录', '2': '导入' }
function originTag(o) {
  o = String(o)
  return o === '-1' ? 'tag-neutral' : o === '1' ? 'tag-info' : o === '2' ? 'tag-warn' : 'tag-ok'
}

const f = ref({ keyword: '', dateFrom: '', dateTo: '', dept: '', position: '', status: 'ALL', sort: 'date', order: 'desc' })

const entryOpen = ref(false)
const DRAFT_KEY = 'tx4.draft.overtime'
function saveDraft() { try { sessionStorage.setItem(DRAFT_KEY, JSON.stringify(items.value)) } catch (e) {} }
function readDraft() {
  try {
    const v = JSON.parse(sessionStorage.getItem(DRAFT_KEY) || 'null')
    return Array.isArray(v) && v.length ? v : null
  } catch (e) { return null }
}
function clearDraft() { try { sessionStorage.removeItem(DRAFT_KEY) } catch (e) {} }
const importOpen = ref(false)
const editId = ref(null)
const items = ref([])
const submitting = ref(false)
const voidTarget = ref(null)
const voidReason = ref('')
const restoreTarget = ref(null)
const restoreReason = ref('')

const MAX = state.meta?.rules?.maxOtBatch || 5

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

/** 筛选与排序写入地址栏，刷新/分享可还原 */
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
    const d = await api.get('/overtime', params)
    rows.value = d.rows
    flashFromUrl()
    total.value = d.total
    sum.value = d.rows.reduce((a, r) => a + Number(r.convertedHours || 0), 0)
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
    await download('/overtime/export?' + p.toString(), '加班台账-' + new Date().toISOString().slice(0, 10) + '.xlsx')
    toast('已导出当前筛选结果')
  } catch (e) { toast(e.message, 'danger') } finally { exporting.value = false }
}

function reset() {
  f.value = { keyword: '', dateFrom: '', dateTo: '', dept: '', position: '', status: 'ALL' }
  page.value = 1
  load()
}
function changePage(p) { page.value = p; load() }
function changeSize(s) { size.value = s; page.value = 1; load() }

function blankRow() {
  return {
    userId: '', date: '', mode: '', calcMode: '', start: '', end: '', clock: '',
    convertedHours: '', remark: '', attachments: [], calc: null, err: ''
  }
}

function openCreate() {
  editId.value = null
  items.value = readDraft() || [blankRow()]
  entryOpen.value = true
}

function openEdit(r) {
  editId.value = r.id
  items.value = [{
    userId: r.userId, date: r.overtimeDate, mode: r.mode, calcMode: r.calcMode || '',
    attachments: [],
    start: (r.startTime || '').slice(0, 5), end: (r.endTime || '').slice(0, 5),
    clock: (r.clockTime || '').slice(0, 5),
    convertedHours: fmt(r.convertedHours), remark: r.remark || '', calc: null, err: ''
  }]
  entryOpen.value = true
}

function addRow() {
  if (items.value.length >= MAX) { toast(`一次最多 ${MAX} 条加班记录`, 'warn'); return }
  items.value.push(blankRow())
}
function delRow(i) { items.value.splice(i, 1); if (!items.value.length) items.value.push(blankRow()) }

async function recalc(row) {
  row.err = ''
  row.calc = null
  if (row.mode !== 'OVERTIME' || !row.calcMode || !row.date || !row.start || !row.end) return
  try {
    const r = await api.get('/meta/calc-overtime', { date: row.date, start: row.start, end: row.end, mode: row.calcMode })
    row.calc = r
    if (r.error) row.err = r.error
  } catch (e) { /* 忽略即时校验异常 */ }
}

const rowConverted = row => {
  if (row.mode === 'MANUAL') return Number(row.convertedHours || 0)
  return row.calc ? row.calc.converted : 0
}

const canSubmit = computed(() => items.value.every(r => {
  if (!r.userId || !r.date || !r.mode) return false
  if (r.mode === 'OVERTIME' && !r.calcMode) return false
  if (r.mode === 'MANUAL') return Number(r.convertedHours) > 0 && !r.err
  if (!r.clock) return false
  if (r.calcMode === 'STANDARD' && !String(r.remark || '').trim()) return false
  if (r.mode === 'MANUAL' && !String(r.remark || '').trim()) return false
  return r.start && r.end && !r.err
}))

/** 选日期：回显日类型；工作日/补班日默认 18:30 起算 */
function onDate(row) {
  row.calc = null
  row.err = ''
  if (!row.date) return
  api.get('/meta/day-type', { date: row.date }).then(d => {
    row.dayType = d.dayType
    row.ratio = d.ratio
    if (!row.start && (d.dayType === 'WORKDAY' || d.dayType === 'MAKEUP')) row.start = '18:30'
    recalc(row)
  }).catch(() => recalc(row))
}

async function submit() {
  if (!canSubmit.value) { toast('还有未填完或校验未通过的记录', 'warn'); return }
  submitting.value = true
  try {
    const payload = items.value.map(r => ({
      userId: r.userId, date: r.date, mode: r.mode, calcMode: r.mode === 'OVERTIME' ? r.calcMode : null,
      start: r.mode === 'MANUAL' ? null : r.start,
      end: r.mode === 'MANUAL' ? null : r.end,
      clock: r.mode === 'MANUAL' ? null : r.clock,
      convertedHours: r.mode === 'MANUAL' ? Number(r.convertedHours) : null,
      remark: r.remark,
      attachmentIds: (r.attachments || []).map(a => a.id)
    }))
    if (editId.value) {
      await api.put('/overtime/' + editId.value, payload[0])
      toast('记录已更新')
    } else if (payload.length === 1) {
      await api.post('/overtime', payload[0])
      toast('已录入 1 条加班')
    } else {
      await api.post('/overtime/batch', { items: payload })
      toast(`已录入 ${payload.length} 条加班`)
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
    await api.post(`/overtime/${voidTarget.value.id}/void`, { reason: voidReason.value })
    toast('已作废，余额已回退')
    voidTarget.value = null; voidReason.value = ''
    load()
  } catch (e) { toast(e.message, 'danger') }
}

async function doRestore() {
  if (!restoreReason.value.trim()) { toast('请填写还原原因', 'warn'); return }
  try {
    await api.post(`/overtime/${restoreTarget.value.id}/restore`, { reason: restoreReason.value })
    toast('已还原')
    restoreTarget.value = null; restoreReason.value = ''
    load()
  } catch (e) { toast(e.message, 'danger') }
}

function timeText(r) {
  if (r.mode === 'MANUAL') return '手工填报'
  return `${(r.startTime || '').slice(0, 5)}-${r.crossDay ? '次日 ' : ''}${(r.endTime || '').slice(0, 5)}`
}
</script>

<template>
  <div>
    <PageHead title="加班台账">
      <template #title-extra>
        <InfoTooltip content="自动模式扣除 12:30-14:00、18:00-18:30 休息时段；标准模式按区间总时长计算且备注必填。工作日满 2 小时、休息日与节假日满 3 小时才计入。" :max-width="360" />
      </template>
      <template #actions>
        <button class="btn" :disabled="exporting" @click="doExport">
          <Icon name="download" :size="16" />{{ exporting ? '导出中…' : '导出' }}
        </button>
        <button v-if="can('ledger-overtime', 'create')" class="btn" @click="importOpen = true">
          <Icon name="upload" :size="16" />批量导入
        </button>
        <button v-if="can('ledger-overtime', 'create')" class="btn btn-primary" @click="openCreate">
          <Icon name="plus" :size="16" />录入加班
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
              <th>日类型</th><th>加班时段</th><th>打卡时间</th>
              <th class="sortable" @click="setSort('hours')">加班时长<i class="sort-ind" :class="{ on: sortDir('hours') }">{{ sortIcon('hours') }}</i></th>
              <th>折算系数</th>
              <th class="sortable" @click="setSort('converted')">折算时长<i class="sort-ind" :class="{ on: sortDir('converted') }">{{ sortIcon('converted') }}</i></th>
              <th>来源</th><th>备注</th><th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="r in rows" :key="r.id" :class="{ 'row-void': r.status === 'VOID' }" :data-appeal="r.appealId" :data-rowid="r.id">
              <td><b>{{ r.name }}</b><div class="cell-sub">{{ r.position }}</div></td>
              <td class="sm muted">{{ r.department }}</td>
              <td class="sm">{{ r.overtimeDate }}</td>
              <td><span class="tag tag-neutral">{{ DAY_LABEL[r.dayType] || r.dayType }}</span></td>
              <td class="sm">{{ timeText(r) }}</td>
              <td class="sm muted">{{ r.clockTime ? r.clockTime.slice(0, 5) : '—' }}</td>
              <td class="num">{{ fmt(r.rawHours) }}</td>
              <td class="num">{{ r.ratio === null ? '—' : r.ratio }}</td>
              <td class="num"><b class="num-pos">{{ fmt(r.convertedHours) }}</b></td>
              <td>
                <span class="tag" :class="originTag(r.origin)"
                      :style="{ cursor: (r.appealId || r.disputeId) ? 'pointer' : 'default' }"
                      :title="(r.appealId || r.disputeId) ? '点击查看对应审批单' : ''"
                      @click="(r.appealId || r.disputeId) && goSource(r)">{{ ORIGIN_LABEL[String(r.origin)] || '正常录入' }}</span>
              </td>
              <td class="sm muted" style="max-width:200px">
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
            <tr v-if="!rows.length && !loading"><td colspan="11">
              <div class="empty" style="padding:32px 0"><div class="t1">当前筛选下没有记录</div></div>
            </td></tr>
          </tbody>
        </table>
      </div>
      <div class="flex" style="align-items:center;justify-content:space-between;padding:0 4px">
             <span class="sm muted">本页合计 <b class="num-pos">{{ fmt(sum) }}</b> h</span>
             <Pager :total="total" :page="page" :size="size" @update:page="changePage" @update:size="changeSize" />
           </div>
    </div>

    <!-- 录入 / 修改 -->
    <Modal v-if="entryOpen" :title="editId ? '修改加班记录' : `录入加班（一次最多 ${MAX} 条）`" width="xxwide"
           @close="entryOpen = false" @ok="submit" :ok-loading="submitting" :ok-text="editId ? '保存修改' : '提交录入'">
      <div class="entry-rows">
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
              <label class="form-label"><span class="req">*</span>日期</label>
              <input v-model="row.date" class="input" type="date" @change="onDate(row)" />
            </div>
            <div class="form-item">
              <label class="form-label"><span class="req">*</span>模式<InfoTooltip content="1. 加班转休：正常工作日和法定节假日加班转调休；\n2. 其他转休：非加班转休，如项目奖励、领导特批等除加班外的转休时长。" :max-width="280" /></label>
              <select v-model="row.mode" class="select" @change="row.start = ''; row.end = ''; row.clock = ''; row.convertedHours = ''; row.calc = null; if (row.mode === 'MANUAL') row.calcMode = ''">
                <option value="">请选择模式</option>
                <option value="OVERTIME">加班转休</option>
                <option value="MANUAL">其他转休（手工填时长）</option>
              </select>
            </div>
            <div v-if="row.mode === 'OVERTIME'" class="form-item">
              <label class="form-label"><span class="req">*</span>计算模式<InfoTooltip content="自动：扣除 12:30-14:00、18:00-18:30 休息时段；\n标准：按区间总时长计算，不扣除，备注必填。" :max-width="240" /></label>
              <select v-model="row.calcMode" class="select" @change="recalc(row)">
                <option value="">请选择计算模式</option>
                <option value="AUTO">自动（扣除休息时段）</option>
                <option value="STANDARD">标准（不扣除，备注必填）</option>
              </select>
            </div>
            <div class="form-item">
              <label class="form-label">日类型</label>
              <input class="input" :value="DAY_LABEL[row.dayType || (row.calc && row.calc.dayType)] || (row.date ? '按日历自动判定' : '先选日期')" disabled />
            </div>
            <template v-if="row.mode === 'OVERTIME'">
              <div class="form-item">
                <label class="form-label"><span class="req">*</span>开始时间<InfoTooltip content="工作日/补班日：18:30-次日 02:00 可填（09:00-18:00 为上班时段）；休息日/节假日：全天可填（02:00-08:00 除外）" :max-width="300" /></label>
                <TimeField v-model="row.start" @change="recalc(row)" />
              </div>
              <div class="form-item">
                <label class="form-label"><span class="req">*</span>结束时间<InfoTooltip content="跨午夜加班请正常选择次日时间，系统将自动识别并计算。" :max-width="240" /></label>
                <TimeField v-model="row.end" @change="recalc(row)" />
              </div>
              <div class="form-item">
                <label class="form-label"><span class="req">*</span>打卡时间</label>
                <input v-model="row.clock" class="input" type="time" @change="recalc(row)" />
              </div>
            </template>
            <div class="form-item">
              <label class="form-label">
                {{ row.mode === 'MANUAL' ? '折算时长（必填）' : '折算时长（自动）' }}
              </label>
              <input v-if="row.mode === 'MANUAL'" v-model="row.convertedHours" class="input" type="number" min="0.5" step="0.5" />
              <input v-else class="input" :value="row.calc ? fmt(row.calc.converted) + ' h' : '—'" disabled />
            </div>
            <div class="form-item" style="grid-column:span 2">
              <label class="form-label">
                <span v-if="row.calcMode === 'STANDARD' || row.mode === 'MANUAL'" class="req">*</span>备注
              </label>
              <textarea v-model="row.remark" class="input note-area" rows="1" maxlength="200"
                     :placeholder="row.mode === 'MANUAL' ? '其他转休必填：说明事由（如项目奖励、领导特批）'
                                    : (row.calcMode === 'STANDARD' ? '标准模式必填：说明休息时间未休息（如：值班期间未休午休）' : '事由，便于日后核对')" />
            </div>
            <div class="form-item" style="grid-column:1 / -1">
              <label class="form-label">凭证（本条记录）<InfoTooltip content="支持 jpg / png / pdf，单张不超过 15MB；打卡截图或领导知情聊天记录。" :max-width="240" /></label>
              <AttachBox v-model="row.attachments" biz-type="OVERTIME" :max="3" />
            </div>
          </div>
          <div v-if="row.err" class="form-error show">{{ row.err }}</div>
          <div v-else-if="row.calc && row.calc.note" class="form-tip" style="color:var(--info)">{{ row.calc.note }}</div>
          <div v-else-if="row.calc && row.calc.hint" class="form-tip">{{ row.calc.hint }}</div>
          <div v-else-if="row.calc" class="form-tip">
            区间 {{ fmt(row.calc.rawHours) }} h<span v-if="row.calc.deducted > 0">，扣除休息 {{ fmt(row.calc.deducted) }} h</span>
            ，计入 {{ fmt(row.calc.hours) }} h × 系数 {{ row.calc.ratio }} = 折算 <b>{{ fmt(row.calc.converted) }}</b> h
          </div>
        </div>
      </div>
      <button v-if="!editId && items.length < MAX" class="btn" style="margin-top:10px" @click="addRow">
        <Icon name="plus" :size="16" />再加一条（{{ items.length }}/{{ MAX }}）
      </button>
    </Modal>

    <ImportModal v-if="importOpen" kind="overtime" title="批量导入加班台账"
                 @close="importOpen = false" @done="load" />

    <!-- 作废 -->
    <Modal v-if="voidTarget" title="作废加班记录" width="wide" @close="voidTarget = null" @ok="doVoid" ok-text="确认作废">
      <div class="alert" style="margin-bottom:12px"><span class="icon">!</span>
        <div>{{ voidTarget.name }} · {{ voidTarget.overtimeDate }} · 折算 {{ fmt(voidTarget.convertedHours) }} h。作废后余额自动回退，记录保留删除线。</div>
      </div>
      <div class="form-item">
        <label class="form-label"><span class="req">*</span>作废原因</label>
        <textarea v-model="voidReason" class="input" rows="3" placeholder="例如：重复录入 / 日期录错"></textarea>
      </div>
    </Modal>

    <!-- 还原 -->
    <Modal v-if="restoreTarget" title="还原加班记录" width="wide" @close="restoreTarget = null" @ok="doRestore" ok-text="确认还原">
      <div class="form-item">
        <label class="form-label"><span class="req">*</span>还原原因</label>
        <textarea v-model="restoreReason" class="input" rows="3" placeholder="说明为什么要还原这条记录"></textarea>
      </div>
    </Modal>
  </div>
</template>

<style>
.entry-row { border: 1px solid var(--line); border-radius: var(--r-3); padding: 12px 14px; margin-bottom: 12px; background: var(--surface-3); }
.entry-head { display: flex; align-items: center; justify-content: space-between; margin-bottom: 8px; }
.entry-grid { display: grid; grid-template-columns: repeat(5, minmax(0, 1fr)); gap: 12px 14px; }
@media (max-width: 1200px) { .entry-grid { grid-template-columns: repeat(3, minmax(0, 1fr)); } }
@media (max-width: 760px) { .entry-grid { grid-template-columns: 1fr; } }
.note-area { resize: vertical; min-height: 32px; line-height: 1.5; padding: 6px 10px; }
.ibtn.danger:hover { color: var(--danger); }
.sortable { cursor: pointer; user-select: none; white-space: nowrap; }
.sortable:hover { color: var(--accent-text); }
.sort-ind { font-style: normal; font-size: 10px; margin-left: 3px; color: var(--text-3); opacity: .55; }
.sort-ind.on { color: var(--accent); opacity: 1; }
</style>

<script setup>
import { computed, onMounted, ref } from 'vue'
import PageHead from '../components/PageHead.vue'
import Pager from '../components/Pager.vue'
import Modal from '../components/Modal.vue'
import Icon from '../components/Icon.vue'
import { api } from '../api'
import { fmt, toast, state, DAY_LABEL, can } from '../store'

const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(20)
const sum = ref(0)
const loading = ref(false)
const f = ref({ keyword: '', dateFrom: '', dateTo: '', dept: '', position: '', status: 'ALL' })

const entryOpen = ref(false)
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

async function load() {
  loading.value = true
  try {
    const params = { ...f.value, page: page.value, size: size.value }
    if (f.value.status === 'ALL') delete params.status
    const d = await api.get('/overtime', params)
    rows.value = d.rows
    total.value = d.total
    sum.value = d.rows.reduce((a, r) => a + Number(r.convertedHours || 0), 0)
  } finally {
    loading.value = false
  }
}
onMounted(load)

function reset() {
  f.value = { keyword: '', dateFrom: '', dateTo: '', dept: '', position: '', status: 'ALL' }
  page.value = 1
  load()
}
function changePage(p) { page.value = p; load() }
function changeSize(s) { size.value = s; page.value = 1; load() }

function blankRow() {
  return {
    userId: '', date: '', mode: 'OVERTIME', start: '', end: '', clock: '',
    convertedHours: '', remark: '', calc: null, err: ''
  }
}

function openCreate() {
  editId.value = null
  items.value = [blankRow()]
  entryOpen.value = true
}

function openEdit(r) {
  editId.value = r.id
  items.value = [{
    userId: r.userId, date: r.overtimeDate, mode: r.mode,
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
  if (row.mode === 'MANUAL' || !row.date || !row.start || !row.end) return
  try {
    const r = await api.get('/meta/calc-overtime', { date: row.date, start: row.start, end: row.end })
    row.calc = r
    if (r.error) row.err = r.error
  } catch (e) { /* 忽略即时校验异常 */ }
}

const rowConverted = row => {
  if (row.mode === 'MANUAL') return Number(row.convertedHours || 0)
  return row.calc ? row.calc.converted : 0
}

const canSubmit = computed(() => items.value.every(r => {
  if (!r.userId || !r.date) return false
  if (r.mode === 'MANUAL') return Number(r.convertedHours) > 0 && !r.err
  return r.start && r.end && !r.err
}))

async function submit() {
  if (!canSubmit.value) { toast('还有未填完或校验未通过的记录', 'warn'); return }
  submitting.value = true
  try {
    const payload = items.value.map(r => ({
      userId: r.userId, date: r.date, mode: r.mode,
      start: r.mode === 'MANUAL' ? null : r.start,
      end: r.mode === 'MANUAL' ? null : r.end,
      clock: r.mode === 'MANUAL' ? null : r.clock,
      convertedHours: r.mode === 'MANUAL' ? Number(r.convertedHours) : null,
      remark: r.remark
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
    <PageHead title="加班台账" desc="加班按日类型自动折算；工作日满 2 小时、休息日与节假日满 3 小时才计入，休息时段不可申请。">
      <template #actions>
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
          <input v-model="f.dateFrom" class="input" type="date" style="width:148px" @change="page = 1; load()" />
          <span class="range-dash">至</span>
          <input v-model="f.dateTo" class="input" type="date" style="width:148px" @change="page = 1; load()" />
          <select v-model="f.status" class="select" style="width:120px" @change="page = 1; load()">
            <option value="ALL">全部状态</option>
            <option value="NORMAL">正常</option>
            <option value="VOID">已作废</option>
          </select>
          <button class="btn-reset" @click="reset"><Icon name="refresh" :size="14" />重置</button>
          <div style="margin-left:auto" class="sm muted">
            共 {{ total }} 条 · 本页折算合计 <b class="num-pos">{{ fmt(sum) }}</b> h
          </div>
        </div>
      </div>

      <div class="table-wrap" style="border:none;border-radius:0">
        <table class="table table-center">
          <thead>
            <tr>
              <th>员工</th><th>部门</th><th>加班日期</th><th>日类型</th><th>加班时段</th><th>打卡时间</th>
              <th>加班时长</th><th>折算系数</th><th>折算时长</th><th>备注</th><th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="r in rows" :key="r.id" :class="{ 'row-void': r.status === 'VOID' }">
              <td><b>{{ r.name }}</b><div class="cell-sub">{{ r.position }}</div></td>
              <td class="sm muted">{{ r.department }}</td>
              <td class="sm">{{ r.overtimeDate }}</td>
              <td><span class="tag tag-neutral">{{ DAY_LABEL[r.dayType] || r.dayType }}</span></td>
              <td class="sm">{{ timeText(r) }}</td>
              <td class="sm muted">{{ r.clockTime ? r.clockTime.slice(0, 5) : '—' }}</td>
              <td class="num">{{ fmt(r.rawHours) }}</td>
              <td class="num">{{ r.ratio === null ? '—' : r.ratio }}</td>
              <td class="num"><b class="num-pos">{{ fmt(r.convertedHours) }}</b></td>
              <td class="sm muted" style="max-width:200px">{{ r.remark || '—' }}</td>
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
      <Pager :total="total" :page="page" :size="size" @update:page="changePage" @update:size="changeSize" />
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
              <label class="form-label"><span class="req">*</span>加班日期</label>
              <input v-model="row.date" class="input" type="date" @change="recalc(row)" />
            </div>
            <div class="form-item">
              <label class="form-label">模式</label>
              <select v-model="row.mode" class="select" @change="row.start = ''; row.end = ''; row.clock = ''; row.convertedHours = ''; recalc(row)">
                <option value="OVERTIME">加班转休</option>
                <option value="MANUAL">其他转休（手工填时长）</option>
              </select>
            </div>
            <div class="form-item">
              <label class="form-label">日类型</label>
              <input class="input" :value="row.calc ? (DAY_LABEL[row.calc.dayType] || row.calc.dayType) : (row.date ? '按日历自动判定' : '先选日期')" disabled />
            </div>
            <template v-if="row.mode === 'OVERTIME'">
              <div class="form-item">
                <label class="form-label"><span class="req">*</span>开始时间</label>
                <input v-model="row.start" class="input" type="time" step="1800" @change="recalc(row)" />
              </div>
              <div class="form-item">
                <label class="form-label"><span class="req">*</span>结束时间</label>
                <input v-model="row.end" class="input" type="time" step="1800" @change="recalc(row)" />
              </div>
              <div class="form-item">
                <label class="form-label">打卡时间</label>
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
              <label class="form-label">备注</label>
              <input v-model="row.remark" class="input" placeholder="事由，便于日后核对" maxlength="200" />
            </div>
          </div>
          <div v-if="row.err" class="form-error show">{{ row.err }}</div>
          <div v-else-if="row.calc && row.calc.note" class="form-tip" style="color:var(--info)">{{ row.calc.note }}</div>
          <div v-else-if="row.calc && row.calc.hint" class="form-tip">{{ row.calc.hint }}</div>
          <div v-else-if="row.calc" class="form-tip">
            本段 {{ fmt(row.calc.hours) }} h × 系数 {{ row.calc.ratio }} = 折算 <b>{{ fmt(row.calc.converted) }}</b> h
          </div>
        </div>
      </div>
      <button v-if="!editId && items.length < MAX" class="btn" style="margin-top:10px" @click="addRow">
        <Icon name="plus" :size="16" />再加一条（{{ items.length }}/{{ MAX }}）
      </button>
    </Modal>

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
.entry-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(160px, 1fr)); gap: 10px 14px; }
.ibtn.danger:hover { color: var(--danger); }
</style>

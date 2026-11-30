<script setup>
import { computed, onMounted, ref } from 'vue'
import PageHead from '../components/PageHead.vue'
import Pager from '../components/Pager.vue'
import Modal from '../components/Modal.vue'
import Icon from '../components/Icon.vue'
import { api } from '../api'
import { fmt, toast, state, can } from '../store'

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

const MAX = state.meta?.rules?.maxLvBatch || 10
const staff = computed(() => state.meta.staff || [])
const depts = computed(() => state.meta.departments || [])
const positions = computed(() => state.meta.positions || [])

async function load() {
  loading.value = true
  try {
    const params = { ...f.value, page: page.value, size: size.value }
    if (f.value.status === 'ALL') delete params.status
    const d = await api.get('/leave', params)
    rows.value = d.rows
    total.value = d.total
    sum.value = d.rows.reduce((a, r) => a + Number(r.hours || 0), 0)
  } finally {
    loading.value = false
  }
}
onMounted(load)

function reset() {
  f.value = { keyword: '', dateFrom: '', dateTo: '', dept: '', position: '', status: 'ALL' }
  page.value = 1; load()
}
function changePage(p) { page.value = p; load() }
function changeSize(s) { size.value = s; page.value = 1; load() }

function blankRow() { return { userId: '', date: '', start: '', end: '', remark: '', err: '', calc: null } }

function openCreate() { editId.value = null; items.value = [blankRow()]; entryOpen.value = true }

function openEdit(r) {
  editId.value = r.id
  items.value = [{
    userId: r.userId, date: r.useDate,
    start: (r.startTime || '').slice(0, 5), end: (r.endTime || '').slice(0, 5),
    remark: r.remark || '', err: '', calc: null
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
    const r = await api.get('/meta/calc-leave', { start: row.start, end: row.end, date: row.date || '' })
    row.calc = r
    if (r.error) row.err = r.error
    if (row.date && r.rest) row.err = '调休不能选择节假日或周末（补班日除外）'
  } catch (e) {}
}

const canSubmit = computed(() => items.value.every(r => r.userId && r.date && r.start && r.end && !r.err))

async function submit() {
  if (!canSubmit.value) { toast('还有未填完或校验未通过的记录', 'warn'); return }
  submitting.value = true
  try {
    const payload = items.value.map(r => ({
      userId: r.userId, date: r.date, start: r.start, end: r.end, remark: r.remark
    }))
    if (editId.value) {
      await api.put('/leave/' + editId.value, payload[0]); toast('记录已更新')
    } else if (payload.length === 1) {
      await api.post('/leave', payload[0]); toast('已录入 1 条调休')
    } else {
      await api.post('/leave/batch', { items: payload }); toast(`已录入 ${payload.length} 条调休`)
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
    <PageHead title="调休台账" desc="调休不可选节假日与周末（补班日除外）；0:00-9:00、12:30-14:00、18:00-24:00 不可申请；时长 30 分钟一跳。">
      <template #actions>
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
            共 {{ total }} 条 · 本页合计 <b class="num-neg">{{ fmt(sum) }}</b> h
          </div>
        </div>
      </div>

      <div class="table-wrap" style="border:none;border-radius:0">
        <table class="table table-center">
          <thead>
            <tr><th>员工</th><th>部门</th><th>调休日期</th><th>开始</th><th>结束</th><th>使用时长</th><th>备注</th><th>操作</th></tr>
          </thead>
          <tbody>
            <tr v-for="r in rows" :key="r.id" :class="{ 'row-void': r.status === 'VOID' }">
              <td><b>{{ r.name }}</b><div class="cell-sub">{{ r.position }}</div></td>
              <td class="sm muted">{{ r.department }}</td>
              <td class="sm">{{ r.useDate }}</td>
              <td class="sm">{{ (r.startTime || '').slice(0, 5) }}</td>
              <td class="sm">{{ (r.endTime || '').slice(0, 5) }}</td>
              <td class="num"><b class="num-neg">{{ fmt(r.hours) }}</b></td>
              <td class="sm muted" style="max-width:220px">{{ r.remark || '—' }}</td>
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
      <Pager :total="total" :page="page" :size="size" @update:page="changePage" @update:size="changeSize" />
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
            <input v-model="row.start" class="input" type="time" step="1800" @change="recalc(row)" />
          </div>
          <div class="form-item">
            <label class="form-label"><span class="req">*</span>结束时间</label>
            <input v-model="row.end" class="input" type="time" step="1800" @change="recalc(row)" />
          </div>
          <div class="form-item">
            <label class="form-label">使用时长</label>
            <input class="input" :value="row.calc ? fmt(row.calc.hours) + ' h' : '—'" disabled />
          </div>
          <div class="form-item" style="grid-column:span 2">
            <label class="form-label">备注</label>
            <input v-model="row.remark" class="input" placeholder="事由" maxlength="200" />
          </div>
        </div>
        <div v-if="row.err" class="form-error show">{{ row.err }}</div>
        <div v-else-if="row.calc" class="form-tip">本段 {{ fmt(row.calc.hours) }} h，将从余额中扣减</div>
      </div>
      <button v-if="!editId && items.length < MAX" class="btn" style="margin-top:10px" @click="addRow">
        <Icon name="plus" :size="16" />再加一条（{{ items.length }}/{{ MAX }}）
      </button>
    </Modal>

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

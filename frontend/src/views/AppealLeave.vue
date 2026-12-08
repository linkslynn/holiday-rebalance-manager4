<script setup>
import { computed, ref, watch } from 'vue'
import PageHead from '../components/PageHead.vue'
import InfoTooltip from '../components/InfoTooltip.vue'
import AttachBox from '../components/AttachBox.vue'
import TimeField from '../components/TimeField.vue'
import Icon from '../components/Icon.vue'
import { api } from '../api'
import { state, fmt, toast } from '../store'

const MAX = 10
const rows = ref([blank()])

const DRAFT_KEY = 'tx4.draft.appeal.lv'
function saveDraft() { try { sessionStorage.setItem(DRAFT_KEY, JSON.stringify(rows.value)) } catch (e) {} }
function readDraft() {
  try {
    const v = JSON.parse(sessionStorage.getItem(DRAFT_KEY) || 'null')
    return Array.isArray(v) && v.length ? v : null
  } catch (e) { return null }
}
const _draft = readDraft()
if (_draft) rows.value = _draft
watch(rows, () => saveDraft(), { deep: true })

function clearDraft() { try { sessionStorage.removeItem(DRAFT_KEY) } catch (e) {} }
const atts = ref([])
const submitting = ref(false)

function blank() { return { date: '', start: '', end: '', remark: '', calcMode: 'AUTO', calc: null, err: '' } }

function addRow() {
  if (rows.value.length >= MAX) { toast(`一次最多补录 ${MAX} 条`, 'warn'); return }
  rows.value.push(blank())
}
function delRow(i) { rows.value.splice(i, 1); if (!rows.value.length) rows.value.push(blank()) }

async function recalc(r) {
  r.err = ''; r.calc = null
  if (!r.start || !r.end) return
  try {
    const res = await api.get('/meta/calc-leave', { start: r.start, end: r.end, date: r.date || '', mode: r.calcMode })
    r.calc = res
    if (res.error) r.err = res.error
    if (r.date && res.rest) r.err = '调休不能选择节假日或周末（补班日除外）'
  } catch (e) {}
}

const valid = computed(() => rows.value.every(r => r.date && r.start && r.end && !r.err
  && (r.calcMode !== 'STANDARD' || String(r.remark || '').trim())) && atts.value.length > 0)

async function submit() {
  if (!atts.value.length) { toast('补录必须上传凭证', 'warn'); return }
  if (!valid.value) { toast('还有未填完或校验未通过的记录', 'warn'); return }
  submitting.value = true
  try {
    for (const r of rows.value) {
      await api.post('/appeals', {
        kind: 'LV',
        payload: { date: r.date, start: r.start, end: r.end, remark: r.remark, calcMode: r.calcMode },
        attachmentIds: atts.value.map(a => a.id)
      })
    }
    toast(`已提交 ${rows.value.length} 条调休补录`)
    clearDraft()
    rows.value = [blank()]; atts.value = []
  } catch (e) {
    toast(e.message, 'danger')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div>
    <PageHead title="申请补录 · 调休">
      <template #title-extra><InfoTooltip content="漏记的调休使用可以在这里提交。调休时段 0:00-9:00、12:30-14:00、18:00-24:00 不可申请，时长 30 分钟一跳。" :max-width="320" /></template>
      <template #actions><button class="btn" @click="$router.push('/my-applications')">查看我的申请</button></template>
    </PageHead>

    <div class="card">
      <div class="card-body">
        <div v-for="(r, i) in rows" :key="i" class="entry-row">
          <div class="entry-head">
            <span class="tag tag-neutral">第 {{ i + 1 }} 条</span>
            <button v-if="rows.length > 1" class="ibtn danger" title="删除" @click="delRow(i)"><Icon name="close" :size="14" /></button>
          </div>
          <div class="entry-grid">
            <div class="form-item">
              <label class="form-label">申请人</label>
              <input class="input" :value="`${state.user?.name}（${state.user?.position || ''}）`" disabled />
            </div>
            <div class="form-item">
              <label class="form-label"><span class="req">*</span>调休日期</label>
              <input v-model="r.date" class="input" type="date" @change="recalc(r)" />
            </div>
            <div class="form-item">
              <label class="form-label"><span class="req">*</span>开始时间</label>
              <TimeField v-model="r.start" @change="recalc(r)" />
            </div>
            <div class="form-item">
              <label class="form-label"><span class="req">*</span>结束时间</label>
              <TimeField v-model="r.end" @change="recalc(r)" />
            </div>
            <div class="form-item">
              <label class="form-label">计算模式</label>
              <select v-model="r.calcMode" class="select" @change="recalc(r)">
                <option value="AUTO">自动（扣除午休）</option>
                <option value="STANDARD">标准（不扣除，备注必填）</option>
              </select>
            </div>
            <div class="form-item">
              <label class="form-label">使用时长</label>
              <input class="input" :value="r.calc ? fmt(r.calc.hours) + ' h' : '—'" disabled />
            </div>
            <div class="form-item" style="grid-column:span 2">
              <label class="form-label">
                <span v-if="r.calcMode === 'STANDARD'" class="req">*</span>备注
              </label>
              <input v-model="r.remark" class="input" maxlength="200"
                     :placeholder="r.calcMode === 'STANDARD' ? '标准模式必填：说明休息时间未休息' : '事由（选填）'" />
            </div>
          </div>
          <div v-if="r.err" class="form-error show">{{ r.err }}</div>
          <div v-else-if="r.calc" class="form-tip">
            区间 {{ fmt(r.calc.rawHours) }} h<span v-if="r.calc.deducted > 0">，扣除午休 {{ fmt(r.calc.deducted) }} h</span>
            ，实际使用 <b>{{ fmt(r.calc.hours) }} h</b>，审批通过后从余额扣减
          </div>
        </div>

        <button v-if="rows.length < MAX" class="btn" @click="addRow"><Icon name="plus" :size="16" />再加一条（{{ rows.length }}/{{ MAX }}）</button>

        <div class="form-item" style="margin-top:16px">
          <label class="form-label"><span class="req">*</span>凭证附件</label>
          <AttachBox v-model="atts" biz-type="APPEAL" :max="4" />
        </div>

        <div class="flex gap2" style="margin-top:16px">
          <button class="btn btn-primary" :disabled="submitting" @click="submit">
            {{ submitting ? '提交中…' : '提交补录申请' }}
          </button>
          <button class="btn" @click="rows = [blank()]; atts = []">清空</button>
        </div>
      </div>
    </div>
  </div>
</template>

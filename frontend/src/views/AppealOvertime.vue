<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import PageHead from '../components/PageHead.vue'
import InfoTooltip from '../components/InfoTooltip.vue'
import Modal from '../components/Modal.vue'
import AttachBox from '../components/AttachBox.vue'
import TimeField from '../components/TimeField.vue'
import Icon from '../components/Icon.vue'
import { api } from '../api'
import { state, fmt, toast, DAY_LABEL } from '../store'

const rules = computed(() => state.meta.rules || {})
const MAX = 5
const rows = ref([blank()])

const DRAFT_KEY = 'tx4.draft.appeal.ot'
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
const submitting = ref(false)

function blank() {
  return { date: '', mode: '', calcMode: '', start: '', end: '', clock: '', convertedHours: '', remark: '', attachments: [], calc: null, err: '' }
}

function addRow() {
  if (rows.value.length >= MAX) { toast(`一次最多补录 ${MAX} 条`, 'warn'); return }
  rows.value.push(blank())
}
function delRow(i) { rows.value.splice(i, 1); if (!rows.value.length) rows.value.push(blank()) }

async function recalc(r) {
  r.err = ''; r.calc = null
  if (r.mode !== 'OVERTIME' || !r.calcMode || !r.date || !r.start || !r.end) return
  try {
    const res = await api.get('/meta/calc-overtime', { date: r.date, start: r.start, end: r.end, mode: r.calcMode })
    r.calc = res
    if (res.error) r.err = res.error
  } catch (e) {}
}

function onDate(r) {
  r.calc = null
  r.err = ''
  if (!r.date) return
  api.get('/meta/day-type', { date: r.date }).then(d => {
    r.dayType = d.dayType
    if (!r.start && (d.dayType === 'WORKDAY' || d.dayType === 'MAKEUP')) r.start = '18:30'
    recalc(r)
  }).catch(() => recalc(r))
}

const valid = computed(() => rows.value.every(r => r.date && r.mode && (r.mode === 'MANUAL' || r.calcMode) && !r.err
  && (r.mode === 'MANUAL' ? Number(r.convertedHours) > 0 : (r.start && r.end && r.clock))
  && (r.calcMode !== 'STANDARD' || String(r.remark || '').trim())
  && (r.mode !== 'MANUAL' || String(r.remark || '').trim())
  && (r.attachments || []).length > 0))

async function submit() {
  if (!valid.value) { toast('还有未填完或校验未通过的记录', 'warn'); return }
  submitting.value = true
  try {
    for (const r of rows.value) {
      await api.post('/appeals', {
        kind: 'OT',
        payload: {
          date: r.date, mode: r.mode, calcMode: r.mode === 'OVERTIME' ? r.calcMode : null,
          start: r.mode === 'MANUAL' ? null : r.start,
          end: r.mode === 'MANUAL' ? null : r.end,
          clock: r.mode === 'MANUAL' ? null : r.clock,
          convertedHours: r.mode === 'MANUAL' ? Number(r.convertedHours) : null,
          remark: r.remark
        },
        attachmentIds: (r.attachments || []).map(a => a.id)
      })
    }
    toast(`已提交 ${rows.value.length} 条补录申请，等待管理员核对`)
    clearDraft()
    rows.value = [blank()]
  } catch (e) {
    toast(e.message, 'danger')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div>
    <PageHead title="申请补录 · 加班">
      <template #title-extra><InfoTooltip content="漏记的加班可以在这里提交，管理员审批通过后自动入账。凭证为必填项：打卡截图或领导知情的聊天记录。" :max-width="320" /></template>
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
              <label class="form-label"><span class="req">*</span>日期</label>
              <input v-model="r.date" class="input" type="date" @change="onDate(r)" />
            </div>
            <div class="form-item">
              <label class="form-label"><span class="req">*</span>模式<InfoTooltip content="1. 加班转休：正常工作日和法定节假日加班转调休；\n2. 其他转休：非加班转休，如项目奖励、领导特批等除加班外的转休时长。" :max-width="280" /></label>
              <select v-model="r.mode" class="select" @change="r.start = ''; r.end = ''; r.clock = ''; r.convertedHours = ''; r.calc = null; if (r.mode === 'MANUAL') r.calcMode = ''">
                <option value="">请选择模式</option>
                <option value="OVERTIME">加班转休</option>
                <option value="MANUAL">其他转休（手工填时长）</option>
              </select>
            </div>
            <div v-if="r.mode === 'OVERTIME'" class="form-item">
              <label class="form-label"><span class="req">*</span>计算模式<InfoTooltip content="自动：扣除 12:30-14:00、18:00-18:30 休息时段；\n标准：按区间总时长计算，不扣除，备注必填。" :max-width="240" /></label>
              <select v-model="r.calcMode" class="select" @change="recalc(r)">
                <option value="">请选择计算模式</option>
                <option value="AUTO">自动（扣除休息时段）</option>
                <option value="STANDARD">标准（不扣除，备注必填）</option>
              </select>
            </div>
            <div class="form-item">
              <label class="form-label">日类型</label>
              <input class="input" :value="r.calc ? (DAY_LABEL[r.calc.dayType] || r.calc.dayType) : '选日期后自动判定'" disabled />
            </div>
            <template v-if="r.mode === 'OVERTIME'">
              <div class="form-item">
                <label class="form-label"><span class="req">*</span>开始时间<InfoTooltip content="工作日/补班日：18:30-次日 02:00 可填（09:00-18:00 为上班时段）；休息日/节假日：全天可填（02:00-08:00 除外）" :max-width="300" /></label>
                <TimeField v-model="r.start" @change="recalc(r)" />
              </div>
              <div class="form-item">
                <label class="form-label"><span class="req">*</span>结束时间<InfoTooltip content="跨午夜加班请正常选择次日时间，系统将自动识别并计算。" :max-width="240" /></label>
                <TimeField v-model="r.end" @change="recalc(r)" />
              </div>
              <div class="form-item">
                <label class="form-label"><span class="req">*</span>打卡时间</label>
                <input v-model="r.clock" class="input" type="time" @change="recalc(r)" />
              </div>
            </template>
            <div class="form-item">
              <label class="form-label">{{ r.mode === 'MANUAL' ? '折算时长（必填）' : '折算时长（自动）' }}</label>
              <input v-if="r.mode === 'MANUAL'" v-model="r.convertedHours" class="input" type="number" min="0.5" step="0.5" />
              <input v-else class="input" :value="r.calc ? fmt(r.calc.converted) + ' h' : '—'" disabled />
            </div>
            <div class="form-item" style="grid-column:span 2">
              <label class="form-label">
                <span v-if="r.calcMode === 'STANDARD' || r.mode === 'MANUAL'" class="req">*</span>备注
              </label>
              <textarea v-model="r.remark" class="input note-area" rows="1" maxlength="200"
                     :placeholder="r.mode === 'MANUAL' ? '其他转休必填：说明事由（如项目奖励、领导特批）' : (r.calcMode === 'STANDARD' ? '标准模式必填：说明休息时间未休息' : '事由，便于日后核对')" />
            </div>
            <div class="form-item" style="grid-column:1 / -1">
              <label class="form-label"><span class="req">*</span>凭证（本条记录）<InfoTooltip content="支持 jpg / png / pdf，单张不超过 15MB；打卡截图或领导知情聊天记录。" :max-width="240" /></label>
              <AttachBox v-model="r.attachments" biz-type="APPEAL" :max="3" />
            </div>
          </div>
          <div v-if="r.err" class="form-error show">{{ r.err }}</div>
          <div v-else-if="r.calc && r.calc.note" class="form-tip" style="color:var(--info)">{{ r.calc.note }}</div>
          <div v-else-if="r.calc" class="form-tip">
            区间 {{ fmt(r.calc.rawHours) }} h<span v-if="r.calc.deducted > 0">，扣除休息 {{ fmt(r.calc.deducted) }} h</span>
            ，计入 {{ fmt(r.calc.hours) }} h × 系数 {{ r.calc.ratio }} = 折算 <b>{{ fmt(r.calc.converted) }}</b> h
          </div>
        </div>

        <button v-if="rows.length < MAX" class="btn" @click="addRow"><Icon name="plus" :size="16" />再加一条（{{ rows.length }}/{{ MAX }}）</button>

        <div class="form-tip" style="margin-top:8px">凭证按「每条记录」上传（在该条记录下方），与记录一一对应。</div>

        <div class="flex gap2" style="margin-top:16px">
          <button class="btn btn-primary" :disabled="submitting" @click="submit">
            {{ submitting ? '提交中…' : '提交补录申请' }}
          </button>
          <button class="btn" @click="rows = [blank()]">清空</button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import PageHead from '../components/PageHead.vue'
import Modal from '../components/Modal.vue'
import AttachBox from '../components/AttachBox.vue'
import Icon from '../components/Icon.vue'
import { api } from '../api'
import { state, fmt, toast, DAY_LABEL } from '../store'

const rules = computed(() => state.meta.rules || {})
const MAX = 5
const rows = ref([blank()])
const atts = ref([])
const submitting = ref(false)

function blank() {
  return { date: '', mode: 'OVERTIME', start: '', end: '', clock: '', convertedHours: '', remark: '', calc: null, err: '' }
}

function addRow() {
  if (rows.value.length >= MAX) { toast(`一次最多补录 ${MAX} 条`, 'warn'); return }
  rows.value.push(blank())
}
function delRow(i) { rows.value.splice(i, 1); if (!rows.value.length) rows.value.push(blank()) }

async function recalc(r) {
  r.err = ''; r.calc = null
  if (r.mode === 'MANUAL' || !r.date || !r.start || !r.end) return
  try {
    const res = await api.get('/meta/calc-overtime', { date: r.date, start: r.start, end: r.end })
    r.calc = res
    if (res.error) r.err = res.error
  } catch (e) {}
}

const valid = computed(() => rows.value.every(r => r.date && !r.err && (r.mode === 'MANUAL' ? Number(r.convertedHours) > 0 : (r.start && r.end)))
  && atts.value.length > 0)

async function submit() {
  if (!atts.value.length) { toast('补录必须上传打卡证明或领导批准的聊天截图', 'warn'); return }
  if (!valid.value) { toast('还有未填完或校验未通过的记录', 'warn'); return }
  submitting.value = true
  try {
    for (const r of rows.value) {
      await api.post('/appeals', {
        kind: 'OT',
        payload: {
          date: r.date, mode: r.mode,
          start: r.mode === 'MANUAL' ? null : r.start,
          end: r.mode === 'MANUAL' ? null : r.end,
          clock: r.mode === 'MANUAL' ? null : r.clock,
          convertedHours: r.mode === 'MANUAL' ? Number(r.convertedHours) : null,
          remark: r.remark
        },
        attachmentIds: atts.value.map(a => a.id)
      })
    }
    toast(`已提交 ${rows.value.length} 条补录申请，等待管理员核对`)
    rows.value = [blank()]
    atts.value = []
  } catch (e) {
    toast(e.message, 'danger')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div>
    <PageHead title="申请补录 · 加班" desc="漏记的加班可以在这里提交，管理员审批通过后自动入账。凭证为必填项：打卡截图或领导知情的聊天记录。">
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
              <label class="form-label"><span class="req">*</span>加班日期</label>
              <input v-model="r.date" class="input" type="date" @change="recalc(r)" />
            </div>
            <div class="form-item">
              <label class="form-label">模式</label>
              <select v-model="r.mode" class="select" @change="r.start = ''; r.end = ''; r.clock = ''; r.convertedHours = ''; recalc(r)">
                <option value="OVERTIME">加班转休</option>
                <option value="MANUAL">其他转休（手工填时长）</option>
              </select>
            </div>
            <div class="form-item">
              <label class="form-label">日类型</label>
              <input class="input" :value="r.calc ? (DAY_LABEL[r.calc.dayType] || r.calc.dayType) : '选日期后自动判定'" disabled />
            </div>
            <template v-if="r.mode === 'OVERTIME'">
              <div class="form-item">
                <label class="form-label"><span class="req">*</span>开始时间</label>
                <input v-model="r.start" class="input" type="time" step="1800" @change="recalc(r)" />
              </div>
              <div class="form-item">
                <label class="form-label"><span class="req">*</span>结束时间</label>
                <input v-model="r.end" class="input" type="time" step="1800" @change="recalc(r)" />
              </div>
              <div class="form-item">
                <label class="form-label">打卡时间</label>
                <input v-model="r.clock" class="input" type="time" @change="recalc(r)" />
              </div>
            </template>
            <div class="form-item">
              <label class="form-label">{{ r.mode === 'MANUAL' ? '折算时长（必填）' : '折算时长（自动）' }}</label>
              <input v-if="r.mode === 'MANUAL'" v-model="r.convertedHours" class="input" type="number" min="0.5" step="0.5" />
              <input v-else class="input" :value="r.calc ? fmt(r.calc.converted) + ' h' : '—'" disabled />
            </div>
            <div class="form-item" style="grid-column:span 2">
              <label class="form-label">备注</label>
              <input v-model="r.remark" class="input" placeholder="说明这次加班做了什么" maxlength="200" />
            </div>
          </div>
          <div v-if="r.err" class="form-error show">{{ r.err }}</div>
          <div v-else-if="r.calc && r.calc.note" class="form-tip" style="color:var(--info)">{{ r.calc.note }}</div>
          <div v-else-if="r.calc" class="form-tip">
            本段 {{ fmt(r.calc.hours) }} h × 系数 {{ r.calc.ratio }} = 折算 <b>{{ fmt(r.calc.converted) }}</b> h
          </div>
        </div>

        <button v-if="rows.length < MAX" class="btn" @click="addRow"><Icon name="plus" :size="16" />再加一条（{{ rows.length }}/{{ MAX }}）</button>

        <div class="form-item" style="margin-top:16px">
          <label class="form-label"><span class="req">*</span>凭证附件（打卡截图 / 领导知情聊天记录）</label>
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

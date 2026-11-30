<script setup>
import { computed, ref } from 'vue'
import PageHead from '../components/PageHead.vue'
import AttachBox from '../components/AttachBox.vue'
import Icon from '../components/Icon.vue'
import { api } from '../api'
import { state, fmt, toast } from '../store'

const MAX = 10
const rows = ref([blank()])
const atts = ref([])
const submitting = ref(false)

function blank() { return { date: '', start: '', end: '', remark: '', calc: null, err: '' } }

function addRow() {
  if (rows.value.length >= MAX) { toast(`一次最多补录 ${MAX} 条`, 'warn'); return }
  rows.value.push(blank())
}
function delRow(i) { rows.value.splice(i, 1); if (!rows.value.length) rows.value.push(blank()) }

async function recalc(r) {
  r.err = ''; r.calc = null
  if (!r.start || !r.end) return
  try {
    const res = await api.get('/meta/calc-leave', { start: r.start, end: r.end, date: r.date || '' })
    r.calc = res
    if (res.error) r.err = res.error
    if (r.date && res.rest) r.err = '调休不能选择节假日或周末（补班日除外）'
  } catch (e) {}
}

const valid = computed(() => rows.value.every(r => r.date && r.start && r.end && !r.err) && atts.value.length > 0)

async function submit() {
  if (!atts.value.length) { toast('补录必须上传凭证', 'warn'); return }
  if (!valid.value) { toast('还有未填完或校验未通过的记录', 'warn'); return }
  submitting.value = true
  try {
    for (const r of rows.value) {
      await api.post('/appeals', {
        kind: 'LV',
        payload: { date: r.date, start: r.start, end: r.end, remark: r.remark },
        attachmentIds: atts.value.map(a => a.id)
      })
    }
    toast(`已提交 ${rows.value.length} 条调休补录`)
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
    <PageHead title="申请补录 · 调休" desc="漏记的调休使用可以在这里提交。调休时段 0:00-9:00、12:30-14:00、18:00-24:00 不可申请，时长 30 分钟一跳。">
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
              <input v-model="r.start" class="input" type="time" step="1800" @change="recalc(r)" />
            </div>
            <div class="form-item">
              <label class="form-label"><span class="req">*</span>结束时间</label>
              <input v-model="r.end" class="input" type="time" step="1800" @change="recalc(r)" />
            </div>
            <div class="form-item">
              <label class="form-label">使用时长</label>
              <input class="input" :value="r.calc ? fmt(r.calc.hours) + ' h' : '—'" disabled />
            </div>
            <div class="form-item" style="grid-column:span 2">
              <label class="form-label">备注</label>
              <input v-model="r.remark" class="input" placeholder="事由" maxlength="200" />
            </div>
          </div>
          <div v-if="r.err" class="form-error show">{{ r.err }}</div>
          <div v-else-if="r.calc" class="form-tip">本段 {{ fmt(r.calc.hours) }} h，审批通过后从余额扣减</div>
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

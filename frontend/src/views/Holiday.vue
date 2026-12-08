<script setup>
import { computed, onMounted, ref } from 'vue'
import PageHead from '../components/PageHead.vue'
import InfoTooltip from '../components/InfoTooltip.vue'
import Modal from '../components/Modal.vue'
import Icon from '../components/Icon.vue'
import { api } from '../api'
import { toast, DAY_LABEL, can } from '../store'

const year = ref(new Date().getFullYear())
const list = ref([])
const editing = ref(null)
const confirmRisk = ref(false)
const preview = ref(null)
const previewing = ref(false)
const form = ref({ date: '', type: 'RESTDAY', name: '' })

const map = computed(() => {
  const m = {}
  list.value.forEach(x => { m[x.date] = x })
  return m
})

async function load() {
  list.value = await api.get('/holidays', { year: year.value })
}
onMounted(load)

const months = computed(() => {
  const out = []
  for (let m = 1; m <= 12; m++) {
    const first = new Date(year.value, m - 1, 1)
    const days = new Date(year.value, m, 0).getDate()
    const startPad = (first.getDay() + 6) % 7   // 周一为第一列
    const cells = []
    for (let i = 0; i < startPad; i++) cells.push(null)
    for (let d = 1; d <= days; d++) {
      const ds = `${year.value}-${String(m).padStart(2, '0')}-${String(d).padStart(2, '0')}`
      const wd = new Date(year.value, m - 1, d).getDay()
      cells.push({ day: d, date: ds, type: map.value[ds]?.type || (wd === 0 || wd === 6 ? 'RESTDAY' : 'WORKDAY'), rec: map.value[ds] })
    }
    out.push({ m, cells })
  }
  return out
})

function openCell(c) {
  if (!c || !can('holiday', 'update')) return
  editing.value = c
  form.value = { date: c.date, type: c.type, name: c.rec?.name || '' }
  confirmRisk.value = false
  preview.value = null
}

async function save() {
  if (!confirmRisk.value) {
    previewing.value = true
    try {
      preview.value = await api.get('/holidays/preview', { date: form.date, type: form.type })
      confirmRisk.value = true
    } catch (e) { toast(e.message, 'danger') }
    finally { previewing.value = false }
    return
  }
  try {
    const r = await api.post('/holidays', form.value)
    const delta = Number(r?.balanceDelta || 0)
    toast(`已更新并重算历史数据：影响 ${r?.changed ?? 0} 条记录，余额合计 ${delta >= 0 ? '+' : ''}${delta}h`)
    editing.value = null
    confirmRisk.value = false
    preview.value = null
    load()
  } catch (e) { toast(e.message, 'danger') }
}
</script>

<template>
  <div>
    <PageHead title="节假日日历">
      <template #title-extra><InfoTooltip content="日历决定加班折算系数与调休可申请日：工作日与补班日 0.5，休息日与节假日 1。修改属高风险操作，需二次确认。" :max-width="320" /></template>
      <template #actions>
        <button class="btn" @click="year--; load()">上一年</button>
        <span class="tag tag-neutral" style="height:34px;display:inline-flex;align-items:center">{{ year }} 年</span>
        <button class="btn" @click="year++; load()">下一年</button>
      </template>
    </PageHead>

    <div class="card">
      <div class="card-body">
        <div class="cal-legend">
          <span><i class="lg-work"></i>法定工作日</span>
          <span><i class="lg-rest"></i>法定休息日</span>
          <span><i class="lg-holiday"></i>法定节假日</span>
          <span><i class="lg-makeup"></i>补班日</span>
        </div>
        <div class="year-grid">
          <div v-for="mo in months" :key="mo.m" class="month-box">
            <div class="month-title">{{ mo.m }} 月</div>
            <div class="cal-head">
              <span v-for="w in ['一','二','三','四','五','六','日']" :key="w">{{ w }}</span>
            </div>
            <div class="cal-grid">
              <div v-for="(c, i) in mo.cells" :key="i" class="cal-cell"
                   :class="c ? ['t-' + c.type.toLowerCase(), c.rec ? 'has-rec' : ''] : 'empty-cell'"
                   :title="c ? `${c.date} ${DAY_LABEL[c.type]}${c.rec?.name ? ' · ' + c.rec.name : ''}` : ''"
                   @click="openCell(c)">
                <span v-if="c">{{ c.day }}</span>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>

    <Modal v-if="editing" :title="`调整 ${form.date} 的日类型`" width="wide" hide-foot @close="editing = null">
      <div class="alert" style="margin-bottom:12px"><span class="icon">!</span>
        <div>
          该日当前为「{{ DAY_LABEL[editing.type] }}」。日历是折算系数的唯一依据，
          <b>修改后会立即重算该日已有的加班记录与余额流水</b>，请确认无误。
        </div>
      </div>
      <div class="form-row">
        <div class="form-item">
          <label class="form-label">日类型</label>
          <select v-model="form.type" class="select">
            <option value="WORKDAY">法定工作日（系数 0.5）</option>
            <option value="RESTDAY">法定休息日（系数 1）</option>
            <option value="HOLIDAY">法定节假日（系数 1）</option>
            <option value="MAKEUP">补班日（系数 0.5）</option>
          </select>
        </div>
        <div class="form-item">
          <label class="form-label">名称（选填）</label>
          <input v-model="form.name" class="input" placeholder="如 国庆节、调休补班" />
        </div>
      </div>
      <div v-if="confirmRisk && preview" class="impact-box">
        <div class="impact-title">二次确认 · 影响范围</div>
        <div class="impact-grid">
          <div><span class="muted">日期</span><b>{{ preview.date }}</b></div>
          <div><span class="muted">改为</span><b>{{ DAY_LABEL[preview.newType] }}</b></div>
          <div><span class="muted">该日记录</span><b>{{ preview.recordCount }} 条</b></div>
          <div><span class="muted">涉及人员</span><b>{{ preview.userCount }} 人</b></div>
          <div><span class="muted">折算变化</span><b>{{ preview.changedCount }} 条</b></div>
          <div><span class="muted">余额合计</span>
            <b :class="Number(preview.balanceDelta) >= 0 ? 'num-pos' : 'num-neg'">
              {{ Number(preview.balanceDelta) >= 0 ? '+' : '' }}{{ preview.balanceDelta }} h
            </b>
          </div>
        </div>
        <table v-if="preview.details?.length" class="table" style="margin-top:8px">
          <thead><tr><th>记录</th><th>原折算</th><th>新折算</th><th>变化</th></tr></thead>
          <tbody>
            <tr v-for="d in preview.details" :key="d.recordId">
              <td class="mono">#{{ d.recordId }}</td>
              <td>{{ d.oldHours }} h</td>
              <td>{{ d.newHours }} h</td>
              <td :class="d.delta >= 0 ? 'num-pos' : 'num-neg'">{{ d.delta >= 0 ? '+' : '' }}{{ d.delta }} h</td>
            </tr>
          </tbody>
        </table>
        <div class="sm muted" style="margin-top:8px">
          确认后立即生效并重算，不可撤销（可再次改回）。余额变化会影响相关人员可用调休额度。
        </div>
      </div>
      <div class="flex gap2" style="justify-content:flex-end;margin-top:10px">
        <button class="btn" @click="editing = null">取消</button>
        <button class="btn btn-primary" :disabled="previewing" @click="save">
          {{ previewing ? '正在评估影响…' : (confirmRisk ? '确认修改并重算' : '保存（需二次确认）') }}
        </button>
      </div>
    </Modal>
  </div>
</template>

<style>
.cal-legend { display: flex; gap: 18px; flex-wrap: wrap; font-size: var(--fs-xs); color: var(--text-2); margin-bottom: 16px; }
.cal-legend i { display: inline-block; width: 10px; height: 10px; border-radius: 3px; margin-right: 6px; }
.lg-work { background: var(--surface-3); border: 1px solid var(--line-strong); }
.lg-rest { background: rgba(83,128,223,.35); }
.lg-holiday { background: rgba(251,99,100,.45); }
.lg-makeup { background: rgba(251,144,23,.45); }
.year-grid {
  /* 固定 4 列 × 3 行：一屏看全年，缩放时等比收缩不换行 */
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: clamp(8px, .8vw, 14px);
  width: 100%;
}
.month-box {
  border: 1px solid var(--line); border-radius: var(--r-3);
  padding: clamp(7px, .55vw, 10px);
  min-width: 0; overflow: hidden;
  background: var(--surface);
}
.month-title { font-size: clamp(11px, .74vw, 13px); font-weight: 600; margin-bottom: 4px; }
.cal-grid { display: grid; grid-template-columns: repeat(7, minmax(0, 1fr)); gap: 3px; }
.cal-grid { display: grid; grid-template-columns: repeat(7, minmax(0, 1fr)); gap: 3px; }
.cal-head { display: grid; grid-template-columns: repeat(7, minmax(0, 1fr)); font-size: clamp(9px, .66vw, 11px); color: var(--text-3); text-align: center; margin-bottom: 3px; }
.cal-cell {
  display: flex; align-items: center; justify-content: center;
  height: clamp(20px, 1.9vw, 28px); min-width: 0; overflow: hidden;
  font-size: clamp(9px, .72vw, 11px); border-radius: 4px;
  cursor: pointer; border: 1px solid transparent;
  color: var(--text-2); font-variant-numeric: tabular-nums;
}
.cal-cell:hover { border-color: var(--accent); }
.cal-cell.empty-cell { cursor: default; background: transparent; }
.cal-cell.t-workday { background: var(--surface-3); border-color: var(--line); }
.cal-cell.t-restday { background: rgba(83,128,223,.18); color: var(--blue); }
.cal-cell.t-holiday { background: rgba(251,99,100,.22); color: var(--danger); }
.cal-cell.t-makeup { background: rgba(251,144,23,.22); color: var(--warn); }
.cal-cell.has-rec { font-weight: 700; }

@media (max-width: 1180px) { .year-grid { grid-template-columns: repeat(3, minmax(0, 1fr)); } }
@media (max-width: 860px) { .year-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
@media (max-width: 560px) { .year-grid { grid-template-columns: 1fr; } }

@media (max-width: 1180px) { .year-grid { grid-template-columns: repeat(3, minmax(0, 1fr)); } }
@media (max-width: 860px) { .year-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
@media (max-width: 560px) { .year-grid { grid-template-columns: 1fr; } }

/* 覆盖 proto.css 中的 aspect-ratio（会把格子撑成方形导致一屏放不下） */
.year-grid .cal-cell {
  aspect-ratio: auto !important;
  height: clamp(16px, 1.35vw, 20px) !important;
  min-height: 0 !important;
  padding: 0 !important;
  line-height: 1 !important;
}
.year-grid .cal-grid { gap: 2px !important; }
.year-grid .month-box { display: flex; flex-direction: column; }
.impact-box { border: 1px solid var(--warn); background: rgba(251,144,23,.08); border-radius: 10px; padding: 12px; }
.impact-title { font-weight: 600; margin-bottom: 8px; color: var(--warn); }
.impact-grid { display: grid; grid-template-columns: repeat(3, 1fr); gap: 8px 16px; font-size: var(--fs-sm); }
.impact-grid b { margin-left: 6px; }
.num-pos { color: var(--danger); }
.num-neg { color: var(--ok); }
</style>

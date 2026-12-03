<script setup>
import { computed, onMounted, ref } from 'vue'
import PageHead from '../components/PageHead.vue'
import Modal from '../components/Modal.vue'
import Icon from '../components/Icon.vue'
import { api } from '../api'
import { toast, DAY_LABEL, can } from '../store'

const year = ref(new Date().getFullYear())
const list = ref([])
const editing = ref(null)
const confirmRisk = ref(false)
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
}

async function save() {
  if (!confirmRisk.value) { confirmRisk.value = true; return }
  try {
    await api.post('/holidays', form.value)
    toast('日历已更新，历史记录不受影响，之后的折算按新日历执行')
    editing.value = null
    load()
  } catch (e) { toast(e.message, 'danger') }
}
</script>

<template>
  <div>
    <PageHead title="节假日日历" desc="日历决定加班折算系数与调休可申请日：工作日与补班日 0.5，休息日与节假日 1。修改属高风险操作，需二次确认。">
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
        <div>该日当前为「{{ DAY_LABEL[editing.type] }}」。日历变更属高风险变动，会直接影响之后录入的加班折算系数与调休可选日期，请确认无误。</div>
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
      <div v-if="confirmRisk" class="form-error show">
        再次确认：确定要把 {{ form.date }} 改为「{{ DAY_LABEL[form.type] }}」吗？点击「确认修改」将立即生效。
      </div>
      <div class="flex gap2" style="justify-content:flex-end;margin-top:10px">
        <button class="btn" @click="editing = null">取消</button>
        <button class="btn btn-primary" @click="save">{{ confirmRisk ? '确认修改' : '保存（需二次确认）' }}</button>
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
</style>

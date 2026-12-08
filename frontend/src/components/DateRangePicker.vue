<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import Icon from './Icon.vue'

/**
 * 日期区间选择器：双月连显 + 范围高亮 + 快捷选项（今天/本周/本月/上个月/过去一周/过去一个月/过去三个月）
 * 用法：<DateRangePicker v-model:start="from" v-model:end="to" @change="load" />
 */
const props = defineProps({
  start: { type: String, default: '' },
  end: { type: String, default: '' },
  placeholder: { type: String, default: '年 / 月 / 日' },
  width: { type: String, default: '250px' }
})
const emit = defineEmits(['update:start', 'update:end', 'change'])

const open = ref(false)
const root = ref(null)
const picking = ref(false)          // 是否正在选第二个端点
const tempStart = ref('')
const hoverDay = ref('')
const leftMonth = ref(startOfMonth(new Date()))

const WEEK = ['一', '二', '三', '四', '五', '六', '日']
const QUICK = [
  { key: 'today', label: '今天' },
  { key: 'week', label: '本周' },
  { key: 'month', label: '本月' },
  { key: 'lastMonth', label: '上个月' },
  { key: 'last7', label: '过去一周' },
  { key: 'last30', label: '过去一个月' },
  { key: 'last90', label: '过去三个月' }
]

function fmtDate(d) {
  const y = d.getFullYear(), m = String(d.getMonth() + 1).padStart(2, '0'), dd = String(d.getDate()).padStart(2, '0')
  return `${y}-${m}-${dd}`
}
function startOfMonth(d) { return new Date(d.getFullYear(), d.getMonth(), 1) }
function addMonths(d, n) { return new Date(d.getFullYear(), d.getMonth() + n, 1) }
function sameDay(a, b) { return a && b && a === b }

const rightMonth = computed(() => addMonths(leftMonth.value, 1))

function monthCells(base) {
  const first = startOfMonth(base)
  const offset = (first.getDay() + 6) % 7      // 周一为第一列
  const days = new Date(base.getFullYear(), base.getMonth() + 1, 0).getDate()
  const prevDays = new Date(base.getFullYear(), base.getMonth(), 0).getDate()
  const cells = []
  for (let i = offset - 1; i >= 0; i--) cells.push({ d: new Date(base.getFullYear(), base.getMonth() - 1, prevDays - i), out: true })
  for (let i = 1; i <= days; i++) cells.push({ d: new Date(base.getFullYear(), base.getMonth(), i), out: false })
  let next = 1
  while (cells.length < 42) cells.push({ d: new Date(base.getFullYear(), base.getMonth() + 1, next++), out: true })
  return cells
}
const leftCells = computed(() => monthCells(leftMonth.value))
const rightCells = computed(() => monthCells(rightMonth.value))

function inRange(d) {
  const s = fmtDate(d)
  // 已选完整区间
  if (props.start && props.end) return s > props.start && s < props.end
  // 选起点后，鼠标悬停预览到该天的范围
  if (props.start && picking.value && hoverDay.value) {
    const [a, b] = hoverDay.value < props.start ? [hoverDay.value, props.start] : [props.start, hoverDay.value]
    return s > a && s < b
  }
  return false
}
function isStart(d) { return sameDay(fmtDate(d), props.start) }
function isEnd(d) {
  if (sameDay(fmtDate(d), props.end)) return true
  return !!(picking.value && hoverDay.value && sameDay(fmtDate(d), hoverDay.value))
}
function isToday(d) { return sameDay(fmtDate(d), fmtDate(new Date())) }

function pick(d) {
  const s = fmtDate(d)
  if (!picking.value || !props.start) {
    emit('update:start', s)
    emit('update:end', '')
    tempStart.value = s
    picking.value = true
    return
  }
  // 第二次点击：确定结束（若早于开始则交换）
  if (s < props.start) {
    emit('update:end', props.start)
    emit('update:start', s)
  } else {
    emit('update:end', s)
  }
  picking.value = false
  hoverDay.value = ''
  // 让选中态先呈现 160ms 再收起，避免"一闪而过"
  setTimeout(() => { open.value = false; emit('change') }, 160)
}

function quick(key) {
  const t = new Date(); t.setHours(0, 0, 0, 0)
  let s = new Date(t), e = new Date(t)
  if (key === 'today') { /* 同天 */ }
  else if (key === 'week') {
    const wd = (t.getDay() + 6) % 7
    s = new Date(t); s.setDate(t.getDate() - wd)
    e = new Date(s); e.setDate(s.getDate() + 6)
  } else if (key === 'month') {
    s = startOfMonth(t); e = new Date(t.getFullYear(), t.getMonth() + 1, 0)
  } else if (key === 'lastMonth') {
    s = new Date(t.getFullYear(), t.getMonth() - 1, 1)
    e = new Date(t.getFullYear(), t.getMonth(), 0)
  } else if (key === 'last7') { s = new Date(t); s.setDate(t.getDate() - 6) }
  else if (key === 'last30') { s = new Date(t); s.setDate(t.getDate() - 29) }
  else if (key === 'last90') { s = new Date(t); s.setDate(t.getDate() - 89) }

  emit('update:start', fmtDate(s))
  emit('update:end', fmtDate(e))
  leftMonth.value = startOfMonth(s)
  picking.value = false
  open.value = false
  emit('change')
}

function clear() {
  emit('update:start', '')
  emit('update:end', '')
  picking.value = false
  emit('change')
}

function onDoc(e) {
  if (root.value && !root.value.contains(e.target)) open.value = false
}
onMounted(() => document.addEventListener('mousedown', onDoc))
onBeforeUnmount(() => document.removeEventListener('mousedown', onDoc))

watch(() => props.start, (v) => {
  if (v) leftMonth.value = startOfMonth(new Date(v.replace(/-/g, '/')))
})
function toggle() {
  open.value = !open.value
  if (open.value) {
    picking.value = false
    if (props.start) leftMonth.value = startOfMonth(new Date(props.start.replace(/-/g, '/')))
  }
}
const label = computed(() => {
  if (!props.start && !props.end) return ''
  return `${props.start || '…'} 至 ${props.end || '…'}`
})
</script>

<template>
  <div ref="root" class="drp" :style="{ width }">
    <div class="drp-input" :class="{ active: open }" @click="toggle">
      <Icon name="Calendar" :size="15" class="drp-cal-ico" />
      <span class="drp-txt" :class="{ ph: !label }">{{ label || '开始日期 至 结束日期' }}</span>
      <button v-if="label" type="button" class="drp-clear" title="清除选择时间" @click.stop="clear">
        <Icon name="close" :size="12" />
      </button>
    </div>

    <div v-if="open" class="drp-pop">
      <div class="drp-quick">
        <button v-for="q in QUICK" :key="q.key" type="button" @click="quick(q.key)">{{ q.label }}</button>
      </div>

      <div class="drp-cal">
        <div class="drp-months">
          <div class="drp-month">
            <div class="drp-mhead">
              <span class="drp-navs">
                <button type="button" class="drp-nav" title="上一年" @click="leftMonth = addMonths(leftMonth, -12)">«</button>
                <button type="button" class="drp-nav" title="上一月" @click="leftMonth = addMonths(leftMonth, -1)">‹</button>
              </span>
              <span>{{ leftMonth.getFullYear() }} 年 {{ leftMonth.getMonth() + 1 }} 月</span>
              <span class="drp-navs">
                <button type="button" class="drp-nav" title="下一月" @click="leftMonth = addMonths(leftMonth, 1)">›</button>
                <button type="button" class="drp-nav" title="下一年" @click="leftMonth = addMonths(leftMonth, 12)">»</button>
              </span>
            </div>
            <div class="drp-week"><span v-for="w in WEEK" :key="w">{{ w }}</span></div>
            <div class="drp-grid">
              <button v-for="(c, i) in leftCells" :key="'l' + i" type="button"
                      class="drp-day" :class="{ out: c.out, start: isStart(c.d), end: isEnd(c.d), range: inRange(c.d), today: isToday(c.d) }"
                      @click="pick(c.d)"
                      @mouseenter="hoverDay = fmtDate(c.d)">{{ c.d.getDate() }}</button>
            </div>
          </div>

          <div class="drp-month">
            <div class="drp-mhead">
              <span class="drp-navs" style="visibility:hidden">
                <button type="button" class="drp-nav">‹</button><button type="button" class="drp-nav">‹</button>
              </span>
              <span>{{ rightMonth.getFullYear() }} 年 {{ rightMonth.getMonth() + 1 }} 月</span>
              <span class="drp-navs">
                <button type="button" class="drp-nav" title="下一月" @click="leftMonth = addMonths(leftMonth, 1)">›</button>
                <button type="button" class="drp-nav" title="下一年" @click="leftMonth = addMonths(leftMonth, 12)">»</button>
              </span>
            </div>
            <div class="drp-week"><span v-for="w in WEEK" :key="w">{{ w }}</span></div>
            <div class="drp-grid">
              <button v-for="(c, i) in rightCells" :key="'r' + i" type="button"
                      class="drp-day" :class="{ out: c.out, start: isStart(c.d), end: isEnd(c.d), range: inRange(c.d), today: isToday(c.d) }"
                      @click="pick(c.d)"
                      @mouseenter="hoverDay = fmtDate(c.d)">{{ c.d.getDate() }}</button>
            </div>
          </div>
        </div>
        <div class="drp-foot">
          <span class="sm muted">{{ picking ? '再选择一个结束日期' : '选择开始日期' }}</span>
          <button type="button" class="btn" style="height:26px;padding:0 10px" @click="open = false">关闭</button>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.drp { position: relative; }
.drp-input {
  position: relative;
  display: flex; align-items: center; gap: 6px; height: 32px; padding: 0 26px 0 10px;
  border: 1px solid var(--line); border-radius: 6px; background: var(--surface-3);
  color: var(--text); font-size: var(--fs-sm); cursor: pointer;
}
.drp-input:hover { border-color: var(--line-strong); }
.drp-input.active { border-color: var(--accent); }
.drp-cal-ico { color: var(--text-3); flex: 0 0 auto; }
.drp-txt { flex: 1; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-variant-numeric: tabular-nums; }
.drp-txt.ph { color: var(--text-3); }
.drp-clear {
  position: absolute; right: 6px; top: 50%; transform: translateY(-50%);
  display: inline-flex; align-items: center; justify-content: center;
  width: 18px; height: 18px; border: none; border-radius: 50%;
  background: transparent; color: var(--text-3); cursor: pointer; padding: 0;
  opacity: 0; transition: opacity .12s;
}
.drp-input:hover .drp-clear { opacity: 1; }
.drp-clear:hover { background: var(--surface-2); color: var(--text); }

.drp-pop {
  position: absolute; z-index: 300; top: calc(100% + 6px); left: 0;
  display: flex; background: var(--surface); border: 1px solid var(--line-strong);
  border-radius: 10px; box-shadow: var(--shadow-pop); overflow: hidden;
}
.drp-quick {
  display: flex; flex-direction: column; gap: 2px; padding: 10px 8px;
  border-right: 1px solid var(--line); min-width: 92px;
}
.drp-quick button {
  text-align: left; padding: 6px 10px; border: none; border-radius: 6px;
  background: transparent; color: var(--text-2); font-size: var(--fs-xs); cursor: pointer; white-space: nowrap;
}
.drp-quick button:hover { background: var(--surface-3); color: var(--text); }

.drp-cal { padding: 10px 12px 8px; }
.drp-months { display: flex; gap: 18px; }
.drp-month { width: 214px; }
.drp-mhead {
  display: flex; align-items: center; justify-content: space-between;
  font-size: 13px; color: var(--text); font-weight: 600; margin-bottom: 8px;
  white-space: nowrap; gap: 4px;
}
.drp-nav {
  width: 18px; height: 20px; font-size: 13px; display: inline-flex; align-items: center; justify-content: center;
  border: none; border-radius: 4px; background: transparent; color: var(--text-2); cursor: pointer;
}
.drp-nav:hover { background: var(--surface-3); color: var(--text); }
.drp-week { display: grid; grid-template-columns: repeat(7, 1fr); margin-bottom: 4px; }
.drp-week span { text-align: center; font-size: 11px; color: var(--text-3); }
.drp-grid { display: grid; grid-template-columns: repeat(7, 1fr); gap: 0; }
.drp-day {
  height: 26px; border: none; background: transparent; color: var(--text);
  font-size: 12px; border-radius: 4px; cursor: pointer; font-variant-numeric: tabular-nums;
}
.drp-day:hover { background: var(--surface-3); }
.drp-day.out { color: var(--text-3); opacity: .5; }
.drp-day.today { box-shadow: inset 0 0 0 1px var(--line-strong); }
.drp-day.range { background: var(--accent-dim); border-radius: 0; transition: background .12s; }
.drp-navs { display: inline-flex; gap: 2px; }
.drp-day.end.preview { background: var(--accent-dim); color: var(--text); box-shadow: inset 0 0 0 1px var(--accent); }
.drp-pop { animation: drp-in .16s ease-out; }
@keyframes drp-in { from { opacity: 0; transform: translateY(-4px); } to { opacity: 1; transform: none; } }
.drp-day.start, .drp-day.end { background: var(--accent); color: var(--accent-ink); font-weight: 600; border-radius: 4px; }
.drp-foot {
  display: flex; align-items: center; justify-content: space-between;
  margin-top: 8px; padding-top: 8px; border-top: 1px solid var(--line);
}
</style>

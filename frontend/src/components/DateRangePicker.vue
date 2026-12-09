<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import Icon from './Icon.vue'

/**
 * 日期区间选择器：双月连显 + 范围高亮 + 快捷选项（今天/本周/本月/上个月/过去一周/过去一个月/过去三个月）
 * 用法：<DateRangePicker v-model:start="from" v-model:end="to" @change="load" />
 */
const props = defineProps({
  start: { type: String, default: '' },
  end: { type: String, default: '' },
  placeholder: { type: String, default: '年 / 月 / 日' },
  width: { type: String, default: '250px' },
  single: { type: Boolean, default: false },     // 单选模式：只选一个日期
  disabled: { type: Boolean, default: false }
})
const emit = defineEmits(['update:start', 'update:end', 'change'])

const open = ref(false)
const root = ref(null)
const pop = ref(null)
const popStyle = ref({})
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
  if (props.single) {
    emit('update:start', s)
    emit('update:end', s)
    picking.value = false
    hoverDay.value = ''
    setTimeout(() => { open.value = false; emit('change') }, 120)
    return
  }
  // 用本地 tempStart 判断第二次点击，避免父组件 props 尚未回传时连续点击被当成“重新选起点”
  const anchor = picking.value ? (tempStart.value || props.start) : ''
  if (!anchor) {
    emit('update:start', s)
    emit('update:end', '')
    tempStart.value = s
    picking.value = true
    return
  }
  // 第二次点击：确定结束（若早于开始则交换）
  if (s < anchor) {
    emit('update:end', anchor)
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

/** 浮层挂在 body 上，用 fixed 定位；打开、滚动、改窗口大小都重新算位置，并做边缘翻转。 */
function place() {
  const anchor = root.value
  if (!anchor) return
  const r = anchor.getBoundingClientRect()
  const gap = 8
  const w = (pop.value && pop.value.offsetWidth) || 560
  const h = (pop.value && pop.value.offsetHeight) || 360
  let left = r.left + r.width / 2 - w / 2   // 面板水平居中锚定在输入框下方
  if (left + w > window.innerWidth - 8) left = Math.max(8, window.innerWidth - w - 8)
  let top = r.bottom + gap
  if (top + h > window.innerHeight - 8) {
    const up = r.top - h - gap
    top = up >= 8 ? up : Math.max(8, window.innerHeight - h - 8)
  }
  popStyle.value = { left: left + 'px', top: top + 'px' }
}

function onDoc(e) {
  if (!open.value) return
  const t = e.target
  if (root.value?.contains(t) || pop.value?.contains(t)) return
  open.value = false
}
function onViewport() {
  if (open.value) place()
}
onMounted(() => {
  document.addEventListener('mousedown', onDoc)
  window.addEventListener('scroll', onViewport, true)
  window.addEventListener('resize', onViewport)
})
onBeforeUnmount(() => {
  document.removeEventListener('mousedown', onDoc)
  window.removeEventListener('scroll', onViewport, true)
  window.removeEventListener('resize', onViewport)
})

watch(() => props.start, (v) => {
  if (v) leftMonth.value = startOfMonth(new Date(v.replace(/-/g, '/')))
})
watch(open, (v) => {
  if (!v) return
  nextTick(() => {
    place()
    requestAnimationFrame(place)
  })
})
function toggle() {
  if (props.disabled) return
  open.value = !open.value
  if (open.value) {
    picking.value = false
    if (props.start) leftMonth.value = startOfMonth(new Date(props.start.replace(/-/g, '/')))
  }
}
const label = computed(() => {
  if (props.single) return props.start || ''
  if (!props.start && !props.end) return ''
  return `${props.start || '…'} 至 ${props.end || '…'}`
})
</script>

<template>
  <div ref="root" class="drp" :style="{ width }">
    <div class="drp-input" :class="{ active: open, disabled }" @click="toggle">
      <Icon name="Calendar" :size="15" class="drp-cal-ico" />
      <span v-if="label" class="drp-txt">{{ label }}</span>
      <span v-else-if="single" class="drp-txt ph">选择日期</span>
      <span v-else class="drp-ph"><i>开始日期</i><i>至</i><i>结束日期</i></span>
      <button v-if="label && !disabled" type="button" class="drp-clear" title="清除选择时间" @click.stop="clear">
        <Icon name="close" :size="12" />
      </button>
    </div>

    <Teleport to="body">
    <div v-if="open" ref="pop" class="drp-pop" :style="popStyle">
      <div v-if="!single" class="drp-quick">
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

          <div v-if="!single" class="drp-month">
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
          <span class="sm muted">{{ single ? '选择一个日期' : (picking ? '再选择一个结束日期' : '选择开始日期') }}</span>
          <button type="button" class="btn" style="height:26px;padding:0 10px" @click="open = false">关闭</button>
        </div>
      </div>
    </div>
    </Teleport>
  </div>
</template>

<style scoped>
.drp { position: relative; }
.drp-input {
  position: relative;
  display: flex; align-items: center; gap: 7px; height: var(--ctl-h); padding: 0 28px 0 10px;
  border: 1px solid var(--line); border-radius: 7px; background: var(--surface-3);
  color: var(--text); font-size: var(--fs-sm); cursor: pointer;
  transition: border-color .15s, box-shadow .15s, background .15s;
}
.drp-input:hover { border-color: var(--line-strong); }
.drp-input.active {
  border-color: var(--accent);
  box-shadow: 0 0 0 3px var(--accent-soft);
  background: var(--surface);
}
.drp-input.disabled { cursor: not-allowed; opacity: .65; background: var(--surface-2); }
.drp-input.disabled:hover { border-color: var(--line); }
.drp-cal-ico { color: var(--text-3); flex: 0 0 auto; }
.drp-input.active .drp-cal-ico { color: var(--accent-text); }
.drp-txt { flex: 1; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-variant-numeric: tabular-nums; }
.drp-txt.ph { color: var(--text-3); }
.drp-ph { flex: 1; display: flex; align-items: center; justify-content: space-between; padding: 0 8px 0 2px; color: var(--text-3); }
.drp-ph i { font-style: normal; }
.drp-clear {
  position: absolute; right: 6px; top: 50%; transform: translateY(-50%);
  display: inline-flex; align-items: center; justify-content: center;
  width: 18px; height: 18px; border: none; border-radius: 50%;
  background: transparent; color: var(--text-3); cursor: pointer; padding: 0;
  opacity: 0; transition: opacity .12s, background .12s, color .12s;
}
.drp-input:hover .drp-clear { opacity: 1; }
.drp-clear:hover { background: var(--surface-3); color: var(--text); }

.drp-pop {
  position: fixed; z-index: 900;   /* 高于弹窗(500)，低于 Toast(800) 之上层级仍可用 */
  display: flex; background: var(--surface); border: 1px solid var(--line-strong);
  border-radius: 12px; box-shadow: var(--shadow-pop); overflow: hidden;
}

/* 左侧快捷区间 */
.drp-quick {
  display: flex; flex-direction: column; gap: 3px; padding: 12px 8px;
  background: var(--surface-3); border-right: 1px solid var(--line); min-width: 104px;
}
.drp-quick button {
  text-align: left; padding: 8px 12px; border: none; border-radius: 7px;
  background: transparent; color: var(--text-2); font-size: 12px; cursor: pointer; white-space: nowrap;
  transition: background .12s, color .12s;
}
.drp-quick button:hover { background: var(--surface); color: var(--text); }

/* 双月日历 */
.drp-cal { padding: 16px 18px 14px; }
.drp-months { display: flex; gap: 28px; }
.drp-month { width: 226px; }
.drp-month + .drp-month { border-left: 1px solid var(--line); padding-left: 26px; }
.drp-mhead {
  display: flex; align-items: center; justify-content: space-between;
  font-size: 14px; color: var(--text); font-weight: 600; margin-bottom: 10px;
  white-space: nowrap; gap: 6px;
}
.drp-navs { display: inline-flex; gap: 2px; }
.drp-nav {
  width: 24px; height: 24px; font-size: 14px; display: inline-flex; align-items: center; justify-content: center;
  border: none; border-radius: 6px; background: transparent; color: var(--text-2); cursor: pointer;
  transition: background .12s, color .12s;
}
.drp-nav:hover { background: var(--surface-3); color: var(--text); }

.drp-week { display: grid; grid-template-columns: repeat(7, 1fr); margin-bottom: 6px; }
.drp-week span { text-align: center; font-size: 11px; color: var(--text-3); letter-spacing: .5px; }

.drp-grid { display: grid; grid-template-columns: repeat(7, 1fr); row-gap: 2px; }
.drp-day {
  height: 30px; border: none; background: transparent; color: var(--text);
  font-size: 12.5px; border-radius: 7px; cursor: pointer; font-variant-numeric: tabular-nums;
  transition: background .12s, color .12s;
}
.drp-day:hover { background: var(--surface-3); }
.drp-day.out { color: var(--text-3); opacity: .38; }
.drp-day.today { color: var(--accent-text); font-weight: 700; box-shadow: inset 0 0 0 1px var(--line-strong); }
.drp-day.range { background: var(--accent-dim); border-radius: 0; }
.drp-day.start, .drp-day.end {
  background: var(--accent); color: var(--accent-ink); font-weight: 600; border-radius: 7px;
}
.drp-day.start.today, .drp-day.end.today { box-shadow: none; }

.drp-foot {
  display: flex; align-items: center; justify-content: space-between;
  margin-top: 12px; padding-top: 10px; border-top: 1px solid var(--line);
}
.drp-foot .sm { font-size: 11px; }

.drp-pop { animation: drp-in .16s ease-out; }
@keyframes drp-in { from { opacity: 0; transform: translateY(-5px); } to { opacity: 1; transform: none; } }
</style>

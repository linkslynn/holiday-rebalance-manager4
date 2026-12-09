<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { onBeforeRouteLeave, useRouter } from 'vue-router'
import PageHead from '../components/PageHead.vue'
import InfoTooltip from '../components/InfoTooltip.vue'
import BanPeriods from '../components/BanPeriods.vue'
import Modal from '../components/Modal.vue'
import { api } from '../api'
import { toast, loadMeta } from '../store'

/** 规则参数：折算比例、起算时长、禁用时段等，改完需二次确认后生效。 */
const router = useRouter()
const configs = ref([])
const originals = ref({})       // 服务端快照：用于脏数据判定与“原值”展示
const loading = ref(true)
const saving = ref(false)

async function load() {
  loading.value = true
  try {
    const rows = await api.get('/configs')
    configs.value = rows
    const snap = {}
    rows.forEach(r => { snap[r.key] = r.value })
    originals.value = snap
  } finally { loading.value = false }
}

const isBanPeriods = (key) => key === 'overtime.ban.json' || key === 'leave.ban.json'

/* ---------- 值格式化 / 脏数据判定 ---------- */
const pad = (n) => String(n).padStart(2, '0')
function hm(m) {
  if (m >= 1440) return '24:00'
  return pad(Math.floor(m / 60)) + ':' + pad(m % 60)
}
function toMin(v) {
  if (!v || !v.includes(':')) return null
  const [h, m] = v.split(':').map(Number)
  if (Number.isNaN(h) || Number.isNaN(m)) return null
  return h * 60 + m
}
function parseRanges(v) {
  const out = []
  const re = /\[\s*(\d+)\s*,\s*(\d+)\s*]/g
  let m
  while ((m = re.exec(v || ''))) {
    const a = Number(m[1]), b = Number(m[2])
    if (b > a) out.push([a, b])
  }
  return out.sort((x, y) => x[0] - y[0])
}
const rangeText = (rs) => rs.map(([a, b]) => `${hm(a)}-${hm(b)}`).join('、')

function sameValue(c, a, b) {
  if (isBanPeriods(c.key))
    return JSON.stringify(parseRanges(a)) === JSON.stringify(parseRanges(b))
  return String(a ?? '').trim() === String(b ?? '').trim()
}
function isDirty(c) { return !sameValue(c, originals.value[c.key], c.value) }
const dirtyList = computed(() => configs.value.filter(isDirty))
const dirtyLabels = computed(() => dirtyList.value.map(c => c.label || c.key).join('、'))

/** 确认弹窗中的“原值 / 新值”文本：禁用时段转成人可读的时间表 */
function valueText(c, v) {
  if (isBanPeriods(c.key)) {
    const rs = parseRanges(v)
    return rs.length ? rangeText(rs) : '未配置任何时段'
  }
  const t = String(v ?? '').trim()
  return t || '（空）'
}

/* ---------- 禁用时段说明：随时段配置实时生成 ---------- */
function overlap(a, b, rs) {
  let sum = 0
  for (const [x, y] of rs) sum += Math.max(0, Math.min(b, y) - Math.max(a, x))
  return sum
}
function overtimeDesc(v) {
  const rs = parseRanges(v)
  const block = rs.filter(([a, b]) => b <= 540)              // 结束 ≤ 09:00：禁申请
  const rest = rs.filter(([a, b]) => a >= 540 && b <= 1440)  // 09:00 之后：扣除
  const parts = []
  if (block.length) parts.push('不可申请加班：' + rangeText(block))
  if (rest.length) parts.push('从加班时长中扣除：' + rangeText(rest))
  if (!parts.length) return '当前未配置禁用/扣除时段。'
  return parts.join('；') + '。保存后立即生效，仅影响之后的新录入与重算。'
}
function leaveDesc(v) {
  const rs = parseRanges(v)
  const rest = rs.filter(([a, b]) => a >= 720 && b <= 900)   // 12:00-15:00：扣除
  const block = rs.filter(([a, b]) => !(a >= 720 && b <= 900))
  const parts = []
  if (block.length) parts.push('不可申请调休：' + rangeText(block))
  if (rest.length) {
    const net = (1080 - 540 - overlap(540, 1080, rest)) / 60
    parts.push('扣除：' + rangeText(rest) + `（调休 09:00-18:00 记 ${Number(net.toFixed(2))} 小时）`)
  }
  if (!parts.length) return '当前未配置禁用/扣除时段。'
  return parts.join('；') + '。保存后立即生效。'
}
function descOf(c) {
  if (c.key === 'overtime.ban.json') return overtimeDesc(c.value)
  if (c.key === 'leave.ban.json') return leaveDesc(c.value)
  return c.description
}

/* ---------- 保存 / 删除：二次确认 ---------- */
const confirmTarget = ref(null)   // { kind:'save'|'delete', key, label, oldText, newText, period }
let removeResolver = null

const confirmMessage = computed(() => {
  const t = confirmTarget.value
  if (!t) return ''
  return `当前【${t.label}】已由【${t.oldText}】变更为【${t.newText}】，本次更改不影响历史数据，但后续所有变更均按照本次更改后的规则进行，请谨慎操作！！！`
})

function askSave(c) {
  if (!isDirty(c)) return
  confirmTarget.value = {
    kind: 'save', key: c.key, label: c.label || c.key,
    oldText: valueText(c, originals.value[c.key]),
    newText: valueText(c, c.value)
  }
}

/** 删除某一时段前：算出删除后的新值，一并放进确认弹窗 */
function askRemovePeriod(c, row) {
  return new Promise(resolve => {
    removeResolver = resolve
    const a = toMin(row.start), b = toMin(row.end)
    let removed = false
    const left = parseRanges(c.value).filter(([x, y]) => {
      if (!removed && x === a && y === b) { removed = true; return false }
      return true
    })
    confirmTarget.value = {
      kind: 'delete', key: c.key, label: c.label || c.key,
      oldText: valueText(c, c.value),
      newText: valueText(c, JSON.stringify(left)),
      period: `${row.start || '--:--'} - ${row.end || '--:--'}`
    }
  })
}

function closeConfirm() {
  if (confirmTarget.value && confirmTarget.value.kind === 'delete') resolveRemove(false)
  confirmTarget.value = null
}
function resolveRemove(ok) {
  if (removeResolver) { removeResolver(ok); removeResolver = null }
}

async function doConfirm() {
  const t = confirmTarget.value
  if (!t) return
  if (t.kind === 'delete') {
    resolveRemove(true)
    confirmTarget.value = null
    return
  }
  const c = configs.value.find(x => x.key === t.key)
  if (!c) { confirmTarget.value = null; return }
  saving.value = true
  try {
    await api.put('/configs/' + c.key, { value: c.value })
    originals.value = { ...originals.value, [c.key]: isBanPeriods(c.key) ? c.value : String(c.value).trim() }
    await loadMeta()   // 让所有页面的规则提示立即使用新配置
    toast(`「${c.label || c.key}」已保存并立即生效：新录入与新重算按新规则执行，历史记录不变`)
    confirmTarget.value = null
  } catch (e) {
    toast(e.message, 'danger')
  } finally { saving.value = false }
}

/* ---------- 未保存修改：路由离开 / 关闭标签页拦截 ---------- */
const leaveOpen = ref(false)
const leaveBusy = ref(false)
let pendingPath = null

onBeforeRouteLeave((to) => {
  if (!dirtyList.value.length) return true
  // 退出登录 / 会话失效跳登录页时不拦截，否则用户会被困在本页
  if (to.path === '/login') return true
  pendingPath = to.fullPath
  leaveOpen.value = true
  return false
})

function onBeforeUnload(e) {
  if (!dirtyList.value.length) return
  e.preventDefault()
  e.returnValue = ''
}

function stayHere() {
  leaveOpen.value = false
  pendingPath = null
}

function discardAndGo() {
  const p = pendingPath
  configs.value.forEach(c => { c.value = originals.value[c.key] ?? c.value })
  leaveOpen.value = false
  pendingPath = null
  if (p) router.push(p)
}

async function saveAndGo() {
  const p = pendingPath
  const pending = dirtyList.value.slice()
  leaveBusy.value = true
  try {
    for (const c of pending) {
      await api.put('/configs/' + c.key, { value: c.value })
      originals.value = { ...originals.value, [c.key]: isBanPeriods(c.key) ? c.value : String(c.value).trim() }
    }
    await loadMeta()
    toast(pending.length === 1
      ? `「${pending[0].label || pending[0].key}」已保存并立即生效`
      : `已保存 ${pending.length} 项修改并立即生效`)
    leaveOpen.value = false
    pendingPath = null
    if (p) router.push(p)
  } catch (e) {
    toast(e.message, 'danger')
  } finally { leaveBusy.value = false }
}

onMounted(() => {
  load()
  window.addEventListener('beforeunload', onBeforeUnload)
})
onBeforeUnmount(() => window.removeEventListener('beforeunload', onBeforeUnload))
</script>

<template>
  <div>
    <PageHead title="规则参数">
      <template #title-extra><InfoTooltip content="折算系数、起算时长与禁用时段；保存需二次确认，仅影响之后的新录入与重算，不改动历史数据。" :max-width="340" /></template>
      <template #actions>
        <span v-if="dirtyList.length" class="dirty-flag">{{ dirtyList.length }} 项未保存</span>
      </template>
    </PageHead>

    <div class="card">
      <div class="card-body" style="padding-top:0">
        <table class="table">
          <thead>
            <tr>
              <th style="width:240px">配置项</th>
              <th style="width:400px">值</th>
              <th>说明</th>
              <th style="width:90px">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="c in configs" :key="c.key">
              <td>
                <b>{{ c.label || c.key }}</b>
                <div class="cell-sub mono">{{ c.key }}</div>
              </td>
              <td>
                <BanPeriods v-if="isBanPeriods(c.key)" v-model="c.value"
                            :before-remove="row => askRemovePeriod(c, row)" />
                <input v-else v-model="c.value" class="input" />
              </td>
              <td class="sm muted">{{ descOf(c) }}</td>
              <td>
                <button class="btn btn-sm" :disabled="!isDirty(c)" @click="askSave(c)">保存</button>
              </td>
            </tr>
            <tr v-if="!loading && !configs.length">
              <td colspan="4"><div class="empty"><div class="t1">暂无配置项</div></div></td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>

    <Modal v-if="confirmTarget" :title="confirmTarget.kind === 'delete' ? '确认删除该禁用时段？' : '确认修改该配置项？'"
           width="wide" @close="closeConfirm">
      <div class="cf-warn">{{ confirmMessage }}</div>
      <div v-if="confirmTarget.kind === 'delete'" class="cf-meta">
        即将删除时段：<b>{{ confirmTarget.period }}</b>（关闭后仍需点击「保存」才会正式生效）
      </div>
      <div class="cf-meta">确认后仅对之后的新录入与重算生效，历史加班、调休记录不会被修改或重算。</div>
      <template #footer>
        <button class="btn" @click="closeConfirm">取消</button>
        <button class="btn btn-danger" :disabled="saving" @click="doConfirm">
          {{ confirmTarget.kind === 'delete' ? '确认删除' : '确认修改' }}
        </button>
      </template>
    </Modal>

    <Modal v-if="leaveOpen" title="有尚未保存的修改" @close="stayHere">
      <div class="cf-warn">
        您有尚未保存的修改，直接离开将丢失数据。
      </div>
      <div class="cf-meta">未保存项：<b>{{ dirtyLabels }}</b></div>
      <template #footer>
        <button class="btn btn-danger" :disabled="leaveBusy" @click="discardAndGo">
          直接关闭（丢弃修改）
        </button>
        <button class="btn btn-primary" :disabled="leaveBusy" @click="saveAndGo">
          {{ leaveBusy ? '保存中…' : '保存并关闭' }}
        </button>
      </template>
    </Modal>
  </div>
</template>

<style scoped>
.dirty-flag {
  display: inline-flex; align-items: center; height: 24px; padding: 0 10px;
  border-radius: var(--r-full); background: var(--danger-dim); color: var(--danger);
  font-size: var(--fs-xs); margin-right: 8px;
}
.cf-warn {
  padding: 12px 14px; border: 1px solid var(--danger); background: var(--danger-dim);
  border-radius: 8px; color: var(--text); font-size: var(--fs-sm); line-height: 1.9;
}
.cf-meta { margin-top: 12px; font-size: var(--fs-xs); color: var(--text-2); line-height: 1.8; }
.cf-meta b { color: var(--text); }
</style>

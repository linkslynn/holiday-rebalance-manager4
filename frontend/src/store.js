import { reactive, computed } from 'vue'
import { api, getToken, setToken } from './api'
import { applyTheme as applyThemeName, resolveTheme, getMode, cycleTheme, autoTheme, setManual, setAuto } from './theme'

export const state = reactive({
  user: null,
  roles: [],
  perms: {},
  meta: { departments: [], positions: [], staff: [], rules: {}, configs: [], pending: {} },
  theme: resolveTheme(),
  themeMode: getMode(),
  toasts: [],
  booted: false
})

export const isAdmin = computed(() => state.roles.includes('ADMIN'))
export const isClerk = computed(() => state.roles.includes('CLERK'))
export const isManager = computed(() => state.roles.includes('ADMIN') || state.roles.includes('CLERK'))
export const isEmployee = computed(() => !isManager.value)
export const roleLabel = computed(() =>
  state.roles.includes('ADMIN') ? '管理员' : state.roles.includes('CLERK') ? '录入员' : '普通员工'
)

export function can(code, action = 'view') {
  if (!code) return true
  // 与后端 canAction 同口径：动作资源被列入授权即视为允许
  const act = state.perms[code + '.' + action]
  if (act) return !!(act[action] || act.view)
  const p = state.perms[code]
  if (!p) return false
  return !!p[action]
}

/** 手动切换（自动 → 浅色 → 深色 → 自动） */
export function toggleTheme() {
  const r = cycleTheme()
  state.theme = r.theme
  state.themeMode = r.mode
  return r
}

/** 显式设置：mode='auto' 或指定主题名 */
export function setThemeMode(mode, name) {
  if (mode === 'auto') {
    state.theme = setAuto()
    state.themeMode = 'auto'
  } else {
    state.theme = setManual(name)
    state.themeMode = 'manual'
  }
  return state.theme
}

/** 定时器：自动模式下按时间点切换（每分钟检查一次） */
let themeTimer = null
export function startThemeWatcher() {
  if (themeTimer) return
  themeTimer = setInterval(() => {
    if (state.themeMode !== 'auto') return
    const t = autoTheme()
    if (t !== state.theme) state.theme = applyThemeName(t)
  }, 60 * 1000)
}

let toastSeq = 0
export function toast(msg, type = 'ok', ms = 2600) {
  const id = ++toastSeq
  state.toasts.push({ id, msg, type })
  setTimeout(() => {
    const i = state.toasts.findIndex(t => t.id === id)
    if (i >= 0) state.toasts.splice(i, 1)
  }, ms)
}

export async function login(username, password) {
  const data = await api.post('/auth/login', { username, password })
  setToken(data.token)
  state.user = data.user
  state.roles = data.roles || []
  state.perms = data.permissions || {}
  await loadMeta()
  return data
}

export async function loadMe() {
  const data = await api.get('/me')
  state.user = data.user
  state.roles = data.roles || []
  state.perms = data.permissions || {}
  return data
}

export async function loadMeta() {
  try {
    state.meta = await api.get('/meta')
  } catch (e) {
    // 元数据失败不阻断主流程
  }
  return state.meta
}

export async function refreshPending() {
  try {
    const m = await api.get('/meta')
    state.meta.pending = m.pending || {}
  } catch (e) {}
}

export async function boot() {
  if (state.booted) return
  state.booted = true
  // 地址栏直接输入根地址（/ 或 /#/）视为全新访问：清登录态并回登录页
  const h = location.hash
  if (!h || h === '#' || h === '#/') {
    setToken('')
    state.user = null
    state.roles = []
    state.perms = {}
    try { sessionStorage.removeItem('tx4.tabs.v1') } catch (e) { /* ignore */ }
    location.replace(location.pathname + location.search + '#/login')
    return
  }
  // F5 整页刷新：视为重启，统一回到首页，不保留之前的页面与标签
  try {
    const nav = performance.getEntriesByType && performance.getEntriesByType('navigation')[0]
    if (nav && nav.type === 'reload' && h && h !== '#/login' && h !== '#/dashboard') {
      try { sessionStorage.removeItem('tx4.tabs.v1') } catch (e) { /* ignore */ }
      location.replace(location.pathname + location.search + '#/dashboard')
      // 不 return：继续完成登录态与规则加载，新页面直接可用
    }
  } catch (e) { /* ignore */ }
  state.theme = applyThemeName(state.theme)
  startThemeWatcher()
  if (!getToken()) return
  try {
    await loadMe()
    await loadMeta()
  } catch (e) {
    setToken('')
  }
}

export async function logout() {
  try { await api.post('/auth/logout', {}) } catch (e) {}
  setToken('')
  state.user = null
  state.roles = []
  state.perms = {}
  location.hash = '#/login'
}

export const fmt = n => {
  const v = Math.round(Number(n || 0) * 100) / 100
  return String(v)
}
export const pct = (a, b) => (b ? Math.round((a / b) * 1000) / 10 : 0)

export const DAY_LABEL = {
  WORKDAY: '法定工作日',
  RESTDAY: '法定休息日',
  HOLIDAY: '法定节假日',
  MAKEUP: '补班日',
  LEGAL: '法定节假日（历史值）'
}

export const STATUS_LABEL = {
  PENDING: '待处理',
  APPROVED: '已通过',
  ACCEPTED: '已采纳',
  REJECTED: '已驳回',
  CONFLICT: '入账冲突',
  CANCELLED: '已撤回',
  WITHDRAWN: '已撤回',
  NORMAL: '正常',
  VOID: '已作废'
}

export const STATUS_TAG = {
  PENDING: 'tag-warn',
  APPROVED: 'tag-ok',
  ACCEPTED: 'tag-ok',
  REJECTED: 'tag-danger',
  CONFLICT: 'tag-danger',
  CANCELLED: 'tag-neutral',
  WITHDRAWN: 'tag-neutral',
  NORMAL: '',
  VOID: 'tag-neutral'
}

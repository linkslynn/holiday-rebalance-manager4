import { reactive, computed } from 'vue'
import { api, getToken, setToken } from './api'

export const state = reactive({
  user: null,
  roles: [],
  perms: {},
  meta: { departments: [], positions: [], staff: [], rules: {}, configs: [], pending: {} },
  theme: localStorage.getItem('tx4.theme') || 'dark',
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
  const p = state.perms[code]
  if (!p) return false
  return !!p[action]
}

export function applyTheme(t) {
  state.theme = t
  document.documentElement.setAttribute('data-theme', t)
  localStorage.setItem('tx4.theme', t)
}
export function toggleTheme() {
  applyTheme(state.theme === 'dark' ? 'light' : 'dark')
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
  applyTheme(state.theme)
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

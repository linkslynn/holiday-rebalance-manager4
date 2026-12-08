import { reactive } from 'vue'

/**
 * 多标签页状态（自研 reactive store，无第三方状态库）
 * - 持久化到 sessionStorage：F5 后标签列表与激活项不丢失
 * - versions：每个标签一个版本号，递增即触发该页组件重建（局部刷新）
 */
const STORAGE_KEY = 'tx4.tabs.v1'
const HOME_PATH = '/dashboard'
const HOME_TITLE = '首页'
export const MAX_TABS = 12

export const tabsState = reactive({
  list: [],           // [{ path, title }]
  active: '',
  versions: {}        // path -> number
})

function persist() {
  try {
    sessionStorage.setItem(STORAGE_KEY, JSON.stringify({
      list: tabsState.list,
      active: tabsState.active
    }))
  } catch (e) { /* 隐私模式可能禁用 sessionStorage */ }
}

/** 首次加载时恢复；无记录则只放首页 */
export function restoreTabs() {
  try {
    const raw = sessionStorage.getItem(STORAGE_KEY)
    if (raw) {
      const data = JSON.parse(raw)
      if (Array.isArray(data.list) && data.list.length) {
        tabsState.list = data.list.filter(t => t && t.path)
        tabsState.active = data.active || tabsState.list[0].path
        return
      }
    }
  } catch (e) { /* 数据损坏则忽略，走默认 */ }
  tabsState.list = [{ path: HOME_PATH, title: HOME_TITLE }]
  tabsState.active = HOME_PATH
  persist()
}

export function isHome(path) {
  return path === HOME_PATH
}

/** 打开（或激活）标签；已存在则只切激活，不重复添加 */
export function openTab(path, title) {
  if (!path) return
  const found = tabsState.list.find(t => t.path === path)
  if (!found) {
    // 超过上限时，从最左侧可关闭的标签开始淘汰
    if (tabsState.list.length >= MAX_TABS) {
      const idx = tabsState.list.findIndex(t => !isHome(t.path))
      if (idx >= 0) tabsState.list.splice(idx, 1)
    }
    tabsState.list.push({ path, title: title || path })
  } else if (title) {
    found.title = title
  }
  tabsState.active = path
  persist()
}

/** 关闭标签，返回关闭后应激活的路径（null 表示无需跳转） */
export function closeTab(path) {
  const idx = tabsState.list.findIndex(t => t.path === path)
  if (idx < 0 || isHome(path)) return null
  tabsState.list.splice(idx, 1)
  delete tabsState.versions[path]

  let next = null
  if (tabsState.active === path) {
    const fallback = tabsState.list[idx] || tabsState.list[idx - 1] || tabsState.list[0]
    tabsState.active = fallback ? fallback.path : HOME_PATH
    next = tabsState.active
  }
  if (!tabsState.list.length) {
    tabsState.list = [{ path: HOME_PATH, title: HOME_TITLE }]
    tabsState.active = HOME_PATH
    next = HOME_PATH
  }
  persist()
  return next
}

export function closeOthers(path) {
  if (isHome(path)) return null   // 首页不允许“关闭其他”
  const keep = tabsState.list.find(t => t.path === path)
  tabsState.list = [
    { path: HOME_PATH, title: HOME_TITLE },
    ...(keep ? [keep] : [])
  ]
  tabsState.active = path
  Object.keys(tabsState.versions).forEach(p => { if (!isHome(p) && p !== path) delete tabsState.versions[p] })
  persist()
  return path
}

export function closeRight(path) {
  const idx = tabsState.list.findIndex(t => t.path === path)
  if (idx < 0) return null
  const removed = tabsState.list.slice(idx + 1)
  tabsState.list = tabsState.list.slice(0, idx + 1)
  removed.forEach(t => delete tabsState.versions[t.path])
  if (!tabsState.list.find(t => t.path === tabsState.active)) {
    tabsState.active = path
  }
  persist()
  return tabsState.active
}

export function closeAll() {
  tabsState.list = [{ path: HOME_PATH, title: HOME_TITLE }]
  tabsState.active = HOME_PATH
  tabsState.versions = {}
  persist()
  return HOME_PATH
}

/** 局部刷新：版本号 +1 → 组件 key 变化 → 该页重建（其他页缓存不受影响） */
export function refreshTab(path) {
  tabsState.versions[path] = (tabsState.versions[path] || 0) + 1
}

export function versionOf(path) {
  return tabsState.versions[path] || 0
}

/** 401 / 退出登录时清空，避免脏数据残留 */
export function resetTabs() {
  tabsState.list = [{ path: HOME_PATH, title: HOME_TITLE }]
  tabsState.active = HOME_PATH
  tabsState.versions = {}
  try { sessionStorage.removeItem(STORAGE_KEY) } catch (e) { /* ignore */ }
}

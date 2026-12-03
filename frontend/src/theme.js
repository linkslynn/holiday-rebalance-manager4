/**
 * 主题系统（v1.01 重构）
 *
 * 三种来源，优先级从高到低：
 *   1. 用户在界面上手动选择（localStorage: tx4.themeMode = 'manual' + tx4.theme）
 *   2. 自动模式按时间：6:00–18:00 浅色，18:00–6:00 深色（localStorage: tx4.themeMode = 'auto'，默认）
 *   3. 无存储时按当前时间推断
 *
 * 预留扩展：THEMES 里 available=false 的条目（紫/黄/蓝/自定义图片）已具备数据结构，
 * 后续只需补 CSS 变量块并把 available 置 true，不必再改调用方。
 * kind='image' 的主题通过 --theme-image 变量注入，配合 body::before 铺底（见 themes-extra.css）。
 */

export const THEMES = {
  light: { label: '浅色', kind: 'color', available: true, icon: 'sun' },
  dark: { label: '深色', kind: 'color', available: true, icon: 'moon' },
  // —— 以下为预留位，UI 暂不展示 ——
  purple: { label: '紫罗兰', kind: 'color', available: false, tokens: {} },
  amber: { label: '暖阳', kind: 'color', available: false, tokens: {} },
  ocean: { label: '海蓝', kind: 'color', available: false, tokens: {} },
  image: { label: '自定义图片', kind: 'image', available: false }
}

export const DAY_START = 6
export const DAY_END = 18

const K_MODE = 'tx4.themeMode'
const K_THEME = 'tx4.theme'
const K_IMAGE = 'tx4.themeImage'

/** 按小时判断应为浅色还是深色 */
export function autoTheme(date = new Date()) {
  const h = date.getHours()
  return h >= DAY_START && h < DAY_END ? 'light' : 'dark'
}

export function getMode() {
  const m = localStorage.getItem(K_MODE)
  return m === 'manual' ? 'manual' : 'auto'
}

/** 计算当前应生效的主题名 */
export function resolveTheme() {
  if (getMode() === 'manual') {
    const t = localStorage.getItem(K_THEME)
    return THEMES[t] ? t : autoTheme()
  }
  return autoTheme()
}

/** 应用主题：写 data-theme，并处理自定义图片背景 */
export function applyTheme(name) {
  const def = THEMES[name] || THEMES.light
  document.documentElement.setAttribute('data-theme', name)

  // 预留：主题自带 token 时注入，避免逐个写 CSS 块
  if (def.tokens) {
    Object.entries(def.tokens).forEach(([k, v]) => document.documentElement.style.setProperty(k, v))
  }

  if (def.kind === 'image') {
    const img = localStorage.getItem(K_IMAGE)
    if (img) document.documentElement.style.setProperty('--theme-image', `url("${img}")`)
  } else {
    document.documentElement.style.removeProperty('--theme-image')
  }
  return name
}

export function setManual(name) {
  localStorage.setItem('tx4.themeMode', 'manual')
  localStorage.setItem(K_THEME, name)
  return applyTheme(name)
}

export function setAuto() {
  localStorage.setItem('tx4.themeMode', 'auto')
  localStorage.removeItem(K_THEME)
  return applyTheme(autoTheme())
}

/** 头部按钮：自动 → 浅色 → 深色 → 自动 */
export function cycleTheme() {
  const mode = getMode()
  if (mode === 'auto') return { theme: setManual('light'), mode: 'manual' }
  const cur = localStorage.getItem(K_THEME)
  if (cur === 'light') return { theme: setManual('dark'), mode: 'manual' }
  return { theme: setAuto(), mode: 'auto' }
}

export function themeMeta(name) {
  return THEMES[name] || THEMES.light
}

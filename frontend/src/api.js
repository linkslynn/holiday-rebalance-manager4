import { resetTabs } from './store/tabs'
const BASE = '/api'

export function getToken() {
  return localStorage.getItem('tx4.token') || ''
}
export function setToken(t) {
  if (t) localStorage.setItem('tx4.token', t)
  else localStorage.removeItem('tx4.token')
}

function qs(params) {
  if (!params) return ''
  const p = new URLSearchParams()
  Object.entries(params).forEach(([k, v]) => {
    if (v === undefined || v === null || v === '') return
    p.append(k, v)
  })
  const s = p.toString()
  return s ? '?' + s : ''
}

export async function request(path, { method = 'GET', body, params, raw } = {}) {
  const headers = { 'Content-Type': 'application/json' }
  const token = getToken()
  if (token) headers.Authorization = 'Bearer ' + token

  const res = await fetch(BASE + path + qs(params), {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body)
  })

  // 滑动续期：后端在令牌临近过期时会带回新令牌，这里静默替换
  const fresh = res.headers.get('X-Refresh-Token')
  if (fresh) setToken(fresh)

  if (res.status === 401) {
    // 后端会区分：登录已过期 / 账号被禁用 / 密码已变更，这里把原因带到登录页
    let msg = '登录状态已失效，请重新登录'
    try {
      const j = await res.json()
      if (j && j.msg) msg = j.msg
    } catch (e) { /* 忽略解析失败 */ }
    setToken('')
    resetTabs()   // 401 前清空标签缓存，避免换账号后残留上一个身份的页面
    try { sessionStorage.setItem('tx4.authMsg', msg) } catch (e) {}
    if (!location.hash.includes('/login')) location.hash = '#/login'
    throw new Error(msg)
  }
  if (raw) return res

  let json
  try {
    json = await res.json()
  } catch (e) {
    throw new Error('服务返回异常（HTTP ' + res.status + '）')
  }
  if (json.code !== 0) throw new Error(json.msg || '操作失败')
  return json.data
}

export const api = {
  get: (p, params) => request(p, { params }),
  post: (p, body) => request(p, { method: 'POST', body }),
  put: (p, body) => request(p, { method: 'PUT', body }),
  del: (p) => request(p, { method: 'DELETE' }),
  upload: async (file, bizType = 'APPEAL') => {
    const fd = new FormData()
    fd.append('file', file)
    fd.append('bizType', bizType)
    const res = await fetch(BASE + '/attachments', {
      method: 'POST',
      headers: { Authorization: 'Bearer ' + getToken() },
      body: fd
    })
    const json = await res.json()
    if (json.code !== 0) throw new Error(json.msg || '上传失败')
    return json.data
  }
}

export async function download(path, filename) {
  const res = await fetch(BASE + path, { headers: { Authorization: 'Bearer ' + getToken() } })
  if (!res.ok) {
    let msg = '下载失败'
    try { msg = (await res.json()).msg || msg } catch (e) {}
    throw new Error(msg)
  }
  const blob = await res.blob()
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = filename
  document.body.appendChild(a)
  a.click()
  a.remove()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}

export function fileUrl(id, download) {
  const t = encodeURIComponent(getToken())
  return `${BASE}/attachments/${id}?download=${download ? 1 : 0}&token=${t}`
}

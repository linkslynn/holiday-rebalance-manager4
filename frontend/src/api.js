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

  if (res.status === 401) {
    setToken('')
    if (!location.hash.includes('/login')) location.hash = '#/login'
    throw new Error('登录状态已失效，请重新登录')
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

export function fileUrl(id, download) {
  const t = encodeURIComponent(getToken())
  return `${BASE}/attachments/${id}?download=${download ? 1 : 0}&token=${t}`
}

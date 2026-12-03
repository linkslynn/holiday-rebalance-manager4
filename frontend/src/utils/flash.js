/** 定位到第 index 行并做三次呼吸高亮（0.5s 一次） */
export function flashRowAt(index, appealId) {
  const tr = (appealId
    ? document.querySelector(`tbody tr[data-appeal="${appealId}"]`)
    : null) || document.querySelectorAll('tbody tr')[index]
  if (!tr) return false
  tr.scrollIntoView({ block: 'center' })
  tr.classList.add('flash-row')
  setTimeout(() => tr.classList.remove('flash-row'), 1700)
  return true
}

/** 从地址栏 hash 中取参数 */
export function hashParam(name) {
  const m = location.hash.match(new RegExp(name + '=([^&]+)'))
  return m ? decodeURIComponent(m[1]) : ''
}

/** 列表渲染有延迟：轮询等待目标行出现，最多 15 次（3 秒） */
export function flashRowAtRetry(index, tries = 15, appealId = '') {
  if (index < 0) return
  let n = 0
  const t = setInterval(() => {
    n++
    if (flashRowAt(index, appealId)) clearInterval(t)
    else if (n > tries) clearInterval(t)
  }, 200)
}

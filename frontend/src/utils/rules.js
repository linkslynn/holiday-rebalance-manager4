import { computed, reactive } from 'vue'
import { state } from '../store'

/** 规则提示文案：全部基于 /api/meta 的实时规则，配置修改后自动更新。 */

const pad = (n) => String(n).padStart(2, '0')
export function hm(m) {
  if (m === null || m === undefined) return '--:--'
  if (m >= 1440) return '24:00'
  return pad(Math.floor(m / 60)) + ':' + pad(m % 60)
}
const rangeText = (rs) => (rs && rs.length ? rs.map(([a, b]) => `${hm(a)}-${hm(b)}`).join('、') : '')

export function otRanges() {
  return (state.meta?.rules?.otBan || []).map(([a, b]) => [Number(a), Number(b)])
}
export function lvRanges() {
  return (state.meta?.rules?.lvBan || []).map(([a, b]) => [Number(a), Number(b)])
}
/** 加班：结束 ≤ 09:00 为禁申请，其余为扣除 */
export function splitOt() {
  const rs = otRanges()
  return {
    block: rs.filter(([, b]) => b <= 540),
    rest: rs.filter(([a, b]) => a >= 540 && b <= 1440)
  }
}
/** 调休：12:00-15:00 为扣除，其余为禁申请 */
export function splitLv() {
  const rs = lvRanges()
  return {
    rest: rs.filter(([a, b]) => a >= 720 && b <= 900),
    block: rs.filter(([a, b]) => !(a >= 720 && b <= 900))
  }
}
function overlap(a, b, rs) {
  let sum = 0
  for (const [x, y] of rs) sum += Math.max(0, Math.min(b, y) - Math.max(a, x))
  return sum
}
/** 调休 09:00-18:00 的实际小时数（扣除午休后） */
export function leaveNetHours() {
  const { rest } = splitLv()
  return Math.round(((1080 - 540 - overlap(540, 1080, rest)) / 60) * 100) / 100
}
function minOf(key, def) {
  const v = state.meta?.rules?.[key]
  return Number(v === undefined || v === null ? def : v)
}
/** 工作日加班的最早可填时间：取 18:00 之后休息段的结束时间 */
export function workdayStartTime() {
  const { rest } = splitOt()
  const late = rest.filter(([a]) => a >= 1080).map(([, b]) => b).sort((x, y) => x - y)
  return hm(late.length ? late[late.length - 1] : 1110)
}

// 用 reactive 包一层：模板里 ruleTips.xxx 会自动解包 computed，直接得到文案
export const ruleTips = reactive({
  overtimeHeader: computed(() => {
    const { rest } = splitOt()
    return `自动模式扣除 ${rangeText(rest) || '—'} 休息时段；标准模式按区间总时长计算且备注必填。`
      + `工作日满 ${minOf('minWorkday', 2)} 小时、休息日与节假日满 ${minOf('minRest', 3)} 小时才计入。`
  }),
  overtimePeriod: computed(() => {
    const { block } = splitOt()
    return `工作日/补班日：${workdayStartTime()}-次日可填（09:00-18:00 为上班时段）；`
      + `休息日/节假日：全天可填（${rangeText(block) || '—'} 为不可申请时段）。`
      + '结束时间早于开始时间时，按次日计算。'
  }),
  overtimeCalc: computed(() => {
    const { rest } = splitOt()
    return `自动：扣除 ${rangeText(rest) || '—'} 休息时段；标准：按区间总时长计算，不扣除，备注必填。`
  }),
  leaveHeader: computed(() => {
    const { rest, block } = splitLv()
    return `自动模式扣除 ${rangeText(rest) || '—'}（09:00-18:00 记 ${leaveNetHours()} 小时）；`
      + '标准模式按区间总时长计算且备注必填。节假日与周末不可申请（补班日除外），'
      + `${rangeText(block) || '—'} 不可申请，时长 30 分钟一档。`
  }),
  leavePeriod: computed(() => {
    const { rest, block } = splitLv()
    return `调休时段不能落在 ${rangeText(block) || '—'}；${rangeText(rest) || '—'} 为休息扣除段。`
      + '结束时间早于开始时间时，按次日计算。'
  }),
  leaveCalc: computed(() => {
    const { rest } = splitLv()
    return `自动：扣除 ${rangeText(rest) || '—'}；标准：按区间总时长计算，不扣除，备注必填。`
  })
})

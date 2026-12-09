<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import PageHead from '../components/PageHead.vue'
import PendingCard from '../components/PendingCard.vue'
import Battery from '../components/Battery.vue'
import BarChart from '../components/BarChart.vue'
import DonutChart from '../components/DonutChart.vue'
import LineChart from '../components/LineChart.vue'
import Modal from '../components/Modal.vue'
import Icon from '../components/Icon.vue'
import { api } from '../api'
import { state, isManager, fmt, toast } from '../store'

const router = useRouter()
const loading = ref(true)
const refreshing = ref(false)
const d = ref(null)
const mine = ref(null)
const posRange = ref('year')
const trendRange = ref('year')
const labelOf = (v) => ({ year: '本年度', '6m': '近 6 个月', '3m': '近 3 个月' }[v] || '本年度')
const posRangeLabel = computed(() => labelOf(posRange.value))
const trendRangeLabel = computed(() => labelOf(trendRange.value))
const dlg = ref(null)

const posDonut = computed(() => (d.value?.positionDist || []).map(r => ({ name: r.position || '未设置', v: fmt(r.hours) })))
const POS_COLORS = ['#B5FF58', '#5380DF', '#C7A9FE', '#FB9017', '#34FFDD', '#FB6364', '#8BD450', '#E86FD0']
const posData = computed(() => {
  const rows = d.value?.positionDist || []
  return rows.map((r, i) => ({
    label: r.position || '未设置',
    v: fmt(r.hours),
    color: POS_COLORS[i % POS_COLORS.length],
    detail: (r.members || []).map(m => ({ name: m.name, v: fmt(m.hours) }))
  }))
})

const trendSeries = computed(() => {
  const rows = d.value?.monthly || []
  return [
    { name: '加班折算', color: 'var(--accent)', data: rows.map(r => ({ label: r.label, v: r.ot })) },
    { name: '调休消耗', color: 'var(--warn)', data: rows.map(r => ({ label: r.label, v: r.lv })) },
    { name: '加班时长', color: '#5380DF', data: rows.map(r => ({ label: r.label, v: r.raw })) }
  ]
})

const mySeries = computed(() => {
  const rows = mine.value?.trend || []
  return [
    { name: '加班折算', color: 'var(--accent)', data: rows.map(r => ({ label: r.label, v: r.ot })) },
    { name: '调休消耗', color: 'var(--warn)', data: rows.map(r => ({ label: r.label, v: r.lv })) },
    { name: '加班时长', color: '#5380DF', data: rows.map(r => ({ label: r.label, v: r.raw })) }
  ]
})

async function load() {
  // 已有数据时只做局部刷新，避免整页闪白与滚动位置丢失
  if (d.value || mine.value) refreshing.value = true
  else loading.value = true
  try {
    if (isManager.value) d.value = await api.get('/stats/overview', { range: posRange.value, posRange: posRange.value, trendRange: trendRange.value })
    else mine.value = await api.get('/stats/me', { range: trendRange.value })
  } finally {
    loading.value = false
    refreshing.value = false
  }
}
onMounted(load)

const staffList = ref([])
const staffLoading = ref(false)
async function openAllStaff() {
  dlg.value = 'staff'
  staffLoading.value = true
  try {
    const r = await api.get('/balance/staff')
    const rows = Array.isArray(r) ? r : (r?.rows || [])
    staffList.value = rows.slice().sort((a, b) => Number(b.balance) - Number(a.balance))
  } catch (e) {
    toast(e.message || '无权查看全员余额', 'danger')
    dlg.value = null
  } finally { staffLoading.value = false }
}
function openOt() { dlg.value = 'ot' }
function openLv() { dlg.value = 'lv' }

const greeting = computed(() => {
  const h = new Date().getHours()
  return h < 12 ? '上午好' : h < 18 ? '下午好' : '晚上好'
})
</script>

<template>
  <div v-if="loading" class="empty"><div class="t1">加载中…</div></div>
  <div v-else class="page-body" :class="{ 'is-refreshing': refreshing }">

  <!-- ============ 管理侧 ============ -->
  <div v-if="isManager && d">
    <PageHead :title="`${greeting}，${state.user?.name}`"
              :desc="`全部门调休总览 · 参与统计 ${d.staffCount} 人 · 数据实时来自台账`">
      <template #actions>
        <button class="btn" @click="router.push('/stats')">统计分析</button>
        <button class="btn btn-primary" @click="router.push('/ledger-overtime')">进入台账</button>
      </template>
    </PageHead>

    <div class="stat-grid">
      <Battery style="grid-column:span 2" :earned="d.earned" :used="d.used" :balance="d.balance"
               title="全体调休余额合计" clickable @click="openAllStaff" />

      <div class="stat-card clickable" @click="openOt">
        <div class="stat-label">全体上月加班（折算后）<Icon name="info" :size="14" /></div>
        <div class="stat-num">{{ fmt(d.lastMonth.otHours) }}<span class="unit">h</span></div>
        <div class="stat-trend"><span class="muted">{{ d.lastMonth.monthLabel }} · {{ d.lastMonth.otPeople }} 人 · 原始 {{ fmt(d.lastMonth.otRawHours) }} h</span></div>
      </div>

      <div class="stat-card clickable" @click="openLv">
        <div class="stat-label">全体上月调休消耗<Icon name="info" :size="14" /></div>
        <div class="stat-num">{{ fmt(d.lastMonth.lvHours) }}<span class="unit">h</span></div>
        <div class="stat-trend"><span class="muted">{{ d.lastMonth.monthLabel }} · {{ d.lastMonth.lvPeople }} 人使用</span></div>
      </div>
    </div>

    <div class="chart-grid" style="margin-top:16px">
      <div class="card">
        <div class="card-head">
          <div class="card-title">岗位加班分布 <span class="card-sub">折算后 · 悬停看成员</span></div>
          <div class="flex gap2">
            <select v-model="posRange" class="select w-sm" @change="load">
              <option value="year">本年度</option>
              <option value="6m">近 6 个月</option>
              <option value="3m">近 3 个月</option>
            </select>
          </div>
        </div>
        <div class="card-body tight">
          <BarChart v-if="posData.length" :data="posData" :height="280" />
          <div v-else class="empty"><div class="t1">当前区间没有加班记录</div></div>
        </div>
      </div>

      <div class="card">
        <div class="card-head">
          <div class="card-title">岗位余额占比</div>
          <button class="icon-btn" title="查看统计分析" @click="router.push('/stats')"><Icon name="arrow" :size="16" /></button>
        </div>
        <div class="card-body">
          <DonutChart v-if="posDonut.length" :data="posDonut" />
          <div v-else class="empty"><div class="t1">暂无数据</div></div>
        </div>
      </div>
    </div>

    <div class="card" style="margin-top:16px">
      <div class="card-head">
        <div class="card-title">全部门加班与调休趋势 <span class="card-sub">{{ trendRangeLabel }}</span></div>
        <div class="flex gap2" style="align-items:center">
          <div class="chart-legend" style="padding:0">
            <span><i style="background:var(--accent)"></i>加班折算</span>
            <span><i style="background:var(--warn)"></i>调休消耗</span>
            <span><i style="background:#5380DF"></i>加班时长</span>
          </div>
          <select v-model="trendRange" class="select w-sm" @change="load">
            <option value="year">本年度</option>
            <option value="6m">近 6 个月</option>
            <option value="3m">近 3 个月</option>
          </select>
        </div>
      </div>
      <div class="chart-box"><LineChart :series="trendSeries" :height="300" /></div>
    </div>

    <div class="card" style="margin-top:16px">
      <div class="card-head"><div class="card-title">待我处理</div></div>
      <div class="card-body tight">
        <div class="flex gap3" style="flex-wrap:wrap">
          <button class="btn" @click="router.push('/approval')">审批中心
            <span class="menu-badge" style="position:static;margin-left:6px">{{ state.meta.pending?.total || 0 }}</span>
          </button>
          <button class="btn" @click="router.push('/messages')">消息与公告</button>
        </div>
      </div>
    </div>

    <!-- 高水位弹窗 -->
    <Modal v-if="dlg === 'staff'" title="全员调休余额" width="wide" hide-foot no-scroll @close="dlg = null">
      <div class="staff-dialog">
        <div class="staff-fixed">
          <div class="flex" style="justify-content:space-between;align-items:center">
            <div class="sm muted">共 {{ staffList.length }} 人 · 按余额降序 · 余额 = 累计折算 − 已使用</div>
            <button class="btn" @click="router.push('/all-staff'); dlg = null">查看完整页面</button>
          </div>
        </div>
        <div v-if="staffLoading" class="empty" style="padding:24px"><div class="t1">加载中…</div></div>
        <div v-else class="staff-scroll">
          <table class="table table-center dialog-table compact">
            <thead><tr><th>姓名</th><th>部门</th><th>岗位</th><th>累计折算</th><th>已使用</th><th>余额</th></tr></thead>
            <tbody>
              <tr v-for="s in staffList" :key="s.id">
                <td><b>{{ s.name }}</b></td>
                <td class="sm">{{ s.department || '—' }}</td>
                <td class="sm muted">{{ s.position || '—' }}</td>
                <td class="num">{{ fmt(s.earned) }}</td>
                <td class="num">{{ fmt(s.used) }}</td>
                <td class="num"><b :class="Number(s.balance) > 0 ? 'num-pos' : 'num-neg'">{{ fmt(s.balance) }}</b></td>
              </tr>
              <tr v-if="!staffList.length"><td colspan="6" class="muted">暂无数据</td></tr>
            </tbody>
          </table>
        </div>
      </div>
    </Modal>

    <!-- 上月加班明细 -->
    <Modal v-if="dlg === 'ot'" :title="`上月加班明细 · ${d.lastMonth.monthLabel}`" width="wide" hide-foot @close="dlg = null">
      <table class="table table-center dialog-table compact">
        <thead><tr><th>姓名</th><th>部门</th><th>加班时长</th><th>折算后</th></tr></thead>
        <tbody>
          <tr v-for="r in d.lastMonth.otDetail" :key="r.name">
            <td><b>{{ r.name }}</b></td><td class="sm muted">{{ r.department }}</td>
            <td class="num">{{ fmt(r.rawHours) }}</td><td class="num"><b class="num-pos">{{ fmt(r.hours) }}</b></td>
          </tr>
          <tr v-if="!d.lastMonth.otDetail.length"><td colspan="4" class="muted">上月没有加班记录</td></tr>
        </tbody>
      </table>
    </Modal>

    <!-- 上月调休明细 -->
    <Modal v-if="dlg === 'lv'" :title="`上月调休消耗 · ${d.lastMonth.monthLabel}`" width="wide" hide-foot @close="dlg = null">
      <table class="table table-center dialog-table compact">
        <thead><tr><th>姓名</th><th>部门</th><th>消耗时长</th></tr></thead>
        <tbody>
          <tr v-for="r in d.lastMonth.lvDetail" :key="r.name">
            <td><b>{{ r.name }}</b></td><td class="sm muted">{{ r.department }}</td>
            <td class="num"><b class="num-neg">{{ fmt(r.hours) }}</b></td>
          </tr>
          <tr v-if="!d.lastMonth.lvDetail.length"><td colspan="3" class="muted">上月没有调休记录</td></tr>
        </tbody>
      </table>
    </Modal>
  </div>

  <!-- ============ 员工侧 ============ -->
  <div v-else-if="mine">
    <PendingCard />
    <PageHead :title="`${greeting}，${state.user?.name}`"
              :desc="`${state.user?.department || ''} · ${state.user?.position || ''} · 余额实时来自台账`">
      <template #actions>
        <button class="btn" @click="router.push('/my-balance')">我的流水</button>
        <button class="btn btn-primary" @click="router.push('/my-overtime')">查看我的加班</button>
      </template>
    </PageHead>

    <div class="stat-grid">
      <Battery style="grid-column:span 2" :earned="mine.earned" :used="mine.used" :balance="mine.balance"
               title="我的可用调休余额" />
      <div class="stat-card">
        <div class="stat-label">上月加班（折算后）</div>
        <div class="stat-num">{{ fmt(mine.lastMonthOt) }}<span class="unit">h</span></div>
        <div class="stat-trend"><span class="muted">{{ mine.lastMonthLabel }}</span></div>
      </div>
      <div class="stat-card">
        <div class="stat-label">上月调休消耗</div>
        <div class="stat-num">{{ fmt(mine.lastMonthLv) }}<span class="unit">h</span></div>
        <div class="stat-trend"><span class="muted">{{ mine.lastMonthLabel }}</span></div>
      </div>
    </div>

    <div class="card" style="margin-top:16px">
      <div class="card-head">
        <div class="card-title">我的加班与调休趋势</div>
        <div class="chart-legend">
          <span><i style="background:var(--accent)"></i>加班折算</span>
          <span><i style="background:var(--warn)"></i>调休消耗</span>
          <span><i style="background:#5380DF"></i>加班时长</span>
        </div>
        <select v-model="trendRange" class="select w-sm" @change="load">
          <option value="year">近 12 个月</option>
          <option value="6m">近 6 个月</option>
          <option value="3m">近 3 个月</option>
        </select>
      </div>
      <div class="chart-box"><LineChart :series="mySeries" :height="280" /></div>
    </div>

    <div class="grid-2" style="display:grid;grid-template-columns:repeat(auto-fit,minmax(280px,1fr));gap:16px;margin-top:16px">
      <div class="card">
        <div class="card-head"><div class="card-title">记录有误？</div></div>
        <div class="card-body">
          <p class="sm muted">如果某条加班或调休记录与事实不符，可在对应列表点击「举手」提交疑问；如果整段时间没被记录，可直接补录。</p>
          <div class="flex gap2" style="margin-top:12px;flex-wrap:wrap">
            <button class="btn" @click="router.push('/my-overtime')">我的加班</button>
            <button class="btn" @click="router.push('/appeal-overtime')">申请补录加班</button>
            <button class="btn" @click="router.push('/appeal-leave')">申请补录调休</button>
          </div>
        </div>
      </div>
      <div class="card">
        <div class="card-head"><div class="card-title">我的申请</div></div>
        <div class="card-body">
          <p class="sm muted">审批中 {{ state.meta.pending?.appeals || 0 }} 条补录、{{ state.meta.pending?.disputes || 0 }} 条疑问。</p>
          <div class="flex gap2" style="margin-top:12px">
            <button class="btn btn-primary" @click="router.push('/my-applications')">查看进度</button>
            <button class="btn" @click="router.push('/messages')">消息</button>
          </div>
        </div>
      </div>
    </div>
  </div>
  </div>
</template>

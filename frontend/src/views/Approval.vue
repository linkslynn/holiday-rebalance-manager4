<script setup>
import { computed, onMounted, ref } from 'vue'
import PageHead from '../components/PageHead.vue'
import InfoTooltip from '../components/InfoTooltip.vue'
import Pager from '../components/Pager.vue'
import Modal from '../components/Modal.vue'
import Icon from '../components/Icon.vue'
import { api, fileUrl } from '../api'
import { fmt, toast, refreshPending, DAY_LABEL, STATUS_LABEL, STATUS_TAG } from '../store'

const tab = ref('appeal')        // appeal | dispute
const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(20)
const loading = ref(false)
const f = ref({ status: 'ALL', kind: '', keyword: '', dateFrom: '', dateTo: '' })

const detail = ref(null)
const detailType = ref('appeal')
const actKind = ref('')          // approve | reject | accept
const reason = ref('')
const busy = ref(false)

const TABS = [
  { key: 'appeal', label: '补录申请' },
  { key: 'dispute', label: '记录疑问' }
]
const REASON_LABEL = {
  DURATION: '时长不符', DATE: '日期不符', RATIO: '折算系数有误',
  NOT_MINE: '该记录不是我的', OTHER: '其他'
}

async function load() {
  loading.value = true
  try {
    const params = { keyword: f.value.keyword, page: page.value, size: size.value, all: true }
    if (f.value.dateFrom) params.dateFrom = f.value.dateFrom
    if (f.value.dateTo) params.dateTo = f.value.dateTo
    if (f.value.status && f.value.status !== 'ALL') params.status = f.value.status
    if (tab.value === 'appeal' && f.value.kind) params.kind = f.value.kind
    const d = await api.get(tab.value === 'appeal' ? '/appeals' : '/disputes', params)
    rows.value = d.rows
    total.value = d.total
  } finally {
    loading.value = false
  }
}
function goLedger(r) {
  const path = r.kind === 'OT' ? 'ledger-overtime' : 'ledger-leave'
  location.hash = '#/' + path + (r.id ? '?appealId=' + r.id : '')
}

onMounted(() => {
  if (/disputeId=/.test(location.hash)) tab.value = 'dispute'
  load().then(() => {
    const byId = location.hash.match(/(?:appealId|disputeId)=(\d+)/)
    if (byId) {
      const idx = rows.value.findIndex(x => String(x.id) === byId[1])
      if (idx >= 0) {
        setTimeout(() => {
          const tr = document.querySelectorAll('tbody tr')[idx]
          if (!tr) return
          tr.scrollIntoView({ block: 'center' })
          tr.classList.add('flash-row')
          setTimeout(() => tr.classList.remove('flash-row'), 1700)
        }, 300)
      }
      return
    }
    const m = location.hash.match(/highlight=([^&]+)/)
    if (!m) return
    const no = decodeURIComponent(m[1]).trim()
    // 列表可能是异步渲染，轮询最多 3 秒直到找到目标行
    let tries = 0
    const timer = setInterval(() => {
      tries++
      const rows = [...document.querySelectorAll('tbody tr')]
      const tr = rows.find(x => x.textContent.includes(no))
      if (tr) {
        clearInterval(timer)
        tr.scrollIntoView({ block: 'center' })
        tr.classList.add('flash-row')
        setTimeout(() => tr.classList.remove('flash-row'), 1700)
      } else if (tries > 15) {
        clearInterval(timer)
        toast('未在当前列表找到该单，可能是类型或筛选不匹配', 'warn')
      }
    }, 200)
  })
})

function switchTab(k) { tab.value = k; page.value = 1; rows.value = []; load() }
function changePage(p) { page.value = p; load() }
function changeSize(s) { size.value = s; page.value = 1; load() }

async function openDetail(r) {
  detailType.value = tab.value
  try {
    detail.value = await api.get((tab.value === 'appeal' ? '/appeals/' : '/disputes/') + r.id)
  } catch (e) { toast(e.message, 'danger') }
}

function startAct(kind) { actKind.value = kind; reason.value = '' }

async function confirmAct() {
  if (actKind.value === 'reject' && !reason.value.trim()) { toast('驳回必须填写原因', 'warn'); return }
  busy.value = true
  try {
    const base = detailType.value === 'appeal' ? '/approvals/appeals/' : '/approvals/disputes/'
    const url = base + detail.value.id + '/' + actKind.value
    const body = actKind.value === 'reject' ? { reason: reason.value }
      : detailType.value === 'appeal' ? { remark: reason.value } : { reply: reason.value }
    await api.post(url, body)
    toast('处理完成，已回消息给员工')
    detail.value = null; actKind.value = ''
    await refreshPending()
    load()
  } catch (e) {
    toast(e.message, 'danger')
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div>
    <PageHead title="审批中心">
      <template #title-extra><InfoTooltip content="逐条处理员工补录与记录疑问；不提供批量操作，避免大面积误操作。" :max-width="320" /></template>
      <template #actions>
        <span class="tag tag-warn">待处理 {{ rows.filter(r => r.status === 'PENDING').length }} 条</span>
      </template>
    </PageHead>

    <div class="card">
      <div class="card-head" style="gap:12px;flex-wrap:wrap">
        <div class="flex gap2">
          <button v-for="t in TABS" :key="t.key" class="btn" :class="{ 'btn-primary': tab === t.key }"
                  @click="switchTab(t.key)">{{ t.label }}</button>
        </div>
        <div class="flex gap2" style="margin-left:auto;flex-wrap:wrap">
          <select v-if="tab === 'appeal'" v-model="f.kind" class="select" style="width:130px" @change="page = 1; load()">
            <option value="">全部类型</option>
            <option value="OT">加班补录</option>
            <option value="LV">调休补录</option>
          </select>
          <select v-model="f.status" class="select" style="width:130px" @change="page = 1; load()">
            <option value="ALL">全部</option>
            <option value="PENDING">待处理</option>
            <option value="ENDED">已结束</option>
            <option value="">全部</option>
          </select>
          <div class="search-box" style="position:relative">
            <Icon name="search" :size="16" />
            <input v-model="f.dateFrom" class="input" type="date" title="开始日期" style="width:150px" @change="page = 1; load()" />
            <span class="sm muted">至</span>
            <input v-model="f.dateTo" class="input" type="date" title="结束日期" style="width:150px" @change="page = 1; load()" />
            <input v-model="f.keyword" class="input" placeholder="姓名 / 单号（可选）" style="width:150px"
                   @keyup.enter="page = 1; load()" />
          </div>
        </div>
      </div>

      <div class="table-wrap" style="border:none;border-radius:0">
        <table class="table table-center">
          <thead v-if="tab === 'appeal'">
            <tr><th>单号</th><th>类型</th><th>申请人</th><th>日期</th><th>时段</th><th>折算/时长</th><th>凭证</th><th>状态</th><th>提交时间</th><th>操作</th></tr>
          </thead>
          <thead v-else>
            <tr><th>单号</th><th>目标记录</th><th>申请人</th><th>疑问类型</th><th>说明</th><th>凭证</th><th>状态</th><th>提交时间</th><th>操作</th></tr>
          </thead>
          <tbody>
            <tr v-for="r in rows" :key="r.id">
              <td class="mono"><a class="src-tag" title="查看该员工对应台账" @click.prevent="goLedger(r)">{{ r.bizNo }}</a></td>
              <template v-if="tab === 'appeal'">
                <td><span class="tag tag-neutral">{{ r.kind === 'OT' ? '加班补录' : '调休补录' }}</span></td>
                <td><b>{{ r.name }}</b></td>
                <td class="sm">{{ r.payload?.date }}</td>
                <td class="sm">{{ (r.payload?.start || '—') }} - {{ (r.payload?.end || '—') }}</td>
                <td class="num">{{ r.kind === 'OT' ? fmt(r.payload?.convertedHours) + ' h' : '—' }}</td>
              </template>
              <template v-else>
                <td class="mono">{{ r.targetNo }}</td>
                <td><b>{{ r.name }}</b></td>
                <td><span class="tag tag-info">{{ REASON_LABEL[r.reasonType] || r.reasonType }}</span></td>
                <td class="sm muted" style="max-width:220px">{{ r.remark || '—' }}</td>
              </template>
              <td class="sm">{{ r.attachmentCount || 0 }} 个</td>
              <td><span class="tag" :class="STATUS_TAG[r.status] || 'tag-neutral'">{{ STATUS_LABEL[r.status] || r.status }}</span></td>
              <td class="sm muted">{{ r.createdAt }}</td>
              <td>
                <button class="ibtn" title="查看详情并处理" @click="openDetail(r)"><Icon name="eye" :size="15" /></button>
              </td>
            </tr>
            <tr v-if="!rows.length && !loading"><td colspan="10">
              <div class="empty" style="padding:32px 0"><div class="t1">当前没有待处理事项</div></div>
            </td></tr>
          </tbody>
        </table>
      </div>
      <Pager :total="total" :page="page" :size="size" @update:page="changePage" @update:size="changeSize" />
    </div>

    <!-- 详情/处理 -->
    <Modal v-if="detail" :title="`处理 ${detail.bizNo}`" width="wide" hide-foot @close="detail = null">
      <div class="kv" style="margin-bottom:14px">
        <template v-if="detailType === 'appeal'">
          <span class="muted">申请人</span><span>{{ detail.name }}（{{ detail.department }}）</span>
          <span class="muted">类型</span><span>{{ detail.kind === 'OT' ? '加班补录' : '调休补录' }}</span>
          <span class="muted">日期</span><span>{{ detail.payload?.date }}</span>
          <span class="muted">时段</span><span>{{ detail.payload?.start || '—' }} - {{ detail.payload?.end || '—' }}</span>
          <span class="muted">打卡时间</span><span>{{ detail.payload?.clock || '—' }}</span>
          <span class="muted">折算/时长</span>
          <span>{{ detail.kind === 'OT' ? fmt(detail.payload?.convertedHours) + ' h' : (detail.payload?.hours || '—') + ' h' }}</span>
          <span class="muted">备注</span><span>{{ detail.payload?.remark || '—' }}</span>
        </template>
        <template v-else>
          <span class="muted">申请人</span><span>{{ detail.name }}（{{ detail.department }}）</span>
          <span class="muted">目标记录</span><span class="mono">{{ detail.targetNo }}</span>
          <span class="muted">疑问类型</span><span>{{ REASON_LABEL[detail.reasonType] || detail.reasonType }}</span>
          <span class="muted">员工说明</span><span>{{ detail.remark || '—' }}</span>
          <span class="muted">拟修正</span>
          <span class="mono">
            {{ detail.proposed && Object.keys(detail.proposed).length
              ? Object.entries(detail.proposed).map(([k, v]) => k + '：' + v).join(' / ') : '无（不改数据）' }}
          </span>
        </template>
        <span class="muted">状态</span>
        <span><span class="tag" :class="STATUS_TAG[detail.status]">{{ STATUS_LABEL[detail.status] || detail.status }}</span></span>
      </div>

      <div class="form-item">
        <label class="form-label">凭证附件（{{ (detail.attachments || []).length }}）</label>
        <div class="flex gap2" style="flex-wrap:wrap">
          <div class="att-grid">
            <a v-for="a in detail.attachments" :key="a.id" class="att-thumb"
               :href="fileUrl(a.id)" target="_blank" rel="noopener" :title="a.fileName">
              <img v-if="(a.mime || '').startsWith('image/')" :src="fileUrl(a.id)" :alt="a.fileName" />
              <span v-else class="att-file">PDF</span>
              <em>{{ a.fileName }}</em>
            </a>
          </div>
          <span v-if="!(detail.attachments || []).length" class="sm muted">无附件</span>
        </div>
      </div>

      <div v-if="detail.status === 'PENDING'" style="margin-top:16px">
        <div class="form-item">
          <label class="form-label">{{ actKind === 'reject' ? '驳回原因（必填）' : '回复说明（选填）' }}</label>
          <textarea v-model="reason" class="input" rows="3" :placeholder="actKind === 'reject' ? '说明不通过的原因，员工会收到这条消息' : '可补充核对说明'"></textarea>
        </div>
        <div class="flex gap2" style="justify-content:flex-end">
          <button class="btn" @click="actKind = 'reject'; reason = ''">驳回</button>
          <button class="btn btn-primary" @click="actKind = detailType === 'appeal' ? 'approve' : 'accept'; reason = ''">
            {{ detailType === 'appeal' ? '同意并采纳' : '采纳并更正' }}
          </button>
        </div>
        <div v-if="actKind" class="flex gap2" style="justify-content:flex-end;margin-top:10px">
          <button class="btn" @click="actKind = ''">取消</button>
          <button class="btn btn-primary" :disabled="busy" @click="confirmAct">
            {{ busy ? '处理中…' : '确认提交' }}
          </button>
        </div>
      </div>
    </Modal>
  </div>
</template>

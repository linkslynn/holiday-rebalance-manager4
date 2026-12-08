<script setup>
import { onMounted, ref } from 'vue'
import PageHead from '../components/PageHead.vue'
import InfoTooltip from '../components/InfoTooltip.vue'
import Pager from '../components/Pager.vue'
import Icon from '../components/Icon.vue'
import { api } from '../api'
import { flashRowAtRetry, hashParam } from '../utils/flash'
import { toast, STATUS_LABEL, STATUS_TAG } from '../store'

const tab = ref('appeal')
const f = ref({ kind: '', status: '', keyword: '', dateFrom: '', dateTo: '' })
function goLedger(r) {
  const path = r.kind === 'OT' ? 'my-overtime' : 'my-leave'
  location.hash = '#/' + path + (r.id ? '?appealId=' + r.id : '')
}
const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(20)
const loading = ref(false)

const REASON_LABEL = {
  DURATION: '时长不符', DATE: '日期不符', RATIO: '折算系数有误',
  NOT_MINE: '该记录不是我的', OTHER: '其他'
}

function flashFromUrl() {
  const aid = hashParam('appealId')
  if (!aid) return
  const idx = (rows.value || []).findIndex(r => String(r.id) === aid)
  if (idx >= 0) flashRowAtRetry(idx, 15, aid)
}

async function load() {
  loading.value = true
  try {
    const params = { status: f.value.status, keyword: f.value.keyword, page: page.value, size: size.value }
    if (f.value.dateFrom) params.dateFrom = f.value.dateFrom
    if (f.value.dateTo) params.dateTo = f.value.dateTo
    if (tab.value === 'appeal' && f.value.kind) params.kind = f.value.kind
    const d = await api.get(tab.value === 'appeal' ? '/appeals' : '/disputes', params)
    rows.value = d.rows
    flashFromUrl()
    total.value = d.total
  } finally { loading.value = false }
}
onMounted(load)

function switchTab(k) { tab.value = k; page.value = 1; load() }
function changePage(p) { page.value = p; load() }
function changeSize(s) { size.value = s; page.value = 1; load() }

async function withdraw(r) {
  try {
    await api.post((tab.value === 'appeal' ? '/appeals/' : '/disputes/') + r.id + '/withdraw', {})
    toast('已撤回')
    load()
  } catch (e) { toast(e.message, 'danger') }
}
</script>

<template>
  <div>
    <PageHead title="我的申请">
      <template #title-extra><InfoTooltip content="你提交的补录与记录疑问都汇总在这里；处理结果同时会推送到「消息」。" :max-width="320" /></template>
      <template #actions>
        <button class="btn" @click="$router.push('/appeal-overtime')">补录加班</button>
        <button class="btn" @click="$router.push('/appeal-leave')">补录调休</button>
      </template>
    </PageHead>

    <div class="card">
      <div class="card-head" style="flex-wrap:wrap;gap:10px">
        <div class="flex gap2">
          <button class="btn" :class="{ 'btn-primary': tab === 'appeal' }" @click="switchTab('appeal')">补录申请</button>
          <button class="btn" :class="{ 'btn-primary': tab === 'dispute' }" @click="switchTab('dispute')">记录疑问</button>
        </div>
        <div class="flex gap2" style="margin-left:auto;flex-wrap:wrap">
          <select v-if="tab === 'appeal'" v-model="f.kind" class="select" style="width:140px" @change="page = 1; load()">
            <option value="">全部类型</option>
            <option value="OT">加班转调休</option>
            <option value="LV">调休使用</option>
          </select>
          <select v-model="f.status" class="select" style="width:130px" @change="page = 1; load()">
            <option value="">全部状态</option>
            <option value="PENDING">审批中</option>
            <option value="ENDED">已结束</option>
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
            <tr><th>单号</th><th>申请类型</th><th>日期</th><th>时段</th><th>摘要</th><th>审批状态</th><th>提交时间</th><th>操作</th></tr>
          </thead>
          <thead v-else>
            <tr><th>单号</th><th>目标记录</th><th>疑问类型</th><th>说明</th><th>审批状态</th><th>提交时间</th><th>操作</th></tr>
          </thead>
          <tbody>
            <tr v-for="r in rows" :key="r.id" :data-appeal="r.appealId" :data-rowid="r.id">
              <td class="mono"><a class="src-tag" title="查看我的台账记录" @click.prevent="goLedger(r)">{{ r.bizNo }}</a></td>
              <template v-if="tab === 'appeal'">
                <td><span class="tag tag-neutral">{{ r.kind === 'OT' ? '加班转调休' : '调休使用' }}</span></td>
                <td class="sm">{{ r.payload?.date }}</td>
                <td class="sm">{{ (r.payload?.start || '—') }} - {{ (r.payload?.end || '—') }}</td>
                <td class="sm muted" style="max-width:200px">{{ r.payload?.remark || '—' }}</td>
              </template>
              <template v-else>
                <td class="mono">{{ r.targetNo }}</td>
                <td><span class="tag tag-info">{{ REASON_LABEL[r.reasonType] || r.reasonType }}</span></td>
                <td class="sm muted" style="max-width:220px">{{ r.remark || '—' }}</td>
              </template>
              <td>
                <span class="tag" :class="STATUS_TAG[r.status] || 'tag-neutral'">{{ STATUS_LABEL[r.status] || r.status }}</span>
                <div v-if="r.reviewRemark" class="cell-sub">{{ r.reviewRemark }}</div>
              </td>
              <td class="sm muted">{{ r.createdAt }}</td>
              <td>
                <button v-if="r.status === 'PENDING'" class="btn btn-ghost btn-sm" @click="withdraw(r)">撤回</button>
                <span v-else class="sm muted">已结束</span>
              </td>
            </tr>
            <tr v-if="!rows.length && !loading"><td colspan="8">
              <div class="empty" style="padding:32px 0"><div class="t1">当前筛选下没有申请</div>
                <div class="t2">切换类型或状态试试</div></div>
            </td></tr>
          </tbody>
        </table>
      </div>
      <Pager :total="total" :page="page" :size="size" @update:page="changePage" @update:size="changeSize" />
    </div>
  </div>
</template>

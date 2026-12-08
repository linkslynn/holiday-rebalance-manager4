<script setup>
import { onMounted, ref } from 'vue'
import PageHead from '../components/PageHead.vue'
import InfoTooltip from '../components/InfoTooltip.vue'
import Pager from '../components/Pager.vue'
import Modal from '../components/Modal.vue'
import Icon from '../components/Icon.vue'
import { api } from '../api'

const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(20)
const f = ref({ keyword: '', module: '', action: '', from: '', to: '' })
const modules = ref([])
const detail = ref(null)
const loading = ref(false)

const ACTION_LABEL = {
  CREATE: '新增', UPDATE: '修改', DELETE: '删除', VOID: '作废', RESTORE: '还原',
  APPROVE: '通过', REJECT: '驳回', WITHDRAW: '撤回'
}

async function load() {
  loading.value = true
  try {
    const d = await api.get('/logs/audit', { ...f.value, page: page.value, size: size.value })
    rows.value = d.rows
    total.value = d.total
  } finally { loading.value = false }
}
onMounted(async () => {
  await load()
  try { modules.value = (await api.get('/logs/audit/modules')).map(x => x.module) } catch (e) {}
})

function reset() { f.value = { keyword: '', module: '', action: '', from: '', to: '' }; page.value = 1; load() }
function changePage(p) { page.value = p; load() }
function changeSize(s) { size.value = s; page.value = 1; load() }
</script>

<template>
  <div>
    <PageHead title="审计日志">
      <template #title-extra><InfoTooltip content="只记「谁改了什么」：业务数据的增删改、作废还原、审批结果。登录登出去「系统日志」看。" :max-width="320" /></template>
    </PageHead>
    <div class="card">
      <div class="card-body tight">
        <div class="filter-row">
          <div class="search-box" style="position:relative">
            <Icon name="search" :size="16" />
            <input v-model="f.keyword" class="input" placeholder="操作人 / 对象" style="width:190px" @keyup.enter="page = 1; load()" />
          </div>
          <select v-model="f.module" class="select" style="width:160px" @change="page = 1; load()">
            <option value="">全部模块</option>
            <option v-for="m in modules" :key="m" :value="m">{{ m }}</option>
          </select>
          <select v-model="f.action" class="select" style="width:130px" @change="page = 1; load()">
            <option value="">全部动作</option>
            <option v-for="(v, k) in ACTION_LABEL" :key="k" :value="k">{{ v }}</option>
          </select>
          <input v-model="f.from" class="input" type="date" style="width:148px" @change="page = 1; load()" />
          <span class="range-dash">至</span>
          <input v-model="f.to" class="input" type="date" style="width:148px" @change="page = 1; load()" />
          <button class="btn-reset" @click="reset"><Icon name="refresh" :size="14" />重置</button>
        </div>
      </div>
      <div class="table-wrap" style="border:none;border-radius:0">
        <table class="table table-center">
          <thead><tr><th>时间</th><th>操作人</th><th>模块</th><th>动作</th><th>对象</th><th>IP</th><th>操作</th></tr></thead>
          <tbody>
            <tr v-for="r in rows" :key="r.id">
              <td class="sm">{{ r.createdAt }}</td>
              <td><b>{{ r.userName || '系统' }}</b></td>
              <td class="sm muted">{{ r.module }}</td>
              <td><span class="tag tag-neutral">{{ ACTION_LABEL[r.action] || r.action }}</span></td>
              <td class="mono">{{ r.target || '—' }}</td>
              <td class="sm muted">{{ r.ip || '—' }}</td>
              <td><button class="ibtn" title="查看变更前后" @click="detail = r"><Icon name="eye" :size="15" /></button></td>
            </tr>
            <tr v-if="!rows.length && !loading"><td colspan="7"><div class="empty" style="padding:28px 0"><div class="t1">没有匹配的日志</div></div></td></tr>
          </tbody>
        </table>
      </div>
      <Pager :total="total" :page="page" :size="size" @update:page="changePage" @update:size="changeSize" />
    </div>

    <Modal v-if="detail" title="变更详情" width="wide" hide-foot @close="detail = null">
      <div class="kv">
        <span class="muted">时间</span><span>{{ detail.createdAt }}</span>
        <span class="muted">操作人</span><span>{{ detail.userName }}（{{ detail.ip }}）</span>
        <span class="muted">模块 / 动作</span><span>{{ detail.module }} / {{ ACTION_LABEL[detail.action] || detail.action }}</span>
        <span class="muted">对象</span><span class="mono">{{ detail.target }}</span>
      </div>
      <div class="log-diff">
        <div>
          <div class="diff-title">变更前</div>
          <pre>{{ detail.beforeJson || '—' }}</pre>
        </div>
        <div>
          <div class="diff-title">变更后</div>
          <pre>{{ detail.afterJson || '—' }}</pre>
        </div>
      </div>
    </Modal>
  </div>
</template>

<style>
.log-diff { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; margin-top: 14px; }
.log-diff .diff-title { font-size: var(--fs-xs); color: var(--text-3); margin-bottom: 6px; }
.log-diff pre {
  background: var(--surface-3); border: 1px solid var(--line); border-radius: 8px;
  padding: 10px; font-size: 12px; white-space: pre-wrap; word-break: break-all;
  max-height: 320px; overflow: auto; color: var(--text-2); margin: 0;
}
@media (max-width: 900px) { .log-diff { grid-template-columns: 1fr; } }
</style>

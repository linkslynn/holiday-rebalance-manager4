<script setup>
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { api } from '../api'
import Icon from './Icon.vue'

/** 「待审中」内嵌区块：员工在途补录/疑问，一眼看到进度，不必翻到我的申请 */
const router = useRouter()
const data = ref({ appeals: [], disputes: [], total: 0 })
const loading = ref(true)

function payloadOf(a) {
  try { return typeof a.payload === 'string' ? JSON.parse(a.payload) : (a.payload || {}) } catch (e) { return {} }
}
function kindLabel(a) { return a.kind === 'OT' ? '加班补录' : '调休补录' }
function when(a) {
  const p = payloadOf(a)
  return p.date || (a.createdAt || '').slice(0, 10)
}

onMounted(async () => {
  try { data.value = await api.get('/me/pending') } catch (e) { /* 静默 */ }
  finally { loading.value = false }
})
</script>

<template>
  <div v-if="!loading && data.total" class="card pending-card">
    <div class="card-head" style="padding-bottom:0">
      <div class="card-title">
        待审中
        <span class="tag tag-warn" style="margin-left:6px">{{ data.total }} 条</span>
        <span class="card-sub sm muted" style="font-weight:400;margin-left:8px">等待管理员核对，结果会通知你</span>
      </div>
      <button class="btn-reset sm" @click="router.push('/my-applications')">
        查看全部<Icon name="chevron-right" :size="14" />
      </button>
    </div>
    <div class="card-body" style="padding-top:10px">
      <div v-for="a in data.appeals.slice(0, 4)" :key="'a' + a.id" class="pending-row"
           @click="router.push('/my-applications')">
        <span class="tag tag-neutral">{{ kindLabel(a) }}</span>
        <span class="sm">{{ when(a) }}</span>
        <span class="sm muted ellipsis">提交于 {{ (a.createdAt || '').slice(5, 16) }}</span>
        <span class="tag tag-warn" style="margin-left:auto">待核对</span>
      </div>
      <div v-for="d in data.disputes.slice(0, 4)" :key="'d' + d.id" class="pending-row"
           @click="router.push('/my-applications')">
        <span class="tag tag-neutral">记录疑问</span>
        <span class="sm">{{ d.targetNo || d.targetType }}</span>
        <span class="sm muted ellipsis">{{ d.reasonType }}</span>
        <span class="tag tag-warn" style="margin-left:auto">待处理</span>
      </div>
    </div>
  </div>
</template>

<style>
.pending-card { margin-bottom: 16px; }
.pending-row {
  display: flex; align-items: center; gap: 10px;
  padding: 8px 4px; border-bottom: 1px dashed var(--line);
  cursor: pointer; min-width: 0;
}
.pending-row:last-child { border-bottom: 0; }
.pending-row:hover { background: var(--surface-3); border-radius: 6px; }
</style>

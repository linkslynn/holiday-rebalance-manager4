<script setup>
import { onMounted, ref } from 'vue'
import Icon from './Icon.vue'
import { api } from '../api'
import { fmt, toast } from '../store'

/** 调休余额排名：按余额降序，默认展示前 N，可展开全部。 */
const props = defineProps({
  limit: { type: Number, default: 8 },
  showAll: { type: Boolean, default: false }
})

const list = ref([])
const loading = ref(false)
const expanded = ref(props.showAll)

async function load() {
  loading.value = true
  try {
    const r = await api.get('/balance/staff')
    const rows = Array.isArray(r) ? r : (r?.rows || [])
    list.value = rows.slice().sort((a, b) => Number(b.balance) - Number(a.balance))
  } catch (e) {
    toast(e.message || '无权查看全员余额', 'danger')
  } finally {
    loading.value = false
  }
}
onMounted(load)

function rows() {
  return expanded.value ? list.value : list.value.slice(0, props.limit)
}
function pct(v) {
  const total = list.value.reduce((s, x) => s + Math.max(0, Number(x.earned) || 0), 0)
  return total > 0 ? ((Number(v) / total) * 100).toFixed(1) + '%' : '—'
}
</script>

<template>
  <div class="br">
    <div class="br-head">
      <div class="card-title">调休余额排名</div>
      <button v-if="list.length > limit" class="br-toggle" @click="expanded = !expanded">
        {{ expanded ? '收起' : `展开全部（${list.length}）` }}
        <Icon :name="expanded ? 'undo' : 'arrow'" :size="14" />
      </button>
    </div>
    <div v-if="loading" class="empty" style="padding:24px"><div class="t1">加载中…</div></div>
    <table v-else class="table table-center compact br-table">
      <thead><tr><th>姓名</th><th>岗位</th><th>余额</th><th>占累计折算</th></tr></thead>
      <tbody>
        <tr v-for="s in rows()" :key="s.id">
          <td><b>{{ s.name }}</b></td>
          <td class="sm muted">{{ s.position || '—' }}</td>
          <td class="num"><b :class="Number(s.balance) > 0 ? 'num-pos' : 'num-neg'">{{ fmt(s.balance) }} h</b></td>
          <td class="num sm">{{ pct(s.balance) }}</td>
        </tr>
        <tr v-if="!list.length"><td colspan="4" class="muted">暂无数据</td></tr>
      </tbody>
    </table>
  </div>
</template>

<style scoped>
.br-head { display: flex; align-items: center; justify-content: space-between; margin-bottom: 6px; }
.br-toggle {
  display: inline-flex; align-items: center; gap: 4px;
  border: none; background: transparent; color: var(--text-2);
  font-size: var(--fs-xs); cursor: pointer;
}
.br-toggle:hover { color: var(--text); }
.br-table th, .br-table td { padding: 7px 12px; }
</style>

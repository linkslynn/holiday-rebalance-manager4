<script setup>
import { onMounted, ref } from 'vue'
import PageHead from '../components/PageHead.vue'
import InfoTooltip from '../components/InfoTooltip.vue'
import Pager from '../components/Pager.vue'
import Icon from '../components/Icon.vue'
import { api } from '../api'

const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(20)
const f = ref({ keyword: '', event: '', from: '', to: '' })
const loading = ref(false)

const EVENT_LABEL = { LOGIN: '登录', LOGOUT: '登出', LOGIN_FAIL: '登录失败', CHANGE_PWD: '修改密码', LOCK: '锁定' }

async function load() {
  loading.value = true
  try {
    const d = await api.get('/logs/system', { ...f.value, page: page.value, size: size.value })
    rows.value = d.rows
    total.value = d.total
  } finally { loading.value = false }
}
onMounted(load)

function reset() { f.value = { keyword: '', event: '', from: '', to: '' }; page.value = 1; load() }
function changePage(p) { page.value = p; load() }
function changeSize(s) { size.value = s; page.value = 1; load() }
</script>

<template>
  <div>
    <PageHead title="系统日志">
      <template #title-extra><InfoTooltip content="会话事件：谁进来了、谁走了、谁登录失败。与「审计日志」是同一批留痕的两个视角。" :max-width="320" /></template>
    </PageHead>
    <div class="card">
      <div class="card-body tight">
        <div class="filter-row">
          <div class="search-box" style="position:relative">
            <Icon name="search" :size="16" />
            <input v-model="f.keyword" class="input" placeholder="账号 / 姓名 / IP" style="width:190px" @keyup.enter="page = 1; load()" />
          </div>
          <select v-model="f.event" class="select" style="width:150px" @change="page = 1; load()">
            <option value="">全部事件</option>
            <option v-for="(v, k) in EVENT_LABEL" :key="k" :value="k">{{ v }}</option>
          </select>
          <input v-model="f.from" class="input" type="date" style="width:148px" @change="page = 1; load()" />
          <span class="range-dash">至</span>
          <input v-model="f.to" class="input" type="date" style="width:148px" @change="page = 1; load()" />
          <button class="btn-reset" @click="reset"><Icon name="refresh" :size="14" />重置</button>
        </div>
      </div>
      <div class="table-wrap" style="border:none;border-radius:0">
        <table class="table table-center">
          <thead><tr><th>时间</th><th>账号</th><th>姓名</th><th>事件</th><th>结果</th><th>IP</th></tr></thead>
          <tbody>
            <tr v-for="r in rows" :key="r.id">
              <td class="sm">{{ r.createdAt }}</td>
              <td class="mono">{{ r.username || '—' }}</td>
              <td><b>{{ r.name || '—' }}</b></td>
              <td><span class="tag" :class="r.event === 'LOGIN_FAIL' ? 'tag-danger' : r.event === 'LOGOUT' ? 'tag-neutral' : 'tag-info'">
                {{ EVENT_LABEL[r.event] || r.event }}</span></td>
              <td class="sm" :class="r.result === '成功' ? 'num-pos' : 'num-neg'">{{ r.result }}</td>
              <td class="sm muted">{{ r.ip || '—' }}</td>
            </tr>
            <tr v-if="!rows.length && !loading"><td colspan="6"><div class="empty" style="padding:28px 0"><div class="t1">没有匹配的记录</div></div></td></tr>
          </tbody>
        </table>
      </div>
      <Pager :total="total" :page="page" :size="size" @update:page="changePage" @update:size="changeSize" />
    </div>
  </div>
</template>

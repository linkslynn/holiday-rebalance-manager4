<script setup>
import { onMounted, ref } from 'vue'
import PageHead from '../components/PageHead.vue'
import Pager from '../components/Pager.vue'
import Icon from '../components/Icon.vue'
import DisputeModal from '../components/DisputeModal.vue'
import { api } from '../api'
import { fmt, toast, DAY_LABEL } from '../store'

const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(20)
const sum = ref(0)
const f = ref({ keyword: '', dateFrom: '', dateTo: '' })
const dispute = ref(null)
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    const d = await api.get('/overtime', { ...f.value, page: page.value, size: size.value })
    rows.value = d.rows
    total.value = d.total
    sum.value = d.rows.reduce((a, r) => a + Number(r.convertedHours || 0), 0)
  } finally {
    loading.value = false
  }
}
onMounted(load)

function reset() { f.value = { keyword: '', dateFrom: '', dateTo: '' }; page.value = 1; load() }
function changePage(p) { page.value = p; load() }
function changeSize(s) { size.value = s; page.value = 1; load() }

function openDispute(r) {
  dispute.value = {
    type: 'OT', id: r.id, no: r.bizNo, date: r.overtimeDate,
    start: (r.startTime || '').slice(0, 5), end: (r.endTime || '').slice(0, 5),
    clock: (r.clockTime || '').slice(0, 5), dayType: r.dayType,
    converted: fmt(r.convertedHours), hours: 0
  }
}

function timeText(r) {
  if (r.mode === 'MANUAL') return '手工填报'
  const s = (r.startTime || '').slice(0, 5)
  const e = (r.endTime || '').slice(0, 5)
  return `${s}-${r.crossDay ? '次日 ' : ''}${e}`
}
</script>

<template>
  <div>
    <PageHead title="我的加班" desc="只展示你本人的正常记录；作废记录不在此显示。对某条有疑问，点击举手提交给管理员核对。">
      <template #actions>
        <button class="btn" @click="$router.push('/appeal-overtime')">补录加班</button>
      </template>
    </PageHead>

    <div class="card">
      <div class="card-body tight">
        <div class="filter-row">
          <div class="search-box" style="position:relative">
            <Icon name="search" :size="16" />
            <input v-model="f.keyword" class="input" placeholder="搜索备注" style="width:200px"
                   @keyup.enter="page = 1; load()" />
          </div>
          <input v-model="f.dateFrom" class="input" type="date" style="width:150px" @change="page = 1; load()" />
          <span class="range-dash">至</span>
          <input v-model="f.dateTo" class="input" type="date" style="width:150px" @change="page = 1; load()" />
          <button class="btn-reset" @click="reset"><Icon name="refresh" :size="14" />重置</button>
          <div style="margin-left:auto" class="sm muted">
            共 {{ total }} 条 · 本页折算合计 <b class="num-pos">{{ fmt(sum) }}</b> h
          </div>
        </div>
      </div>

      <div class="table-wrap" style="border:none;border-radius:0">
        <table class="table table-center">
          <thead>
            <tr>
              <th>加班日期</th><th>日类型</th><th>加班时段</th><th>打卡时间</th>
              <th>加班时长</th><th>折算系数</th><th>折算时长</th><th>备注</th><th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="r in rows" :key="r.id" :class="{ 'row-void': r.status === 'VOID' }">
              <td><b>{{ r.overtimeDate }}</b></td>
              <td><span class="tag tag-neutral">{{ DAY_LABEL[r.dayType] || r.dayType }}</span></td>
              <td class="sm">{{ timeText(r) }}</td>
              <td class="sm muted">{{ r.clockTime ? r.clockTime.slice(0, 5) : '—' }}</td>
              <td class="num">{{ fmt(r.rawHours) }}</td>
              <td class="num">{{ r.ratio === null ? '—' : r.ratio }}</td>
              <td class="num"><b class="num-pos">{{ fmt(r.convertedHours) }}</b></td>
              <td class="sm muted" style="max-width:220px">{{ r.remark || '—' }}</td>
              <td>
                <button v-if="r.status === 'NORMAL'" class="ibtn" title="对这条记录有疑问（举手）" @click="openDispute(r)">
                  <Icon name="hand" :size="16" />
                </button>
                <span v-else class="tag tag-neutral">已作废</span>
              </td>
            </tr>
            <tr v-if="!rows.length && !loading">
              <td colspan="9"><div class="empty" style="padding:32px 0">
                <div class="t1">当前区间没有加班记录</div>
                <div class="t2">如果确实加过班却没记录，可以点右上角「补录加班」</div>
              </div></td>
            </tr>
          </tbody>
        </table>
      </div>
      <Pager :total="total" :page="page" :size="size" @update:page="changePage" @update:size="changeSize" />
    </div>

    <DisputeModal v-if="dispute" :target="dispute" @close="dispute = null" @done="load" />
  </div>
</template>

<style>
tr.row-void td { text-decoration: line-through; color: var(--text-3); }
tr.row-void td .tag { text-decoration: none; }
</style>

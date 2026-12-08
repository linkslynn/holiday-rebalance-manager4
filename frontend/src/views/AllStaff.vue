<script setup>
import { computed, onMounted, ref } from 'vue'
import PageHead from '../components/PageHead.vue'
import InfoTooltip from '../components/InfoTooltip.vue'
import Icon from '../components/Icon.vue'
import DateRangePicker from '../components/DateRangePicker.vue'
import { api } from '../api'
import { state, fmt } from '../store'

const rows = ref([])
const loading = ref(true)
const totalBalance = ref(0)

const kw = ref('')
const dept = ref('')
const position = ref('')
const from = ref('')
const to = ref('')

const showDept = ref(localStorage.getItem('tx4.col.dept.v2') === '1')
function toggleDept() {
  showDept.value = !showDept.value
  localStorage.setItem('tx4.col.dept.v2', showDept.value ? '1' : '0')
}

/** 多字段排序：[{field,dir}]，Shift+点击列头可追加次要排序 */
const sorts = ref([])

function sortOf(field) {
  const i = sorts.value.findIndex(s => s.field === field)
  return i < 0 ? null : { idx: i + 1, dir: sorts.value[i].dir }
}
function toggleSort(field, e) {
  const cur = sorts.value.find(s => s.field === field)
  if (e && e.shiftKey) {
    if (!cur) sorts.value = [...sorts.value, { field, dir: 'desc' }]
    else if (cur.dir === 'desc') sorts.value = sorts.value.map(s => s.field === field ? { ...s, dir: 'asc' } : s)
    else sorts.value = sorts.value.filter(s => s.field !== field)
  } else {
    if (cur && sorts.value.length === 1) {
      sorts.value = cur.dir === 'desc' ? [{ field, dir: 'asc' }] : []
    } else {
      sorts.value = [{ field, dir: 'desc' }]
    }
  }
  load()
}

const COLUMNS = [
  { key: 'name', label: '员工', sortable: true },
  { key: 'department', label: '部门', sortable: false },
  { key: 'position', label: '岗位', sortable: false },
  { key: 'rawHours', label: '加班时长(h)', sortable: true },
  { key: 'earned', label: '累计折算(h)', sortable: true },
  { key: 'used', label: '已使用(h)', sortable: true },
  { key: 'balance', label: '可用余额(h)', sortable: true }
]

const sortParam = computed(() => sorts.value.map(s => `${s.field}:${s.dir}`).join(','))
const hasFilter = computed(() => !!(kw.value || dept.value || position.value || from.value || to.value))

async function load() {
  loading.value = true
  try {
    const d = await api.get('/balance/staff', {
      dept: dept.value || undefined,
      position: position.value || undefined,
      kw: kw.value || undefined,
      from: from.value || undefined,
      to: to.value || undefined,
      sort: sortParam.value || undefined
    })
    rows.value = d.rows || []
    totalBalance.value = d.totalBalance || 0
  } finally {
    loading.value = false
  }
}
onMounted(load)

function reset() {
  kw.value = ''; dept.value = ''; position.value = ''; from.value = ''; to.value = ''
  sorts.value = []
  load()
}
function pct(v) {
  return totalBalance.value ? ((Number(v) / totalBalance.value) * 100).toFixed(1) : '0.0'
}
function sortIcon(field) {
  const s = sortOf(field)
  if (!s) return '↕'
  return s.dir === 'desc' ? '↓' : '↑'
}
</script>

<template>
  <div>
    <PageHead title="调休总览">
      <template #title-extra>
        <InfoTooltip content="全员余额总览；离职员工余额已冻结，不参与这里的合计与排名。" :max-width="360" />
      </template>
      <template #actions>
        <button class="btn" @click="$router.push('/stats')">看统计图</button>
      </template>
    </PageHead>

    <div class="card">
      <div class="card-body tight">
        <div class="filter-row" style="flex-wrap:wrap;gap:10px">
          <div class="search-box" style="position:relative">
            <Icon name="search" :size="16" />
            <input v-model="kw" class="input" placeholder="按姓名模糊搜索" style="width:190px"
                   @keyup.enter="load" />
          </div>
          <select v-model="dept" class="select" style="width:150px" @change="load">
            <option value="">全部部门</option>
            <option v-for="d in state.meta.departments" :key="d" :value="d">{{ d }}</option>
          </select>
          <select v-model="position" class="select" style="width:170px" @change="load">
            <option value="">全部岗位</option>
            <option v-for="p in state.meta.positions" :key="p" :value="p">{{ p }}</option>
          </select>
          <DateRangePicker v-model:start="from" v-model:end="to" width="260px" @change="load" />
          <button class="btn btn-primary" @click="load">查询</button>
          <button class="btn" @click="reset"><Icon name="refresh" :size="14" />重置</button>
          <span class="sm muted" style="margin-left:auto">
            共 {{ rows.length }} 人{{ hasFilter ? '（已筛选）' : '' }}
          </span>
        </div>
      </div>

      <div class="table-wrap" style="border:none;border-radius:0">
        <table class="table table-center keep-cols" :class="{ 'hide-dept': !showDept }">
          <thead>
            <tr>
              <th v-for="c in COLUMNS" :key="c.key" :class="{ sortable: c.sortable }"
                  @click="c.sortable && toggleSort(c.key, $event)">
                <template v-if="c.key === 'name'">
                  员工
                  <i class="sort-ind" :class="{ on: sortOf('name') }">{{ sortIcon('name') }}</i>
                  <button type="button" class="dept-toggle" :class="{ on: showDept }"
                          :title="showDept ? '隐藏部门列' : '显示部门列'" @click.stop="toggleDept">
                    <svg width="13" height="11" viewBox="0 0 13 11" aria-hidden="true">
                      <path d="M5.2 1.2L1.4 5.5l3.8 4.3z" fill="currentColor"/>
                      <path d="M7.8 1.2l3.8 4.3-3.8 4.3z" fill="currentColor"/>
                    </svg>
                  </button>
                </template>
                <template v-else>
                  {{ c.label }}
                  <i v-if="c.sortable" class="sort-ind" :class="{ on: sortOf(c.key) }">{{ sortIcon(c.key) }}</i>
                </template>
                <span v-if="c.sortable && sortOf(c.key) && sorts.length > 1" class="sort-no">{{ sortOf(c.key).idx }}</span>
              </th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="r in rows" :key="r.id">
              <td><b>{{ r.name }}</b></td>
              <td class="sm">{{ r.department || '—' }}</td>
              <td class="sm muted">{{ r.position || '—' }}</td>
              <td class="num">{{ fmt(r.rawHours) }}</td>
              <td class="num">{{ fmt(r.earned) }}</td>
              <td class="num">{{ fmt(r.used) }}</td>
              <td class="num"><b :class="Number(r.balance) > 0 ? 'num-pos' : 'num-neg'">{{ fmt(r.balance) }}</b></td>
            </tr>
            <tr v-if="!rows.length && !loading">
              <td colspan="7" class="muted">没有符合条件的记录</td>
            </tr>
          </tbody>
        </table>
      </div>

      <div class="flex" style="justify-content:space-between;padding:10px 16px">
        <span class="sm muted">排序：点击列头切换，按住 Shift 点击可叠加多列排序</span>
        <span class="sm muted">全员可用余额合计 <b class="num-pos">{{ fmt(totalBalance) }}</b> h</span>
      </div>
    </div>
  </div>
</template>

<style scoped>
.sort-no {
  display: inline-flex; align-items: center; justify-content: center;
  width: 14px; height: 14px; margin-left: 2px; border-radius: 50%;
  background: var(--accent); color: var(--accent-ink); font-size: 9px; font-weight: 700;
}
</style>

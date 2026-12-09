<script setup>
import { onMounted, ref } from 'vue'
import PageHead from '../components/PageHead.vue'
import InfoTooltip from '../components/InfoTooltip.vue'
import Pager from '../components/Pager.vue'
import Modal from '../components/Modal.vue'
import Icon from '../components/Icon.vue'
import { api } from '../api'
import { toast, state } from '../store'

const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(20)
const f = ref({ keyword: '', dept: '', position: '', status: 'ACTIVE' })
const loading = ref(false)

const formOpen = ref(false)
const editId = ref(null)
const form = ref({})
const busy = ref(false)
const pwdTarget = ref(null)
const newPwd = ref('')

async function load() {
  loading.value = true
  try {
    const params = { ...f.value, page: page.value, size: size.value }
    if (params.status === 'ALL') delete params.status
    const d = await api.get('/users', params)
    rows.value = d.rows
    total.value = d.total
  } finally { loading.value = false }
}
onMounted(load)

function reset() { f.value = { keyword: '', dept: '', position: '', status: 'ACTIVE' }; page.value = 1; load() }
function changePage(p) { page.value = p; load() }
function changeSize(s) { size.value = s; page.value = 1; load() }

function openCreate() {
  editId.value = null
  form.value = { username: '', name: '', email: '', phone: '', department: '', position: '', role: 'EMPLOYEE', password: '' }
  formOpen.value = true
}

function openEdit(r) {
  editId.value = r.id
  form.value = { username: r.username, name: r.name, email: r.email, phone: r.phone,
    department: r.department, position: r.position, role: (r.roles || [])[0] || 'EMPLOYEE' }
  formOpen.value = true
}

async function save() {
  busy.value = true
  try {
    if (editId.value) await api.put('/users/' + editId.value, form.value)
    else {
      const d = await api.post('/users', form.value)
      toast('已创建，初始密码：' + (d.initialPassword || '（见表单）'), 'ok', 6000)
    }
    formOpen.value = false
    load()
  } catch (e) { toast(e.message, 'danger') } finally { busy.value = false }
}

async function setStatus(r, status) {
  const label = status === 'ACTIVE' ? '解禁' : status === 'DISABLED' ? '禁用' : '办理离职'
  if (!confirm(`确定要${label}「${r.name}」吗？`)) return
  try {
    await api.post(`/users/${r.id}/status`, { status, reason: label })
    toast('已' + label)
    load()
  } catch (e) { toast(e.message, 'danger') }
}

async function resetPwd() {
  try {
    await api.post(`/users/${pwdTarget.value.id}/reset-password`, { password: newPwd.value })
    toast('密码已重置，该用户下次登录需先改密')
    pwdTarget.value = null; newPwd.value = ''
  } catch (e) { toast(e.message, 'danger') }
}
</script>

<template>
  <div>
    <PageHead title="用户管理">
      <template #title-extra><InfoTooltip content="管理员账号不出现在列表里；其他人不允许变更为录入员或管理员，角色须与创建时一致。" :max-width="320" /></template>
      <template #actions>
        <button class="btn btn-primary" @click="openCreate"><Icon name="plus" :size="16" />新建用户</button>
      </template>
    </PageHead>

    <div class="card">
      <div class="card-body tight">
        <div class="filter-row">
          <div class="search-box">
            <button type="button" class="search-go" aria-label="搜索" @click="page = 1; load()"><Icon name="search" :size="16" /></button>
            <input v-model="f.keyword" class="input" placeholder="姓名 / 账号 / 邮箱"
                   @keyup.enter="page = 1; load()" />
          </div>
          <select v-model="f.dept" class="select w-md" @change="page = 1; load()">
            <option value="">全部部门</option>
            <option v-for="d in state.meta.departments" :key="d" :value="d">{{ d }}</option>
          </select>
          <select v-model="f.position" class="select w-md" @change="page = 1; load()">
            <option value="">全部岗位</option>
            <option v-for="p in state.meta.positions" :key="p" :value="p">{{ p }}</option>
          </select>
          <select v-model="f.status" class="select w-sm" @change="page = 1; load()">
            <option value="ALL">全部状态</option>
            <option value="ACTIVE">启用</option>
            <option value="DISABLED">禁用</option>
            <option value="RESIGNED">离职</option>
          </select>
          <button class="btn-reset" @click="reset"><Icon name="refresh" :size="14" />重置</button>
        </div>
      </div>

      <div class="table-wrap" style="border:none;border-radius:0">
        <table class="table table-center">
          <thead><tr><th>姓名</th><th>账号</th><th>角色</th><th>部门</th><th>岗位</th><th>邮箱</th><th>状态</th><th>操作</th></tr></thead>
          <tbody>
            <tr v-for="r in rows" :key="r.id" :class="{ 'row-void': r.status === 'RESIGNED' }">
              <td><b>{{ r.name }}</b></td>
              <td class="mono">{{ r.username }}</td>
              <td><span class="tag tag-neutral">{{ (r.roles||[]).includes('CLERK') ? '录入员' : '普通员工' }}</span></td>
              <td class="sm muted">{{ r.department }}</td>
              <td class="sm muted">{{ r.position }}</td>
              <td class="sm muted">{{ r.email || '—' }}</td>
              <td>
                <span class="tag" :class="r.status === 'ACTIVE' ? 'tag-ok' : r.status === 'DISABLED' ? 'tag-warn' : 'tag-neutral'">
                  {{ r.status === 'ACTIVE' ? '启用' : r.status === 'DISABLED' ? '禁用' : '离职' }}
                </span>
              </td>
              <td>
                <div class="row-actions">
                  <button class="ibtn" title="编辑" @click="openEdit(r)"><Icon name="edit" :size="15" /></button>
                  <button class="ibtn" title="重置密码" @click="pwdTarget = r"><Icon name="padlock" :size="15" /></button>
                  <button v-if="r.status === 'ACTIVE'" class="ibtn danger" title="禁用" @click="setStatus(r, 'DISABLED')">
                    <Icon name="userBan" :size="16" />
                  </button>
                  <button v-else-if="r.status === 'DISABLED'" class="ibtn" title="解禁" @click="setStatus(r, 'ACTIVE')">
                    <Icon name="userCheck" :size="16" />
                  </button>
                  <button v-if="r.status !== 'RESIGNED'" class="ibtn danger" title="办理离职" @click="setStatus(r, 'RESIGNED')">
                    <Icon name="resign" :size="16" />
                  </button>
                </div>
              </td>
            </tr>
            <tr v-if="!rows.length && !loading"><td colspan="8"><div class="empty" style="padding:28px 0"><div class="t1">没有匹配的用户</div></div></td></tr>
          </tbody>
        </table>
      </div>
      <Pager :total="total" :page="page" :size="size" @update:page="changePage" @update:size="changeSize" />
    </div>

    <Modal v-if="formOpen" :title="editId ? '编辑用户' : '新建用户'" width="wide" @close="formOpen = false"
           @ok="save" :ok-loading="busy" :ok-text="editId ? '保存' : '创建'">
      <div class="form-row">
        <div class="form-item">
          <label class="form-label"><span class="req">*</span>账号</label>
          <input v-model="form.username" class="input" placeholder="登录账号：字母/数字/下划线，3-32 位" maxlength="32" />
            <div v-if="editId" class="form-tip">修改账号后该用户需用新账号登录，当前会话会失效</div>
        </div>
        <div class="form-item">
          <label class="form-label"><span class="req">*</span>姓名</label>
          <input v-model="form.name" class="input" />
        </div>
      </div>
      <div class="form-row">
        <div class="form-item">
          <label class="form-label">部门</label>
          <input v-model="form.department" class="input" list="dept-list" />
          <datalist id="dept-list"><option v-for="d in state.meta.departments" :key="d" :value="d" /></datalist>
        </div>
        <div class="form-item">
          <label class="form-label">岗位</label>
          <input v-model="form.position" class="input" list="pos-list" />
          <datalist id="pos-list"><option v-for="p in state.meta.positions" :key="p" :value="p" /></datalist>
        </div>
      </div>
      <div class="form-row">
        <div class="form-item">
          <label class="form-label">邮箱</label>
          <input v-model="form.email" class="input" placeholder="name@company.com" />
        </div>
        <div class="form-item">
          <label class="form-label">手机号</label>
          <input v-model="form.phone" class="input" />
        </div>
      </div>
      <div class="form-row">
        <div class="form-item">
          <label class="form-label">角色</label>
          <select v-model="form.role" class="select" :disabled="!!editId">
            <option value="EMPLOYEE">普通员工</option>
            <option value="CLERK">录入员</option>
          </select>
          <div v-if="editId" class="form-tip">角色不可变更（需求：其他人不允许变更为录入员或管理员）</div>
        </div>
        <div v-if="!editId" class="form-item">
          <label class="form-label">初始密码</label>
          <input v-model="form.password" class="input" placeholder="留空则系统随机生成，首登需改密" />
        </div>
      </div>
    </Modal>

    <Modal v-if="pwdTarget" title="重置密码" width="wide" @close="pwdTarget = null" @ok="resetPwd" ok-text="确认重置">
      <p class="sm muted">为「{{ pwdTarget.name }}」设置新密码，重置后该用户下次登录必须先修改密码。至少 8 位且含字母与数字。</p>
      <div class="form-item">
        <label class="form-label"><span class="req">*</span>新密码</label>
        <input v-model="newPwd" class="input" placeholder="例如 Tiaoxiu@2026" />
      </div>
    </Modal>
  </div>
</template>

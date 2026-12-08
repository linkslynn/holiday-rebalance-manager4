<script setup>
import { computed, onMounted, ref } from 'vue'
import PageHead from '../components/PageHead.vue'
import InfoTooltip from '../components/InfoTooltip.vue'
import Icon from '../components/Icon.vue'
import Modal from '../components/Modal.vue'
import { api } from '../api'
import { toast } from '../store'

/* ---------------- 角色 ---------------- */
const roles = ref([])
const curRole = ref(null)
const roleKw = ref('')

const filteredRoles = computed(() => {
  const k = roleKw.value.trim().toLowerCase()
  return k ? roles.value.filter(r => (r.name || '').toLowerCase().includes(k)) : roles.value
})

async function loadRoles(keepId) {
  roles.value = await api.get('/roles')
  const id = keepId || curRole.value?.id || roles.value[0]?.id
  const r = roles.value.find(x => x.id === id) || roles.value[0] || null
  curRole.value = r
  if (r) await loadDetail(r.id)
}

/* ---------------- 用户 ---------------- */
const users = ref([])
const userTotal = ref(0)
const userKw = ref('')

async function loadUsers() {
  if (!curRole.value) return
  const d = await api.get(`/roles/${curRole.value.id}/users`, { keyword: userKw.value || undefined, size: 200 })
  users.value = d.rows
  userTotal.value = d.total
}

/* ---------------- 权限 ---------------- */
const tree = ref([])
const grantedIds = ref(new Set())

const grantedTree = computed(() => tree.value
  .map(m => ({ ...m, children: (m.children || []).filter(c => grantedIds.value.has(c.id)) }))
  .filter(m => grantedIds.value.has(m.id) || m.children.length))

async function loadPerms() {
  if (!curRole.value) return
  const [t, rs] = await Promise.all([
    api.get('/permissions/tree'),
    api.get(`/roles/${curRole.value.id}/resources`)
  ])
  tree.value = t
  grantedIds.value = new Set(rs
    .filter(x => x.canView || x.canCreate || x.canUpdate || x.canDelete || x.canExport)
    .map(x => x.resourceId))
}

async function loadDetail(id) {
  await Promise.all([loadUsers(), loadPerms()])
}

async function selectRole(r) {
  curRole.value = r
  userKw.value = ''
  await loadDetail(r.id)
}

/* ---------------- 新增 / 编辑角色 ---------------- */
const roleModal = ref(false)
const roleForm = ref({ id: null, name: '', description: '' })

function openCreateRole() {
  roleForm.value = { id: null, name: '', description: '' }
  roleModal.value = true
}
function openEditRole(r) {
  roleForm.value = { id: r.id, name: r.name, description: r.description || '' }
  roleModal.value = true
}
async function submitRole() {
  try {
    if (!roleForm.value.name.trim()) { toast('请填写角色名称', 'warn'); return }
    if (roleForm.value.id) {
      await api.put(`/roles/${roleForm.value.id}`, { name: roleForm.value.name, description: roleForm.value.description })
      toast('角色已更新')
      roleModal.value = false
      await loadRoles(roleForm.value.id)
    } else {
      const r = await api.post('/roles', { name: roleForm.value.name, description: roleForm.value.description })
      toast('角色已创建')
      roleModal.value = false
      await loadRoles(r.id)
    }
  } catch (e) { toast(e.message, 'danger') }
}

async function removeRole(r) {
  if (!confirm(`确定删除角色「${r.name}」？`)) return
  try { await api.del(`/roles/${r.id}`); toast('角色已删除'); await loadRoles() }
  catch (e) { toast(e.message, 'danger') }
}

/* ---------------- 分配用户 ---------------- */
const assignOpen = ref(false)
const candidates = ref([])
const picked = ref([])
const origIds = ref(new Set())
const candKw = ref('')
const leftSel = ref([])     // 左侧勾选
const rightSel = ref([])    // 右侧勾选
const batchDept = ref('')
const batchPos = ref('')

async function openAssign() {
  if (!curRole.value) return
  assignOpen.value = true
  candKw.value = ''
  leftSel.value = []
  rightSel.value = []
  batchDept.value = ''
  batchPos.value = ''
  const [all, cur] = await Promise.all([
    api.get(`/roles/${curRole.value.id}/candidates`),
    api.get(`/roles/${curRole.value.id}/users`, { size: 500 })
  ])
  candidates.value = all
  picked.value = cur.rows
  origIds.value = new Set(cur.rows.map(u => u.id))
}

const leftList = computed(() => {
  const k = candKw.value.trim().toLowerCase()
  return candidates.value
    .filter(c => !picked.value.some(p => p.id === c.id))
    .filter(c => !k || (c.name || '').toLowerCase().includes(k) || (c.username || '').toLowerCase().includes(k))
})

const deptOptions = computed(() => [...new Set(candidates.value.map(c => c.department).filter(Boolean))].sort())
const posOptions = computed(() => [...new Set(candidates.value.map(c => c.position).filter(Boolean))].sort())

function toggle(list, id) {
  const i = list.indexOf(id)
  i >= 0 ? list.splice(i, 1) : list.push(id)
}

/** 单击行：立即穿梭（不勾选也能快速单人操作） */
function moveRightOne(u) {
  picked.value.push(u)
  leftSel.value = leftSel.value.filter(id => id !== u.id)
}
function moveLeftOne(u) {
  picked.value = picked.value.filter(x => x.id !== u.id)
  rightSel.value = rightSel.value.filter(id => id !== u.id)
}

function toRight() {
  if (!leftSel.value.length) { toast('请先勾选要加入的用户', 'warn'); return }
  const ids = new Set(leftSel.value)
  leftList.value.filter(u => ids.has(u.id)).forEach(u => picked.value.push(u))
  leftSel.value = []
}
function toLeft() {
  if (!rightSel.value.length) { toast('请先勾选要移出的用户', 'warn'); return }
  const ids = new Set(rightSel.value)
  picked.value = picked.value.filter(u => !ids.has(u.id))
  rightSel.value = []
}

/** 按部门/岗位一键加入（只加尚未在角色里的） */
function batchAdd() {
  if (!batchDept.value && !batchPos.value) { toast('请先选择部门或岗位', 'warn'); return }
  const hit = candidates.value.filter(c =>
    !picked.value.some(p => p.id === c.id) &&
    (!batchDept.value || c.department === batchDept.value) &&
    (!batchPos.value || c.position === batchPos.value))
  if (!hit.length) { toast('没有符合条件的可分配用户', 'warn'); return }
  hit.forEach(u => picked.value.push(u))
  toast(`已加入 ${hit.length} 人`)
}

async function submitAssign() {
  if (!curRole.value) return
  const nowIds = new Set(picked.value.map(u => u.id))
  const toAdd = picked.value.filter(u => !origIds.value.has(u.id)).map(u => u.id)
  const toRemove = [...origIds.value].filter(id => !nowIds.has(id))
  try {
    if (toAdd.length) await api.post(`/roles/${curRole.value.id}/users`, { userIds: toAdd })
    for (const uid of toRemove) await api.del(`/roles/${curRole.value.id}/users/${uid}`)
    toast(`已更新成员：新增 ${toAdd.length} 人，移出 ${toRemove.length} 人`)
    assignOpen.value = false
    await loadRoles(curRole.value.id)
  } catch (e) { toast(e.message, 'danger') }
}

async function removeUser(u) {
  if (!confirm(`将「${u.name}」从角色「${curRole.value.name}」移出？`)) return
  try { await api.del(`/roles/${curRole.value.id}/users/${u.id}`); toast('已移出'); await loadRoles(curRole.value.id) }
  catch (e) { toast(e.message, 'danger') }
}

/* ---------------- 分配权限 ---------------- */
const permOpen = ref(false)
const permChecked = ref(new Set())

async function openPerm() {
  if (!curRole.value) return
  await loadPerms()
  permChecked.value = new Set(grantedIds.value)
  permOpen.value = true
}

function togglePerm(id, on) {
  const s = new Set(permChecked.value)
  if (on) s.add(id); else s.delete(id)
  permChecked.value = s
}
function toggleMenu(m, on) {
  const s = new Set(permChecked.value)
  if (on) { s.add(m.id); (m.children || []).forEach(c => s.add(c.id)) }
  else { s.delete(m.id); (m.children || []).forEach(c => s.delete(c.id)) }
  permChecked.value = s
}
function menuState(m) {
  const kids = m.children || []
  const n = kids.filter(c => permChecked.value.has(c.id)).length
  if (!kids.length) return permChecked.value.has(m.id) ? 'on' : 'off'
  return n === 0 ? 'off' : n === kids.length ? 'on' : 'half'
}

async function submitPerm() {
  const items = [...permChecked.value].map(id => ({ resourceId: id, view: true }))
  try {
    await api.put(`/roles/${curRole.value.id}/resources`, { items })
    toast('权限已保存，前端入口与后端校验同时生效')
    permOpen.value = false
    await loadRoles(curRole.value.id)
  } catch (e) { toast(e.message, 'danger') }
}

async function removePerm(node) {
  const items = [...grantedIds.value].filter(id => id !== node.id).map(id => ({ resourceId: id, view: true }))
  try {
    await api.put(`/roles/${curRole.value.id}/resources`, { items })
    toast('已移除该权限')
    await loadRoles(curRole.value.id)
  } catch (e) { toast(e.message, 'danger') }
}

onMounted(async () => {
  await loadRoles()
})
</script>

<template>
  <div>
    <PageHead title="角色与权限">
      <template #title-extra><InfoTooltip content="左侧选角色，右侧看该角色的人员与权限；支持新增角色、分配人员、勾选权限。" :max-width="320" /></template>
      <template #actions>
        <button class="btn btn-primary" @click="openCreateRole"><Icon name="plus" :size="16" />新增角色</button>
      </template>
    </PageHead>

    <div class="rp">
      <div class="card rp-left">
        <div class="card-head"><div class="card-title">角色列表</div></div>
        <div class="card-body" style="padding-top:0">
          <input v-model="roleKw" class="input" placeholder="请输入角色名称" style="margin-bottom:10px" />
          <div class="role-list">
            <div v-for="r in filteredRoles" :key="r.id" class="role-item"
                 :class="{ active: curRole && curRole.id === r.id }" @click="selectRole(r)">
              <span class="role-name">{{ r.name }}</span>
              <span class="role-actions" @click.stop>
                <button class="mini" title="分配用户" @click="curRole = r; openAssign()"><Icon name="userGear" :size="15" /></button>
                <button class="mini" title="分配权限" @click="curRole = r; openPerm()"><Icon name="gear" :size="15" /></button>
                <button class="mini" title="编辑" @click="openEditRole(r)"><Icon name="edit" :size="14" /></button>
                <button class="mini danger" title="删除" :disabled="r.builtin === 1" @click="removeRole(r)"><Icon name="trash" :size="14" /></button>
              </span>
            </div>
            <div v-if="!filteredRoles.length" class="empty"><div class="t1">没有匹配的角色</div></div>
          </div>
        </div>
      </div>

      <div class="rp-right">
        <div class="card">
          <div class="card-head">
            <div class="card-title">用户列表 <span class="card-sub">{{ curRole?.name }} · 共 {{ userTotal }} 人</span></div>
            <div class="flex gap2">
              <input v-model="userKw" class="input" placeholder="请输入用户名" style="width:180px" @keyup.enter="loadUsers" />
              <button class="btn btn-sm" @click="loadUsers">查询</button>
              <button class="btn btn-sm btn-primary" @click="openAssign">分配用户</button>
            </div>
          </div>
          <div class="card-body" style="padding-top:0">
            <table class="table">
              <thead><tr><th style="width:70px">序号</th><th>用户名</th><th>员工姓名</th><th style="width:80px">操作</th></tr></thead>
              <tbody>
                <tr v-for="(u, i) in users" :key="u.id">
                  <td>{{ i + 1 }}</td>
                  <td class="mono">{{ u.username }}</td>
                  <td>{{ u.name }}</td>
                  <td><button class="mini danger" title="移出该角色" @click="removeUser(u)"><Icon name="trash" :size="14" /></button></td>
                </tr>
                <tr v-if="!users.length"><td colspan="4"><div class="empty"><div class="t1">该角色下暂无用户</div></div></td></tr>
              </tbody>
            </table>
          </div>
        </div>

        <div class="card" style="margin-top:14px">
          <div class="card-head">
            <div class="card-title">权限列表 <span class="card-sub">{{ curRole?.name }}</span></div>
            <button class="btn btn-sm btn-primary" @click="openPerm">分配权限</button>
          </div>
          <div class="card-body" style="padding-top:0">
            <table class="table">
              <thead><tr><th>菜单名称</th><th style="width:120px">类型</th><th style="width:80px">操作</th></tr></thead>
              <tbody>
                <template v-for="m in grantedTree" :key="m.id">
                  <tr class="perm-menu">
                    <td><b>{{ m.name }}</b></td>
                    <td class="sm muted">分组</td>
                    <td><button class="mini danger" title="移除该分组" @click="removePerm(m)"><Icon name="trash" :size="14" /></button></td>
                  </tr>
                  <tr v-for="c in m.children" :key="c.id">
                    <td style="padding-left:34px" class="sm">{{ c.name }}</td>
                    <td class="sm muted">操作</td>
                    <td><button class="mini danger" title="移除该权限" @click="removePerm(c)"><Icon name="trash" :size="14" /></button></td>
                  </tr>
                </template>
                <tr v-if="!grantedTree.length"><td colspan="3"><div class="empty"><div class="t1">该角色还没有任何权限</div></div></td></tr>
              </tbody>
            </table>
          </div>
        </div>
      </div>
    </div>

    <Modal v-if="roleModal" :title="roleForm.id ? '编辑角色' : '新增角色'" width="narrow" @close="roleModal = false">
      <div class="form-item">
        <label class="form-label"><span class="req">*</span>角色名称</label>
        <input v-model="roleForm.name" class="input" maxlength="30" placeholder="如：车间主任" />
      </div>
      <div class="form-item">
        <label class="form-label">备注</label>
        <input v-model="roleForm.description" class="input" maxlength="100" placeholder="选填" />
      </div>
      <template #footer>
        <button class="btn" @click="roleModal = false">取消</button>
        <button class="btn btn-primary" @click="submitRole">确定</button>
      </template>
    </Modal>

    <Modal v-if="assignOpen" title="分配用户" width="wide" @close="assignOpen = false">
      <div class="batch-bar">
        <select v-model="batchDept" class="select" style="width:170px">
          <option value="">全部部门</option>
          <option v-for="d in deptOptions" :key="d" :value="d">{{ d }}</option>
        </select>
        <select v-model="batchPos" class="select" style="width:170px">
          <option value="">全部岗位</option>
          <option v-for="p in posOptions" :key="p" :value="p">{{ p }}</option>
        </select>
        <button class="btn btn-sm btn-primary" @click="batchAdd">一键加入</button>
        <span class="sm muted">按部门/岗位批量加入该角色</span>
      </div>

      <div class="assign">
        <div class="assign-col">
          <div class="assign-head">用户列表 <span class="sm muted">（未加入 {{ leftList.length }} 人）</span></div>
          <input v-model="candKw" class="input" placeholder="请输入姓名或账号搜索" style="margin-bottom:8px" />
          <div class="assign-body">
            <div v-for="u in leftList" :key="u.id" class="assign-row">
              <input type="checkbox" :checked="leftSel.includes(u.id)" @click.stop="toggle(leftSel, u.id)" />
              <span class="mono" @click="moveRightOne(u)">{{ u.username }}</span>
              <span class="muted" @click="moveRightOne(u)">{{ u.name }}</span>
              <span class="sm muted dept">{{ u.department || '—' }}</span>
            </div>
            <div v-if="!leftList.length" class="sm muted" style="padding:10px">没有可分配的用户</div>
          </div>
        </div>
        <div class="assign-mid">
          <button class="btn btn-sm" title="加入角色" @click="toRight">»</button>
          <button class="btn btn-sm" title="移出角色" @click="toLeft">«</button>
        </div>
        <div class="assign-col">
          <div class="assign-head">已选择人员 {{ picked.length }} 名</div>
          <div class="assign-body">
            <div v-for="u in picked" :key="u.id" class="assign-row">
              <input type="checkbox" :checked="rightSel.includes(u.id)" @click.stop="toggle(rightSel, u.id)" />
              <span class="mono" @click="moveLeftOne(u)">{{ u.username }}</span>
              <span class="muted" @click="moveLeftOne(u)">{{ u.name }}</span>
            </div>
            <div v-if="!picked.length" class="sm muted" style="padding:10px">该角色暂无成员</div>
          </div>
        </div>
      </div>
      <template #footer>
        <button class="btn" @click="assignOpen = false">取消</button>
        <button class="btn btn-primary" @click="submitAssign">分配</button>
      </template>
    </Modal>

    <Modal v-if="permOpen" title="分配权限" width="wide" @close="permOpen = false">
      <div class="perm-tree">
        <div v-for="m in tree" :key="m.id" class="perm-group">
          <label class="perm-node">
            <input type="checkbox" :checked="menuState(m) === 'on'"
                   :indeterminate.prop="menuState(m) === 'half'"
                   @change="toggleMenu(m, $event.target.checked)" />
            <b>{{ m.name }}</b>
          </label>
          <div class="perm-children">
            <label v-for="c in m.children" :key="c.id" class="perm-leaf">
              <input type="checkbox" :checked="permChecked.has(c.id)"
                     @change="togglePerm(c.id, $event.target.checked)" />
              {{ c.name }}
            </label>
          </div>
        </div>
      </div>
      <template #footer>
        <button class="btn" @click="permOpen = false">取消</button>
        <button class="btn btn-primary" @click="submitPerm">分配</button>
      </template>
    </Modal>
  </div>
</template>

<style>
.rp { display: grid; grid-template-columns: 260px 1fr; gap: 14px; align-items: start; }
.rp-left { position: sticky; top: 12px; }
.role-list { display: flex; flex-direction: column; gap: 2px; max-height: 60vh; overflow-y: auto; }
.role-item {
  display: flex; align-items: center; justify-content: space-between;
  padding: 8px 10px; border-radius: 8px; cursor: pointer; font-size: var(--fs-sm);
}
.role-item:hover { background: var(--surface-3); }
.role-item.active { background: var(--accent-dim); color: var(--accent-text); font-weight: 600; }
.role-actions { display: inline-flex; gap: 2px; opacity: .6; transition: opacity .12s; }
.role-item:hover .role-actions, .role-item.active .role-actions { opacity: 1; }
.mini {
  width: 24px; height: 24px; display: inline-flex; align-items: center; justify-content: center;
  border: 0; border-radius: 6px; background: transparent; color: var(--text-3); cursor: pointer;
}
.mini:hover { background: var(--surface); color: var(--accent-text); }
.mini.danger:hover { color: var(--danger); }
.mini:disabled { opacity: .35; cursor: not-allowed; }
.perm-menu { background: var(--surface-3); }
.batch-bar { display: flex; align-items: center; gap: 8px; margin-bottom: 12px; flex-wrap: wrap; }
.assign-row .dept { margin-left: auto; }
.assign { display: grid; grid-template-columns: 1fr 44px 1fr; gap: 10px; }
.assign-head { font-size: var(--fs-sm); font-weight: 600; margin-bottom: 8px; }
.assign-body { height: 280px; overflow-y: auto; border: 1px solid var(--line); border-radius: 8px; }
.assign-row {
  display: flex; align-items: center; gap: 10px; padding: 7px 10px;
  font-size: var(--fs-sm); cursor: pointer; border-bottom: 1px dashed var(--line);
}
.assign-row:hover { background: var(--surface-3); }
.assign-row .x { margin-left: auto; color: var(--text-3); }
.assign-mid { display: flex; flex-direction: column; gap: 8px; align-items: center; justify-content: center; }
.assign-row.sel { background: var(--accent-dim); color: var(--accent-text); }
.perm-tree { max-height: 60vh; overflow-y: auto; }
.perm-group { padding: 8px 0; border-bottom: 1px dashed var(--line); }
.perm-node { display: flex; align-items: center; gap: 8px; font-size: var(--fs-sm); cursor: pointer; }
.perm-children { display: flex; flex-wrap: wrap; gap: 8px 18px; padding: 8px 0 2px 26px; }
.perm-leaf { display: inline-flex; align-items: center; gap: 6px; font-size: var(--fs-sm); cursor: pointer; color: var(--text-2); }
@media (max-width: 1000px) { .rp { grid-template-columns: 1fr; } }
</style>

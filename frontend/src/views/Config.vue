<script setup>
import { computed, onMounted, ref } from 'vue'
import PageHead from '../components/PageHead.vue'
import Icon from '../components/Icon.vue'
import { api } from '../api'
import { toast } from '../store'

const roles = ref([])
const tree = ref([])
const curRole = ref(null)
const granted = ref({})      // resourceId -> {view,create,update,delete,export}
const busy = ref(false)
const configs = ref([])

const ACTION_LABEL = { view: '查看', create: '新增', update: '修改', delete: '删除/作废', export: '导出' }

async function load() {
  roles.value = await api.get('/roles')
  tree.value = await api.get('/permissions/tree')
  configs.value = await api.get('/configs')
  if (!curRole.value && roles.value.length) await pick(roles.value[0])
}

async function pick(r) {
  curRole.value = r
  const rows = await api.get(`/roles/${r.id}/resources`)
  const m = {}
  rows.forEach(x => {
    if (x.canView || x.canCreate || x.canUpdate || x.canDelete || x.canExport) {
      m[x.resourceId] = {
        view: !!x.canView, create: !!x.canCreate, update: !!x.canUpdate,
        delete: !!x.canDelete, export: !!x.canExport
      }
    }
  })
  granted.value = m
}
onMounted(load)

function actOf(code) {
  const i = code.lastIndexOf('.')
  return i > 0 ? code.slice(i + 1) : 'view'
}

function toggle(res, key) {
  const cur = { ...(granted.value[res.id] || {}) }
  cur[key] = !cur[key]
  if (cur[key] === false) delete cur[key]
  granted.value = { ...granted.value, [res.id]: cur }
}

function isOn(res, key) {
  return !!(granted.value[res.id] || {})[key]
}

const readonlyRole = computed(() => curRole.value?.code === 'ADMIN')

async function save() {
  if (readonlyRole.value) { toast('管理员角色为内置全量权限，不可修改', 'warn'); return }
  busy.value = true
  try {
    const items = Object.entries(granted.value).map(([id, v]) => ({
      resourceId: Number(id),
      view: !!v.view, create: !!v.create, update: !!v.update,
      delete: !!v.delete, export: !!v.export
    }))
    await api.put(`/roles/${curRole.value.id}/resources`, { items })
    toast('权限已保存，前端入口与后端校验同时生效')
  } catch (e) { toast(e.message, 'danger') } finally { busy.value = false }
}

async function saveConfig(c) {
  try {
    await api.put('/configs/' + c.key, { value: c.value })
    toast('配置已保存')
  } catch (e) { toast(e.message, 'danger') }
}
</script>

<template>
  <div>
    <PageHead title="角色与权限" desc="按「菜单 / 按钮 / 字段」三级授权：未授权的菜单不显示、按钮不出现、字段不展示；后端同步校验。">
      <template #actions>
        <button class="btn btn-primary" :disabled="busy || readonlyRole" @click="save">保存授权</button>
      </template>
    </PageHead>

    <div class="role-grid" style="display:grid;grid-template-columns:260px 1fr;gap:16px;align-items:start">
      <div class="card">
        <div class="card-head"><div class="card-title">角色</div></div>
        <div class="card-body tight">
          <div v-for="r in roles" :key="r.id" class="role-item" :class="{ on: curRole?.id === r.id }" @click="pick(r)">
            <div>
              <b>{{ r.name }}</b>
              <div class="xs muted">{{ r.code }} · {{ r.userCount }} 人</div>
            </div>
            <span v-if="r.code === 'ADMIN'" class="tag tag-neutral">内置</span>
          </div>
        </div>
      </div>

      <div class="card">
        <div class="card-head">
          <div class="card-title">{{ curRole?.name || '—' }} 的权限 <span class="card-sub">{{ readonlyRole ? '内置管理员，全量固定' : '勾选即授予' }}</span></div>
        </div>
        <div class="table-wrap" style="border:none;border-radius:0">
          <table class="table perm-table">
            <thead>
              <tr><th style="width:220px">模块 / 资源</th><th v-for="(v, k) in ACTION_LABEL" :key="k">{{ v }}</th></tr>
            </thead>
            <tbody>
              <template v-for="mod in tree" :key="mod.id">
                <tr class="mod-row">
                  <td><b>{{ mod.name }}</b><span class="xs muted" style="margin-left:6px">{{ mod.code }}</span></td>
                  <td v-for="(v, k) in ACTION_LABEL" :key="k" class="center">
                    <label class="ck">
                      <input type="checkbox" :checked="isOn(mod, k)" :disabled="readonlyRole" @change="toggle(mod, k)" />
                    </label>
                  </td>
                </tr>
                <tr v-for="ch in (mod.children || []).filter(c => c.type === 'ACTION')" :key="ch.id" class="sub-row">
                  <td style="padding-left:34px">{{ ch.name }}<span class="xs muted" style="margin-left:6px">{{ ch.code }}</span></td>
                  <td v-for="(v, k) in ACTION_LABEL" :key="k" class="center">
                    <label class="ck" v-if="actOf(ch.code) === k">
                      <input type="checkbox" :checked="isOn(ch, k)" :disabled="readonlyRole" @change="toggle(ch, k)" />
                    </label>
                    <span v-else class="muted xs">—</span>
                  </td>
                </tr>
                <tr v-for="fd in (mod.children || []).filter(c => c.type === 'FIELD')" :key="fd.id" class="field-row">
                  <td style="padding-left:34px"><span class="tag tag-outline">字段</span> {{ fd.name }}
                    <span class="xs muted">{{ fd.code }}</span></td>
                  <td class="center">
                    <label class="ck"><input type="checkbox" :checked="isOn(fd, 'view')" :disabled="readonlyRole" @change="toggle(fd, 'view')" /></label>
                  </td>
                  <td colspan="4" class="xs muted">取消勾选则该字段全站隐藏</td>
                </tr>
              </template>
            </tbody>
          </table>
        </div>
      </div>
    </div>

    <div class="card" style="margin-top:16px">
      <div class="card-head"><div class="card-title">规则参数 <span class="card-sub">改完即时生效</span></div></div>
      <div class="card-body tight">
        <table class="table">
          <thead><tr><th>配置项</th><th>值</th><th>说明</th><th style="width:90px">操作</th></tr></thead>
          <tbody>
            <tr v-for="c in configs" :key="c.key">
              <td><b>{{ c.label || c.key }}</b><div class="cell-sub mono">{{ c.key }}</div></td>
              <td style="width:220px"><input v-model="c.value" class="input" /></td>
              <td class="sm muted">{{ c.description }}</td>
              <td><button class="btn btn-sm" @click="saveConfig(c)">保存</button></td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
  </div>
</template>

<style>
.role-item { display: flex; align-items: center; justify-content: space-between; padding: 10px 12px; border-radius: 8px; cursor: pointer; border: 1px solid transparent; }
.role-item:hover { background: var(--surface-3); }
.role-item.on { background: var(--accent-dim); border-color: var(--accent); }
.perm-table td, .perm-table th { text-align: center; }
.perm-table td:first-child { text-align: left; }
.perm-table .mod-row { background: var(--surface-3); }
.perm-table .field-row td { font-size: var(--fs-xs); color: var(--text-2); }
.ck { display: inline-flex; align-items: center; justify-content: center; cursor: pointer; }
.ck input { width: 15px; height: 15px; accent-color: var(--accent); cursor: pointer; }
@media (max-width: 1100px) { .role-grid { grid-template-columns: 1fr !important; } }
</style>

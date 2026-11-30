<script setup>
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import PageHead from '../components/PageHead.vue'
import Icon from '../components/Icon.vue'
import { api } from '../api'
import { state, loadMe, toast, roleLabel, can } from '../store'

const router = useRouter()
const editing = ref(false)
const email = ref('')
const phone = ref('')
const busy = ref(false)

onMounted(() => {
  email.value = state.user?.email || ''
  phone.value = state.user?.phone || ''
})

async function save() {
  busy.value = true
  try {
    await api.put('/me/profile', { email: email.value, phone: phone.value })
    await loadMe()
    toast('资料已保存')
    editing.value = false
  } catch (e) { toast(e.message, 'danger') } finally { busy.value = false }
}
</script>

<template>
  <div>
    <PageHead title="个人中心" desc="账号信息与安全设置。姓名、部门、岗位由管理员维护，邮箱与手机号可自助修改。">
      <template #actions>
        <button class="btn" @click="router.push('/change-password')">
          <Icon name="key" :size="16" />修改密码
        </button>
      </template>
    </PageHead>

    <div class="grid-2">
      <div class="card">
        <div class="card-head"><div class="card-title">基本信息</div></div>
        <div class="card-body">
          <div class="profile-head">
            <span class="avatar" style="width:52px;height:52px;font-size:18px">{{ (state.user?.name || '?').slice(0,1) }}</span>
            <div>
              <div style="font-size:18px;font-weight:700">{{ state.user?.name }}</div>
              <div class="sm muted">{{ state.user?.department }} · {{ state.user?.position }}</div>
            </div>
            <span class="tag tag-neutral" style="margin-left:auto">{{ roleLabel }}</span>
          </div>

          <div class="kv" style="margin-top:18px">
            <span class="muted">账号</span><span class="mono">{{ state.user?.username }}</span>
            <span class="muted">邮箱</span>
            <span>
              <span v-if="!editing">{{ state.user?.email || '未填写' }}</span>
              <input v-else v-model="email" class="input input-inline" placeholder="name@company.com" />
            </span>
            <span class="muted">手机号</span>
            <span>
              <span v-if="!editing">{{ state.user?.phone || '未填写' }}</span>
              <input v-else v-model="phone" class="input input-inline" placeholder="选填" />
            </span>
            <span class="muted">入职日期</span><span>{{ state.user?.hireDate || '—' }}</span>
            <span class="muted">账号状态</span>
            <span><span class="tag tag-ok">{{ state.user?.status === 'ACTIVE' ? '正常' : state.user?.status }}</span></span>
          </div>

          <div class="flex gap2" style="margin-top:18px">
            <template v-if="!editing">
              <button class="btn" @click="editing = true">修改联系方式</button>
            </template>
            <template v-else>
              <button class="btn btn-primary" :disabled="busy" @click="save">保存</button>
              <button class="btn" @click="editing = false; email = state.user?.email || ''; phone = state.user?.phone || ''">取消</button>
            </template>
          </div>
        </div>
      </div>

      <div class="card">
        <div class="card-head"><div class="card-title">我的权限</div></div>
        <div class="card-body">
          <p class="sm muted">当前角色：<b class="strong">{{ roleLabel }}</b>。系统按「菜单 / 按钮 / 字段」三级授权，你看到的入口即已授权范围。</p>
          <div class="perm-chips">
            <span v-for="(v, code) in state.perms" :key="code" v-show="v.view" class="tag tag-neutral">{{ code }}</span>
          </div>
          <div class="form-tip" style="margin-top:14px">
            如需新增权限，请联系管理员在「角色与权限」中调整。
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<style>
.profile-head { display: flex; align-items: center; gap: 14px; }
.perm-chips { display: flex; flex-wrap: wrap; gap: 6px; margin-top: 12px; max-height: 220px; overflow: auto; }
</style>

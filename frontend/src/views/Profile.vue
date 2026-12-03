<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import PageHead from '../components/PageHead.vue'
import Icon from '../components/Icon.vue'
import { api } from '../api'
import { state, loadMe, toast, roleLabel, can, setThemeMode } from '../store'

const router = useRouter()
const editing = ref(false)
const email = ref('')
const phone = ref('')
const busy = ref(false)
const themeMode = computed(() => state.themeMode)
function pickTheme(mode, name) {
  setThemeMode(mode, name)
  toast(mode === 'auto' ? '已切换为跟随时间自动' : `已切换为${name === 'dark' ? '深色' : '浅色'}主题`)
}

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
        <div class="card-head"><div class="card-title">外观主题</div></div>
        <div class="card-body">
          <p class="sm muted">默认跟随时间自动切换：6:00–18:00 浅色，18:00–次日 6:00 深色。也可手动固定。</p>
          <div class="theme-picks">
            <label class="theme-pick" :class="{ on: themeMode === 'auto' }">
              <input type="radio" :checked="themeMode === 'auto'" @change="pickTheme('auto')" />
              <span class="tp-title">跟随时间</span>
              <span class="xs muted">6-18 浅色，其余深色</span>
            </label>
            <label class="theme-pick" :class="{ on: themeMode === 'manual' && state.theme === 'light' }">
              <input type="radio" :checked="themeMode === 'manual' && state.theme === 'light'" @change="pickTheme('manual','light')" />
              <span class="tp-title">固定浅色</span>
              <span class="xs muted">白天强光环境</span>
            </label>
            <label class="theme-pick" :class="{ on: themeMode === 'manual' && state.theme === 'dark' }">
              <input type="radio" :checked="themeMode === 'manual' && state.theme === 'dark'" @change="pickTheme('manual','dark')" />
              <span class="tp-title">固定深色</span>
              <span class="xs muted">夜间、长时间值守</span>
            </label>
          </div>
          <div class="form-tip" style="margin-top:12px">
            自定义主题（紫罗兰 / 暖阳 / 海蓝 / 上传图片作背景）已在主题系统中预留，本期不开放。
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
.theme-picks { display: grid; grid-template-columns: repeat(auto-fit, minmax(140px, 1fr)); gap: 10px; margin-top: 12px; }
.theme-pick {
  display: flex; flex-direction: column; gap: 2px; padding: 12px; cursor: pointer;
  border: 1px solid var(--line); border-radius: var(--r-3); background: var(--surface-3);
  transition: border-color .15s, background .15s;
}
.theme-pick.on { border-color: var(--accent); background: var(--accent-dim); }
.theme-pick input { display: none; }
.theme-pick .tp-title { font-weight: 600; font-size: var(--fs-sm); }
.perm-chips { display: flex; flex-wrap: wrap; gap: 6px; margin-top: 12px; max-height: 220px; overflow: auto; }
</style>

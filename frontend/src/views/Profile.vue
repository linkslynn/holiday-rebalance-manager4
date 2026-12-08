<script setup>
import { computed, onMounted, ref } from 'vue'
import PageHead from '../components/PageHead.vue'
import InfoTooltip from '../components/InfoTooltip.vue'
import Icon from '../components/Icon.vue'
import { api } from '../api'
import { state, loadMe, toast, roleLabel, setThemeMode } from '../store'

const tab = ref('basic')
const email = ref('')
const phone = ref('')
const busy = ref(false)

const oldPwd = ref('')
const newPwd = ref('')
const confirmPwd = ref('')
const pwdBusy = ref(false)
const showPwd = ref({ old: false, new: false, confirm: false })

const themeMode = computed(() => state.themeMode)
const tabs = [
  { key: 'basic', label: '基本资料' },
  { key: 'password', label: '修改密码' },
  { key: 'perms', label: '我的权限' }
]

function pickTheme(mode, name) {
  setThemeMode(mode, name)
  toast(mode === 'auto' ? '已切换为跟随时间自动' : `已切换为${name === 'dark' ? '深色' : '浅色'}主题`)
}

onMounted(() => {
  email.value = state.user?.email || ''
  phone.value = state.user?.phone || ''
})

/* ---------------- 资料保存 ---------------- */
const emailOk = computed(() => !email.value || /^[\w.+-]+@[\w-]+(\.[\w-]+)+$/.test(email.value))
const phoneOk = computed(() => !phone.value || /^1[3-9]\d{9}$/.test(phone.value))

async function save() {
  if (!emailOk.value) { toast('邮箱格式不正确', 'danger'); return }
  if (!phoneOk.value) { toast('手机号格式不正确（11 位大陆号码）', 'danger'); return }
  busy.value = true
  try {
    await api.put('/me/profile', { email: email.value, phone: phone.value })
    await loadMe()
    toast('资料已保存')
  } catch (e) { toast(e.message, 'danger') } finally { busy.value = false }
}

/* ---------------- 修改密码 ---------------- */
const pwdChecks = computed(() => [
  { ok: newPwd.value.length >= 8, text: '长度至少 8 位' },
  { ok: /[A-Za-z]/.test(newPwd.value) && /\d/.test(newPwd.value), text: '需同时包含字母与数字' },
  { ok: newPwd.value === confirmPwd.value && !!confirmPwd.value, text: '两次输入一致' }
])
const pwdOk = computed(() => !!oldPwd.value && pwdChecks.value.every(c => c.ok))

async function savePwd() {
  if (!pwdOk.value) { toast('请按提示完善密码', 'danger'); return }
  pwdBusy.value = true
  try {
    await api.post('/me/password', {
      oldPassword: oldPwd.value, newPassword: newPwd.value, confirmPassword: confirmPwd.value
    })
    oldPwd.value = ''; newPwd.value = ''; confirmPwd.value = ''
    toast('密码修改成功，请重新登录')
    setTimeout(() => { location.hash = '#/login' }, 800)
  } catch (e) { toast(e.message, 'danger') } finally { pwdBusy.value = false }
}
</script>

<template>
  <div>
    <PageHead title="个人中心">
      <template #title-extra><InfoTooltip content="账号信息与安全设置。姓名、部门、岗位由管理员维护，邮箱与手机号可自助修改。" :max-width="320" /></template>
    </PageHead>

    <div class="pf-layout">
      <!-- 左：个人资料（只读） -->
      <div class="pf-left">
        <div class="card">
          <div class="card-head"><div class="card-title">个人资料</div></div>
          <div class="card-body">
            <div class="profile-head">
              <span class="avatar" style="width:46px;height:46px;font-size:17px">{{ (state.user?.name || '?').slice(0,1) }}</span>
              <div style="min-width:0">
                <div style="font-size:16px;font-weight:700">{{ state.user?.name }}</div>
                <div class="sm muted">{{ state.user?.department }} · {{ state.user?.position }}</div>
              </div>
            </div>

            <div class="pf-kv">
              <span class="muted">账号</span><span class="mono">{{ state.user?.username }}</span>
              <span class="muted">邮箱</span><span>{{ state.user?.email || '未填写' }}</span>
              <span class="muted">手机号</span><span>{{ state.user?.phone || '未填写' }}</span>
              <span class="muted">入职日期</span><span>{{ state.user?.hireDate || '—' }}</span>
              <span class="muted">账号状态</span>
              <span><span class="tag tag-ok">{{ state.user?.status === 'ACTIVE' ? '正常' : state.user?.status }}</span></span>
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
          </div>
        </div>
      </div>

      <!-- 右：可编辑 -->
      <div class="pf-right card">
        <div class="card-head pf-tabs">
          <button v-for="t in tabs" :key="t.key" type="button" class="pf-tab"
                  :class="{ on: tab === t.key }" @click="tab = t.key">{{ t.label }}</button>
        </div>

        <div class="card-body">
          <!-- 基本资料 -->
          <form v-show="tab === 'basic'" class="pf-form" @submit.prevent="save">
            <div class="pf-row">
              <label class="pf-label">用户名</label>
              <input class="input pf-input" :value="state.user?.username" disabled />
            </div>
            <div class="pf-row">
              <label class="pf-label">角色</label>
              <input class="input pf-input" :value="roleLabel" disabled />
            </div>
            <div class="pf-row">
              <label class="pf-label">邮箱</label>
              <input v-model="email" class="input pf-input" placeholder="name@company.com"
                     :class="{ bad: email && !emailOk }" />
            </div>
            <div class="pf-row">
              <label class="pf-label">手机号</label>
              <input v-model="phone" class="input pf-input" placeholder="选填，11 位手机号"
                     :class="{ bad: phone && !phoneOk }" />
            </div>
            <div class="pf-actions">
              <button class="btn btn-primary" type="submit" :disabled="busy">{{ busy ? '保存中…' : '保存' }}</button>
            </div>
          </form>

          <!-- 修改密码 -->
          <form v-show="tab === 'password'" class="pf-form" @submit.prevent="savePwd">
            <div class="pf-row">
              <label class="pf-label">旧密码</label>
              <div class="pf-input-wrap">
                <input v-model="oldPwd" class="input pf-input" :type="showPwd.old ? 'text' : 'password'" placeholder="请输入旧密码" />
                <button type="button" class="pf-eye" title="显示/隐藏" @click="showPwd.old = !showPwd.old">
                  <Icon name="eye" :size="15" />
                </button>
              </div>
            </div>
            <div class="pf-row">
              <label class="pf-label">新密码</label>
              <div class="pf-input-wrap">
                <input v-model="newPwd" class="input pf-input" :type="showPwd.new ? 'text' : 'password'" placeholder="至少 8 位，含字母与数字" />
                <button type="button" class="pf-eye" title="显示/隐藏" @click="showPwd.new = !showPwd.new">
                  <Icon name="eye" :size="15" />
                </button>
              </div>
            </div>
            <div class="pf-row">
              <label class="pf-label">确认新密码</label>
              <div class="pf-input-wrap">
                <input v-model="confirmPwd" class="input pf-input" :type="showPwd.confirm ? 'text' : 'password'" placeholder="再次输入新密码" />
                <button type="button" class="pf-eye" title="显示/隐藏" @click="showPwd.confirm = !showPwd.confirm">
                  <Icon name="eye" :size="15" />
                </button>
              </div>
            </div>
            <div class="pwd-checks">
              <span v-for="(c, i) in pwdChecks" :key="i" :class="c.ok ? 'ok' : 'bad'">
                <i>{{ c.ok ? '✓' : '✗' }}</i>{{ c.text }}
              </span>
            </div>
            <div class="pf-actions">
              <button class="btn btn-primary" type="submit" :disabled="pwdBusy">{{ pwdBusy ? '提交中…' : '保存' }}</button>
            </div>
          </form>

          <!-- 我的权限 -->
          <div v-show="tab === 'perms'">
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
  </div>
</template>

<style scoped>
.pf-layout {
  display: grid; grid-template-columns: minmax(280px, 1fr) minmax(0, 2fr);
  gap: var(--sp-4); align-items: start;
}
@media (max-width: 1080px) { .pf-layout { grid-template-columns: 1fr; } }

.pf-left { display: flex; flex-direction: column; gap: var(--sp-4); }
.profile-head { display: flex; align-items: center; gap: 12px; }
.pf-kv { display: grid; grid-template-columns: 84px 1fr; gap: 12px var(--sp-4); margin-top: 16px; font-size: var(--fs-sm); align-items: center; }

.pf-tabs { display: flex; gap: 2px; padding: 0 var(--sp-5); border-bottom: 1px solid var(--line); }
.pf-tab {
  height: 40px; padding: 0 14px; border: none; background: transparent;
  color: var(--text-3); font-size: var(--fs-sm); cursor: pointer;
  border-bottom: 2px solid transparent; transition: color .12s;
}
.pf-tab:hover { color: var(--text-2); }
.pf-tab.on { color: var(--accent-text); border-bottom-color: var(--accent); font-weight: 600; }

.pf-form { display: flex; flex-direction: column; gap: 16px; max-width: 520px; }
.pf-row { display: grid; grid-template-columns: 76px 1fr; align-items: center; gap: var(--sp-4); }
.pf-label { font-size: var(--fs-sm); color: var(--text-2); text-align: right; }
.pf-input { width: 100%; height: 34px; }
.pf-input:disabled { background: var(--surface-3); color: var(--text-3); cursor: not-allowed; }
.pf-input.bad { border-color: var(--danger); }
.pf-input-wrap { position: relative; }
.pf-input-wrap .pf-input { padding-right: 36px; }
.pf-eye {
  position: absolute; right: 6px; top: 50%; transform: translateY(-50%);
  width: 24px; height: 24px; border: none; border-radius: 4px; background: transparent;
  color: var(--text-3); cursor: pointer; display: inline-flex; align-items: center; justify-content: center;
}
.pf-eye:hover { background: var(--surface-3); color: var(--text); }
.pwd-checks { display: flex; flex-wrap: wrap; gap: 14px; padding-left: calc(76px + var(--sp-4)); font-size: var(--fs-xs); }
.pwd-checks .ok { color: var(--accent-text); }
.pwd-checks .bad { color: var(--text-3); }
.pwd-checks i { font-style: normal; margin-right: 4px; }
.pf-actions { display: flex; justify-content: flex-end; padding-top: 6px; }

.theme-picks { display: grid; grid-template-columns: repeat(auto-fit, minmax(120px, 1fr)); gap: 10px; margin-top: 12px; }
.theme-pick {
  display: flex; flex-direction: column; gap: 2px; padding: 12px; cursor: pointer;
  border: 1px solid var(--line); border-radius: var(--r-3); background: var(--surface-3);
  transition: border-color .15s, background .15s;
}
.theme-pick.on { border-color: var(--accent); background: var(--accent-dim); }
.theme-pick input { display: none; }
.theme-pick .tp-title { font-weight: 600; font-size: var(--fs-sm); }
.perm-chips { display: flex; flex-wrap: wrap; gap: 6px; margin-top: 12px; max-height: 320px; overflow: auto; }
</style>

<script setup>
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import Icon from '../components/Icon.vue'
import { login, state, toggleTheme, toast } from '../store'

const router = useRouter()
const username = ref('')
const password = ref('')
const showPwd = ref(false)
const loading = ref(false)
const err = ref('')

onMounted(() => {
  try {
    const m = sessionStorage.getItem('tx4.authMsg')
    if (m) { toast(m, 'warn', 5000); sessionStorage.removeItem('tx4.authMsg') }
  } catch (e) {}
 if (state.user) router.replace('/dashboard') })

async function submit() {
  err.value = ''
  if (!username.value.trim()) { err.value = '请输入账号'; return }
  if (!password.value) { err.value = '请输入密码'; return }
  loading.value = true
  try {
    const data = await login(username.value.trim(), password.value)
    toast('登录成功')
    router.replace(data.mustChangePwd ? '/change-password' : '/dashboard')
  } catch (e) {
    err.value = e.message
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="login-page">
    <div class="login-box">
      <div class="login-left">
        <div>
          <h1>加班与调休<br><em>一本账管到底</em></h1>
          <p>加班按日类型自动折算为调休额度，调休使用同步扣减，<br>全员余额、岗位分布与趋势一屏可见。</p>
          <div class="login-feats">
            <div><Icon name="Clock" :size="18" /><span>工作日 0.5 倍、休息日与节假日 1 倍自动折算，跨零点连续计算</span></div>
            <div><Icon name="adopt" :size="18" /><span>员工可对记录提疑问、补录漏记，管理员逐条审批并回消息</span></div>
            <div><Icon name="Document" :size="18" /><span>所有改动留痕：审计日志记「谁改了什么」，系统日志记「谁进谁出」</span></div>
          </div>
        </div>
        <div class="login-ver">调休管家 4.0 · 单实例内网部署 · 东八区</div>
      </div>

      <div class="login-right">
        <div class="flex flex-center gap2" style="justify-content:space-between">
          <h2>登录</h2>
          <button class="icon-btn" :title="state.theme === 'dark' ? '切换到浅色' : '切换到深色'" @click="toggleTheme">
            <Icon :name="state.theme === 'dark' ? 'sun' : 'moon'" />
          </button>
        </div>
        <div class="sub">使用公司内网账号登录，账号由管理员统一创建</div>

        <form @submit.prevent="submit">
          <div class="form-item">
            <label class="form-label">账号</label>
            <input v-model="username" class="input" placeholder="请输入账号" autocomplete="username" autofocus />
          </div>
          <div class="form-item">
            <label class="form-label">密码</label>
            <div style="position:relative">
              <input v-model="password" class="input" :type="showPwd ? 'text' : 'password'"
                     placeholder="请输入密码" autocomplete="current-password" style="padding-right:40px" />
              <button type="button" class="icon-btn" style="position:absolute;right:4px;top:2px"
                      :title="showPwd ? '隐藏密码' : '显示密码'" @click="showPwd = !showPwd">
                <Icon name="eye" :size="16" />
              </button>
            </div>
          </div>

          <div v-if="err" class="form-error show">{{ err }}</div>
          <button class="btn btn-primary" type="submit" style="width:100%;height:40px;margin-top:8px"
                  :disabled="loading">
            {{ loading ? '登录中…' : '登录' }}
          </button>
        </form>

        <div class="form-tip" style="margin-top:14px">
          首次登录或密码被重置后，会要求先修改密码。连续 5 次密码错误将锁定 15 分钟。
        </div>
      </div>
    </div>
  </div>
</template>
<style>
.login-feats > div {
  display: flex; align-items: flex-start; gap: 10px;
  line-height: 1.65; font-size: var(--fs-sm); color: var(--text-2);
}
.login-feats > div + div { margin-top: 12px; }
.login-feats > div svg { flex: 0 0 auto; margin-top: 2px; color: var(--accent); }
.login-feats > div span { flex: 1; min-width: 0; }
</style>

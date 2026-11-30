<script setup>
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import Icon from '../components/Icon.vue'
import { api } from '../api'
import { state, toast, logout } from '../store'

const router = useRouter()
const oldPwd = ref('')
const newPwd = ref('')
const confirm = ref('')
const loading = ref(false)
const err = ref('')

const rules = computed(() => {
  const v = newPwd.value
  return [
    { ok: v.length >= 8, text: '长度至少 8 位' },
    { ok: /[A-Za-z]/.test(v) && /\d/.test(v), text: '同时包含字母与数字' },
    { ok: /[^A-Za-z0-9]/.test(v), text: '包含特殊符号（建议）', soft: true },
    { ok: !state.user || !v.toLowerCase().includes((state.user.username || '').toLowerCase()), text: '不得与账号相同' }
  ]
})
const hardBad = computed(() => rules.value.filter(r => !r.soft && !r.ok))

async function submit() {
  err.value = ''
  if (!oldPwd.value) { err.value = '请输入当前密码'; return }
  if (hardBad.value.length) { err.value = '新密码不符合规则：' + hardBad.value.map(r => r.text).join('、'); return }
  if (newPwd.value !== confirm.value) { err.value = '两次输入的新密码不一致'; return }
  loading.value = true
  try {
    await api.post('/me/password', { oldPassword: oldPwd.value, newPassword: newPwd.value, confirmPassword: confirm.value })
    toast('密码已修改，请使用新密码重新登录')
    await logout()
  } catch (e) {
    err.value = e.message
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="login-page">
    <div class="login-box" style="width:760px">
      <div class="login-left" style="flex:0 0 300px">
        <div>
          <h1>修改<em>密码</em></h1>
          <p>为保障数据安全，首次登录或密码被重置后<br>需要先设置自己的密码。</p>
        </div>
        <div class="login-ver">调休管家 4.0</div>
      </div>
      <div class="login-right">
        <h2>设置新密码</h2>
        <div class="sub">当前密码需自行输入，系统不会回填</div>

        <form @submit.prevent="submit">
          <div class="form-item">
            <label class="form-label"><span class="req">*</span>当前密码</label>
            <input v-model="oldPwd" class="input" type="password" placeholder="请输入当前密码" autocomplete="current-password" />
          </div>
          <div class="form-item">
            <label class="form-label"><span class="req">*</span>新密码</label>
            <input v-model="newPwd" class="input" type="password" placeholder="请输入新密码" autocomplete="new-password" />
            <div class="pwd-rules">
              <div v-for="(r, i) in rules" :key="i" class="pwd-rule" :class="r.ok ? 'ok' : (r.soft ? 'soft' : 'bad')">
                <span class="mark">{{ r.ok ? '✓' : '✗' }}</span>{{ r.text }}
              </div>
            </div>
          </div>
          <div class="form-item">
            <label class="form-label"><span class="req">*</span>确认新密码</label>
            <input v-model="confirm" class="input" type="password" placeholder="再次输入新密码" autocomplete="new-password" />
          </div>

          <div v-if="err" class="form-error show">{{ err }}</div>
          <div class="flex gap2" style="margin-top:10px">
            <button class="btn btn-primary" type="submit" :disabled="loading">
              {{ loading ? '保存中…' : '保存并重新登录' }}
            </button>
            <button class="btn btn-ghost" type="button" @click="router.push('/dashboard')">返回</button>
          </div>
        </form>
      </div>
    </div>
  </div>
</template>

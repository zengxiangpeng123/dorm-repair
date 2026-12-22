<script setup>
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { authApi } from '../api/auth'
import { clearSession, saveSession, userOf } from '../api/session'
import { describeError } from '../api/request'

const router = useRouter()
const route = useRoute()
const account = ref('')
const password = ref('')
const busy = ref(false)
const err = ref('')
const showPassword = ref(false)
const existing = ref(userOf())
const accountField = ref(null)
const passwordField = ref(null)
const invalid = ref('')

function resetError () {
  invalid.value = ''
  err.value = ''
}
const roleLabel = computed(() => ({ STUDENT: '学生', WORKER: '师傅', ADMIN: '管理员' })[existing.value?.role] || existing.value?.role || '')

async function login() {
  if (busy.value) return
  resetError()
  if (!account.value.trim() || !password.value) {
    invalid.value = !account.value.trim() ? 'account' : 'password'
    err.value = invalid.value === 'account' ? '请输入学号' : '请输入登录口令'
    const field = invalid.value === 'account' ? accountField : passwordField
    field.value.focus()
    return
  }
  busy.value = true
  try {
    const r = await authApi.login(account.value.trim(), password.value)
    saveSession({ token: r.token, user: r.user, expiresAt: r.expiresAt })
    await router.replace(typeof route.query.redirect === 'string' ? route.query.redirect : '/student')
  } catch (e) {
    if (e.status === 401) invalid.value = 'credentials'
    err.value = e.status ? describeError(e) : e.message || '连接失败，请稍后重试'
    existing.value = userOf()
  } finally {
    busy.value = false
  }
}

async function logout() {
  try { await authApi.logout() } catch {}
  clearSession()
  existing.value = null
  await router.replace('/student/login')
}
</script>


<template>
  <main class="login-page">
    <section class="login-shell" aria-labelledby="login-title">
      <div class="scene">
        <div class="brand"><b aria-hidden="true">智</b>智居报修</div>
      </div>
      <section class="form-panel">
        <h1 id="login-title">学生登录</h1>
        <p class="intro">提交宿舍报修，随时查看维修进度。</p>
        <div v-if="existing" class="session" role="status">
          <span>当前登录 · {{ existing.name }}（{{ roleLabel }}）</span>
          <button type="button" :disabled="busy" @click="logout">退出</button>
        </div>
        <form class="login-form" novalidate @submit.prevent="login">
          <div class="field">
            <label for="student-account">学号<span class="sr-only"> 账号</span></label>
            <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M20 21a8 8 0 0 0-16 0M12 13a5 5 0 1 0 0-10 5 5 0 0 0 0 10Z"/></svg>
            <input id="student-account" ref="accountField" v-model="account" name="username"
              required autocomplete="username" autocapitalize="none" placeholder="请输入学号"
              :aria-invalid="invalid === 'account' || invalid === 'credentials'"
              :aria-describedby="invalid === 'account' || invalid === 'credentials' ? 'login-error' : undefined"
              @input="resetError" />
          </div>
          <p v-if="invalid === 'account'" id="login-error" role="alert">{{ err }}</p>
          <div class="field">
            <label for="student-password">口令</label>
            <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M7 10V7a5 5 0 0 1 10 0v3M5 10h14v10H5z"/></svg>
            <input id="student-password" ref="passwordField" v-model="password" name="password"
              required :type="showPassword ? 'text' : 'password'" autocomplete="current-password"
              placeholder="请输入登录口令" :aria-invalid="invalid === 'password' || invalid === 'credentials'"
              :aria-describedby="err && invalid !== 'account' ? 'login-error' : undefined" @input="resetError" />
            <button class="reveal" type="button" :aria-pressed="showPassword"
              :aria-label="showPassword ? '隐藏密码' : '显示密码'" @click="showPassword = !showPassword">
              <svg viewBox="0 0 24 24" aria-hidden="true">
                <path d="M2 12Q12 -3 22 12Q12 27 2 12Z"/><circle cx="12" cy="12" r="3"/>
                <path v-if="showPassword" d="M3 3l18 18"/>
              </svg>
            </button>
          </div>
          <p v-if="err && invalid !== 'account'" id="login-error" role="alert">{{ err }}</p>
          <button class="submit-button" type="submit" :disabled="busy">{{ busy ? '正在验证…' : '登录' }}</button>
        </form>
        <router-link class="guide-link" to="/student/welcome">第一次使用？查看报修指南</router-link>
        <p class="help">账号由学校统一分配，请使用本人的学号登录。</p>
      </section>
    </section>
  </main>
</template>

<style scoped>
.login-page {
  --paper: #f8f7f2;
  display: grid;
  min-height: 100dvh;
  background: var(--paper);
  color: var(--ink);
  font-size: var(--body-size);
}
.login-shell { width: min(100%, 430px); min-width: 0; margin: 0 auto; }
.scene {
  background: linear-gradient(180deg, rgba(8, 28, 43, .65), transparent 42%, transparent 60%, var(--paper)),
    var(--navy) url('../assets/repair_hero_wide.jpg') center 38% / cover;
  height: clamp(160px, 42dvh, 372px);
  padding: max(24px, env(safe-area-inset-top)) 22px;
  color: white;
}
.brand { display: flex; align-items: center; gap: 10px; font-size: 18px; font-weight: 700; color: #fff; text-shadow: 0 1px 6px rgba(6,20,32,.55); }
.brand b { display: grid; place-items: center; width: 38px; height: 38px; border-radius: 12px; background: var(--accent); }
.form-panel { padding: 18px 24px max(32px, env(safe-area-inset-bottom)); }
h1 { margin: 0; color: var(--navy); font-size: clamp(1.625rem, 7vw, 2rem); line-height: 1.35; }
p { margin: 8px 0 0; line-height: 1.65; color: var(--ink-2); }
.session { display: flex; gap: 8px; align-items: center; justify-content: space-between; margin-top: 14px; overflow-wrap: anywhere; }
button { background: none; color: var(--accent); font: inherit; cursor: pointer; border: none; min-width: 44px; min-height: var(--touch); }
.field {
  display: flex; align-items: center; position: relative; gap: 12px;
  margin-top: 24px; border: 1px solid var(--control-line); border-radius: 12px; padding: 0 6px 0 14px;
}
.field label { position: absolute; left: 10px; top: -.8em; padding: 0 6px; background: var(--paper); color: var(--ink-2); font-size: var(--body-size); }
.sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
.field:focus-within { border-color: var(--accent); box-shadow: 0 0 0 2px var(--accent); }
.field:has([aria-invalid=true]) { border-color: var(--danger); }
.field input { min-width: 0; flex: 1; min-height: 52px; border: 0; outline: none; color: inherit; font: inherit; font-size: 1rem; background: none; }
input::placeholder { color: var(--ink-3); }
svg { width: 21px; height: 21px; stroke: currentColor; stroke-width: 1.8; fill: none; stroke-linejoin: round; stroke-linecap: round; color: var(--ink-2); }
.reveal { display: grid; place-content: center; }
.submit-button { width: 100%; margin-top: 26px; min-height: 52px; background: var(--accent); color: white; font-size: 1rem; font-weight: 700; border-radius: 12px; }
.submit-button:hover { filter: brightness(.94); }
.submit-button:disabled { cursor: wait; opacity: .75; }
.help { margin-top: 10px; text-align: center; font-size: .75rem; }
.guide-link { display: block; margin-top: 16px; text-align: center; color: var(--accent); font-size: .875rem; font-weight: 600; text-decoration: none; min-height: var(--touch); line-height: var(--touch); }
[role=alert] { color: var(--danger); overflow-wrap: anywhere; }
@media (max-height: 620px) { .scene { height: 120px; padding-top: 16px; } }

@media (min-width: 600px) {
  .login-page { background: #edf1f4; padding-block: 20px; }
  .login-shell { margin: auto; background: var(--paper); border-radius: 22px; overflow: hidden; box-shadow: var(--sh-md); }
}
</style>

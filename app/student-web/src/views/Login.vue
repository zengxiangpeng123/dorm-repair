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
const existing = computed(() => userOf())
const roleLabel = computed(() => ({ STUDENT: '学生', WORKER: '师傅', ADMIN: '管理员' })[existing.value?.role] || existing.value?.role || '')

async function login() {
  if (busy.value) return
  err.value = ''
  busy.value = true
  try {
    const r = await authApi.login(account.value.trim(), password.value)
    saveSession({ token: r.token, user: r.user, expiresAt: r.expiresAt })
    await router.replace(typeof route.query.redirect === 'string' ? route.query.redirect : '/student')
  } catch (e) {
    err.value = describeError(e)
  } finally {
    busy.value = false
  }
}

async function logout() {
  try { await authApi.logout() } catch {}
  clearSession()
  await router.replace('/student/login')
}
</script>

<template>
  <main class="login-page student-login">

    <section class="login-shell" aria-labelledby="login-title">
      <section class="form-panel">
        <div class="mobile-brand">
          <span class="brand-mark" aria-hidden="true">修</span>
          <span class="brand-copy"><b>宿舍维修系统</b><small>学生服务端</small></span>
        </div>

        <div class="form-content">
          <h1 id="login-title">学生登录</h1>
          <p class="form-intro">登录后提交报修、查看进度，并与管理记录保持一致。</p>

          <div v-if="existing" class="session-card" role="status">
            <span class="session-avatar" aria-hidden="true">{{ existing.name?.slice(0, 1) || '访' }}</span>
            <span class="session-copy">
              <small>当前已有登录会话</small>
              <b>{{ existing.name }} · {{ roleLabel }}</b>
            </span>
            <button type="button" @click="logout">退出</button>
          </div>

          <form class="login-form" @submit.prevent="login">
            <label for="student-account">账号</label>
            <div class="field">
              <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M20 21a8 8 0 0 0-16 0M12 13a5 5 0 1 0 0-10 5 5 0 0 0 0 10Z"/></svg>
              <input
                id="student-account"
                v-model="account"
                name="username"
                autocomplete="username"
                placeholder="请输入学号"
                @input="err = ''"
              />
            </div>

            <div class="password-label">
              <label for="student-password">口令</label>
              <button type="button" class="reveal" :aria-pressed="showPassword" @click="showPassword = !showPassword">
                {{ showPassword ? '隐藏' : '显示' }}
              </button>
            </div>
            <div class="field">
              <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M7 10V7a5 5 0 0 1 10 0v3M5 10h14v10H5z"/></svg>
              <input
                id="student-password"
                v-model="password"
                :type="showPassword ? 'text' : 'password'"
                name="password"
                autocomplete="current-password"
                placeholder="请输入登录口令"
                @input="err = ''"
              />
            </div>

            <p v-if="err" class="error-message" role="alert">{{ err }}</p>

            <button class="submit-button" type="submit" :disabled="busy || !account.trim() || !password">
              <span>{{ busy ? '正在验证…' : '进入学生端' }}</span>
              <svg v-if="!busy" viewBox="0 0 24 24" aria-hidden="true"><path d="M5 12h14M13 6l6 6-6 6"/></svg>
              <i v-else class="spinner" aria-hidden="true"></i>
            </button>
          </form>

          <p class="form-help">账号由学校统一分配。若无法登录，请先核对学号与当前口令。</p>
          <div class="security-note">
            <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 3 4 6v5c0 5.4 3.4 8.8 8 10 4.6-1.2 8-4.6 8-10V6l-8-3Z"/><path d="m9 12 2 2 4-4"/></svg>
            <span>校园身份验证 · 操作与处理过程均进入审计记录</span>
          </div>
        </div>
      </section>
    </section>
  </main>
</template>

<style scoped>
.login-page {
  --accent: #0f766e;
  --accent-strong: #0b5f59;
  --accent-soft: #dff7f3;
  min-height: 100dvh;
  display: grid;
  align-items: center;
  padding: max(24px, env(safe-area-inset-top)) 0 max(24px, env(safe-area-inset-bottom));
  background: #fff;
  color: #182230;
}
.login-shell {
  width: min(440px, 100%);
  margin-inline: auto;
}

.brand-mark {
  width: 42px; height: 42px; flex: 0 0 auto; display: grid; place-items: center;
  border-radius: 13px; color: #062b2d; background: linear-gradient(145deg, #7de7dc, #2dd4bf);
  font-size: 19px; font-weight: 900; box-shadow: 0 10px 26px rgba(45, 212, 191, .2), inset 0 1px 0 rgba(255,255,255,.7);
}
.brand-copy { display: flex; flex-direction: column; gap: 2px; }
.brand-copy b { font-size: 15px; letter-spacing: .03em; }
.brand-copy small { color: #a9d8d5; font-size: 11px; letter-spacing: .16em; }

.form-panel { padding: 12px 22px; }
.mobile-brand { display: flex; align-items: center; gap: 12px; margin-bottom: 28px; }
.mobile-brand .brand-copy small { color: #526172; }
.form-content h1 { margin: 0 0 8px; color: #101828; font-size: 30px; line-height: 1.2; }
.form-intro { margin: 0; color: #667085; font-size: 13px; line-height: 1.75; }

.session-card { display: flex; align-items: center; gap: 11px; margin-top: 22px; padding: 12px; border: 1px solid #dce9e7; border-radius: 13px; background: #f7fbfa; }
.session-avatar { width: 34px; height: 34px; flex: 0 0 auto; display: grid; place-items: center; border-radius: 10px; background: var(--accent-soft); color: var(--accent-strong); font-size: 13px; font-weight: 800; }
.session-copy { flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 2px; }
.session-copy small { color: #667085; font-size: 9px; }
.session-copy b { overflow: hidden; color: #344054; font-size: 11px; font-weight: 650; text-overflow: ellipsis; white-space: nowrap; }
.session-card button { min-width: 44px; min-height: 44px; border: 0; padding: 7px 9px; color: var(--accent); background: transparent; font-size: 11px; font-weight: 700; cursor: pointer; }

.login-form { margin-top: 26px; }
.login-form > label, .password-label label { display: block; margin: 0 0 8px; color: #344054; font-size: 12px; font-weight: 700; }
.login-form > .field + label, .password-label { margin-top: 18px; }
.password-label { display: flex; align-items: center; justify-content: space-between; }
.reveal { min-width: 44px; min-height: 44px; border: 0; padding: 3px; color: #667085; background: transparent; font-size: 10px; cursor: pointer; }
.reveal:hover { color: var(--accent); }

.field { min-height: 50px; display: flex; align-items: center; gap: 11px; padding: 0 14px; border: 1px solid #dfe5e9; border-radius: 12px; background: #fff; transition: border-color .18s, box-shadow .18s, background .18s; }
.field svg { width: 18px; height: 18px; flex: 0 0 auto; fill: none; stroke: #7b8794; stroke-width: 1.7; stroke-linecap: round; stroke-linejoin: round; }
.field:focus-within { border-color: var(--accent); box-shadow: 0 0 0 4px rgba(15,118,110,.1); background: #feffff; }
.field:focus-within svg { stroke: var(--accent); }
.field input { width: 100%; min-width: 0; height: 48px; border: 0; outline: 0; color: #101828; background: transparent; font: inherit; font-size: 16px; }
.field input::placeholder { color: #98a2b3; }
.field input:-webkit-autofill { -webkit-text-fill-color: #101828; box-shadow: 0 0 0 40px #fff inset; }

.error-message { margin: 12px 0 0; padding: 10px 12px; border-left: 3px solid #d92d20; border-radius: 7px; color: #912018; background: #fff5f4; font-size: 11px; line-height: 1.6; }
.submit-button { width: 100%; min-height: 50px; margin-top: 20px; border: 0; border-radius: 12px; display: flex; align-items: center; justify-content: center; gap: 9px; color: #fff; background: linear-gradient(135deg, var(--accent), var(--accent-strong)); box-shadow: 0 10px 22px rgba(15,118,110,.18); font-size: 13px; font-weight: 800; letter-spacing: .02em; cursor: pointer; transition: transform .18s, box-shadow .18s, opacity .18s; }
.submit-button:hover:not(:disabled) { transform: translateY(-1px); box-shadow: 0 13px 28px rgba(15,118,110,.24); }
.submit-button:active:not(:disabled) { transform: translateY(0); }
.submit-button:disabled { opacity: .48; cursor: not-allowed; box-shadow: none; }
.submit-button svg { width: 17px; height: 17px; fill: none; stroke: currentColor; stroke-width: 1.8; stroke-linecap: round; stroke-linejoin: round; }
.spinner { width: 15px; height: 15px; border: 2px solid rgba(255,255,255,.35); border-top-color: #fff; border-radius: 50%; animation: spin .75s linear infinite; }
@keyframes spin { to { transform: rotate(360deg); } }

.form-help { margin: 12px 0 0; color: #98a2b3; font-size: 10px; line-height: 1.6; }
.security-note { display: flex; align-items: flex-start; gap: 8px; margin-top: 30px; padding-top: 18px; border-top: 1px solid #edf0f2; color: #7b8794; font-size: 9.5px; line-height: 1.6; }
.security-note svg { width: 15px; height: 15px; flex: 0 0 auto; margin-top: 1px; fill: none; stroke: var(--accent); stroke-width: 1.7; stroke-linecap: round; stroke-linejoin: round; }
@media (min-width: 560px) {
  .login-page { background: var(--accent-soft); }
  .login-shell { border-radius: 24px; background: #fff; box-shadow: 0 16px 48px #1822301a; }
  .form-panel { padding: 36px; }
}

@media (prefers-reduced-motion: reduce) {
  *, *::before, *::after { scroll-behavior: auto !important; transition: none !important; animation-duration: .01ms !important; animation-iteration-count: 1 !important; }
}
</style>

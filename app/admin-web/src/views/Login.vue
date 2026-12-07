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
    await router.replace(typeof route.query.redirect === 'string' ? route.query.redirect : '/admin/')
  } catch (e) {
    err.value = describeError(e)
  } finally {
    busy.value = false
  }
}

async function logout() {
  try { await authApi.logout() } catch {}
  clearSession()
  await router.replace('/admin/login')
}
</script>

<template>
  <main class="login-page admin-login">
    <div class="ambient ambient-a" aria-hidden="true"></div>
    <div class="ambient ambient-b" aria-hidden="true"></div>

    <section class="login-shell" aria-labelledby="login-title">
      <aside class="story-panel">
        <header class="brand">
          <span class="brand-mark" aria-hidden="true">修</span>
          <span class="brand-copy">
            <b>宿舍维修系统</b>
            <small>管理控制台</small>
          </span>
        </header>

        <div class="story-copy">
          <span class="eyebrow"><i></i> OPERATIONS · 管理控制台</span>
          <h1>只审关键例外，<br /><em>每次判断都有依据。</em></h1>
          <p>AI 复核、返修审查与异常处置集中于一个工作台。管理动作有边界，证据与审计记录保持可追溯。</p>
        </div>

        <div class="workflow-card" aria-hidden="true">
          <div class="workflow-head">
            <span class="workflow-no">EX · 例外事项</span>
            <span class="status-pill"><i></i> 待人工复核</span>
          </div>
          <div class="workflow-title">高风险描述需确认处理边界</div>
          <div class="workflow-place">模型建议 · 人工决定 · 仅作审计参考</div>
          <div class="progress-track"><span></span></div>
          <div class="progress-labels"><span>AI 复核</span><span>人工判断</span><span>审计归档</span></div>
        </div>

        <ul class="feature-list" aria-label="管理端主要能力">
          <li><span>01</span><div><b>待办聚焦关键例外</b><small>不中断正常工单流转</small></div></li>
          <li><span>02</span><div><b>AI 结论只作参考</b><small>模型失败不改变工单状态</small></div></li>
          <li><span>03</span><div><b>人员与台账可追溯</b><small>关键动作全程留痕</small></div></li>
        </ul>
      </aside>

      <section class="form-panel">
        <div class="mobile-brand">
          <span class="brand-mark" aria-hidden="true">修</span>
          <span class="brand-copy"><b>宿舍维修系统</b><small>管理控制台</small></span>
        </div>

        <div class="form-content">
          <div class="role-chip"><span></span> 管理员入口</div>
          <h2 id="login-title">进入管理工作台</h2>
          <p class="form-intro">登录后查看在办状态、AI 复核记录和需要人工介入的例外事项。</p>

          <div v-if="existing" class="session-card" role="status">
            <span class="session-avatar" aria-hidden="true">{{ existing.name?.slice(0, 1) || '访' }}</span>
            <span class="session-copy">
              <small>当前已有登录会话</small>
              <b>{{ existing.name }} · {{ roleLabel }}</b>
            </span>
            <button type="button" @click="logout">退出</button>
          </div>

          <form class="login-form" @submit.prevent="login">
            <label for="admin-account">账号</label>
            <div class="field">
              <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M20 21a8 8 0 0 0-16 0M12 13a5 5 0 1 0 0-10 5 5 0 0 0 0 10Z"/></svg>
              <input
                id="admin-account"
                v-model="account"
                name="username"
                autocomplete="username"
                placeholder="请输入管理员账号"
                @input="err = ''"
              />
            </div>

            <div class="password-label">
              <label for="admin-password">口令</label>
              <button type="button" class="reveal" :aria-pressed="showPassword" @click="showPassword = !showPassword">
                {{ showPassword ? '隐藏' : '显示' }}
              </button>
            </div>
            <div class="field">
              <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M7 10V7a5 5 0 0 1 10 0v3M5 10h14v10H5z"/></svg>
              <input
                id="admin-password"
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
              <span>{{ busy ? '正在验证…' : '进入管理端' }}</span>
              <svg v-if="!busy" viewBox="0 0 24 24" aria-hidden="true"><path d="M5 12h14M13 6l6 6-6 6"/></svg>
              <i v-else class="spinner" aria-hidden="true"></i>
            </button>
          </form>

          <p class="form-help">管理员账号由后勤统一分配。若无法登录，请先核对账号与当前口令。</p>
          <div class="security-note">
            <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 3 4 6v5c0 5.4 3.4 8.8 8 10 4.6-1.2 8-4.6 8-10V6l-8-3Z"/><path d="m9 12 2 2 4-4"/></svg>
            <span>管理员身份验证 · 关键判断与人员操作全程留痕</span>
          </div>
        </div>
        <p class="panel-foot">DORM REPAIR · ADMIN CONSOLE</p>
      </section>
    </section>
    <p class="page-note">五邑大学宿舍维修服务 · 管理入口</p>
  </main>
</template>

<style scoped>
.login-page {
  --accent: #1d4ed8;
  --accent-strong: #1e40af;
  --accent-soft: #e6efff;
  --story-bg: #071c38;
  --story-bg-2: #102e56;
  min-width: 320px;
  min-height: 100vh;
  display: grid;
  align-content: center;
  gap: 18px;
  padding: 40px 24px 28px;
  position: relative;
  overflow: hidden;
  color: #182230;
  background:
    radial-gradient(900px 500px at 8% 2%, rgba(96, 165, 250, .16), transparent 60%),
    radial-gradient(700px 440px at 94% 98%, rgba(29, 78, 216, .12), transparent 62%),
    #edf4f6;
}

.ambient { position: absolute; border-radius: 999px; filter: blur(2px); pointer-events: none; }
.ambient-a { width: 300px; height: 300px; right: -150px; top: -160px; border: 1px solid rgba(29, 78, 216, .15); }
.ambient-b { width: 420px; height: 420px; left: -250px; bottom: -260px; background: rgba(96, 165, 250, .06); }

.login-shell {
  width: min(1160px, 100%);
  min-height: min(720px, calc(100vh - 112px));
  margin: 0 auto;
  display: grid;
  grid-template-columns: minmax(0, 1.06fr) minmax(420px, .94fr);
  position: relative;
  overflow: hidden;
  border: 1px solid rgba(255, 255, 255, .8);
  border-radius: 30px;
  background: #fff;
  box-shadow: 0 30px 90px rgba(8, 47, 51, .16), 0 6px 24px rgba(8, 47, 51, .07);
}

.story-panel {
  min-width: 0;
  padding: 38px 42px 34px;
  display: flex;
  flex-direction: column;
  color: #fff;
  background:
    linear-gradient(rgba(255,255,255,.025) 1px, transparent 1px),
    linear-gradient(90deg, rgba(255,255,255,.025) 1px, transparent 1px),
    radial-gradient(500px 280px at 88% 16%, rgba(96, 165, 250, .22), transparent 68%),
    linear-gradient(145deg, var(--story-bg-2), var(--story-bg) 62%);
  background-size: 34px 34px, 34px 34px, auto, auto;
  position: relative;
}
.story-panel::after {
  content: ''; position: absolute; right: -90px; bottom: -130px; width: 340px; height: 340px;
  border: 1px solid rgba(94, 234, 212, .13); border-radius: 50%; box-shadow: 0 0 0 54px rgba(94, 234, 212, .025);
}

.brand { display: flex; align-items: center; gap: 12px; position: relative; z-index: 1; }
.brand-mark {
  width: 42px; height: 42px; flex: 0 0 auto; display: grid; place-items: center;
  border-radius: 13px; color: #071c38; background: linear-gradient(145deg, #bfdbfe, #60a5fa);
  font-size: 19px; font-weight: 900; box-shadow: 0 10px 26px rgba(96, 165, 250, .2), inset 0 1px 0 rgba(255,255,255,.7);
}
.brand-copy { display: flex; flex-direction: column; gap: 2px; }
.brand-copy b { font-size: 15px; letter-spacing: .03em; }
.brand-copy small { color: #a9c5e7; font-size: 11px; letter-spacing: .16em; }

.story-copy { margin-top: clamp(52px, 8vh, 88px); position: relative; z-index: 1; max-width: 520px; }
.eyebrow { display: inline-flex; align-items: center; gap: 8px; color: #bfdbfe; font-size: 10px; font-weight: 800; letter-spacing: .14em; }
.eyebrow i { width: 18px; height: 2px; border-radius: 2px; background: #60a5fa; }
.story-copy h1 { margin: 18px 0 18px; font-size: clamp(38px, 4.2vw, 56px); line-height: 1.12; letter-spacing: -.045em; font-weight: 750; }
.story-copy h1 em { color: #bfdbfe; font-style: normal; }
.story-copy p { margin: 0; max-width: 480px; color: #b8cbe2; font-size: 14px; line-height: 1.85; }

.workflow-card {
  margin-top: 32px; width: min(470px, 100%); padding: 18px 19px;
  border: 1px solid rgba(255,255,255,.12); border-radius: 18px;
  background: rgba(255,255,255,.075); backdrop-filter: blur(10px);
  box-shadow: inset 0 1px 0 rgba(255,255,255,.08);
  position: relative; z-index: 1;
}
.workflow-head { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
.workflow-no { color: #91aed0; font-size: 10px; letter-spacing: .12em; }
.status-pill { display: inline-flex; align-items: center; gap: 6px; padding: 5px 9px; border-radius: 999px; background: rgba(96,165,250,.13); color: #dbeafe; font-size: 10px; font-weight: 700; }
.status-pill i { width: 5px; height: 5px; border-radius: 50%; background: #93c5fd; box-shadow: 0 0 0 4px rgba(147,197,253,.08); }
.workflow-title { margin-top: 14px; font-size: 15px; font-weight: 700; }
.workflow-place { margin-top: 4px; color: #9fb8d4; font-size: 11px; }
.progress-track { height: 4px; margin-top: 16px; border-radius: 999px; background: rgba(255,255,255,.1); overflow: hidden; }
.progress-track span { display: block; width: 82%; height: 100%; border-radius: inherit; background: linear-gradient(90deg, #60a5fa, #dbeafe); }
.progress-labels { display: flex; justify-content: space-between; margin-top: 8px; color: #8fa9c8; font-size: 9px; }

.feature-list { margin: auto 0 0; padding: 28px 0 0; list-style: none; display: grid; gap: 13px; position: relative; z-index: 1; }
.feature-list li { display: flex; align-items: center; gap: 12px; }
.feature-list li > span { width: 28px; height: 28px; display: grid; place-items: center; flex: 0 0 auto; border: 1px solid rgba(147,197,253,.2); border-radius: 8px; color: #93c5fd; font-size: 9px; font-weight: 800; }
.feature-list b, .feature-list small { display: block; }
.feature-list b { font-size: 12px; font-weight: 650; }
.feature-list small { margin-top: 2px; color: #91a9c5; font-size: 10px; }

.form-panel { display: flex; flex-direction: column; min-width: 0; padding: 44px clamp(42px, 5vw, 76px) 30px; background: #fff; }
.mobile-brand { display: none; }
.form-content { width: 100%; max-width: 430px; margin: auto; }
.role-chip { display: inline-flex; align-items: center; gap: 8px; padding: 7px 11px; border-radius: 999px; color: var(--accent); background: var(--accent-soft); font-size: 11px; font-weight: 800; letter-spacing: .04em; }
.role-chip span { width: 6px; height: 6px; border-radius: 50%; background: var(--accent); box-shadow: 0 0 0 4px rgba(29,78,216,.08); }
.form-content h2 { margin: 22px 0 8px; color: #101828; font-size: clamp(30px, 3.2vw, 38px); line-height: 1.2; letter-spacing: -.04em; }
.form-intro { margin: 0; color: #667085; font-size: 13px; line-height: 1.75; }

.session-card { display: flex; align-items: center; gap: 11px; margin-top: 22px; padding: 12px; border: 1px solid #dce5f2; border-radius: 13px; background: #f7f9fd; }
.session-avatar { width: 34px; height: 34px; flex: 0 0 auto; display: grid; place-items: center; border-radius: 10px; background: var(--accent-soft); color: var(--accent-strong); font-size: 13px; font-weight: 800; }
.session-copy { flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 2px; }
.session-copy small { color: #667085; font-size: 9px; }
.session-copy b { overflow: hidden; color: #344054; font-size: 11px; font-weight: 650; text-overflow: ellipsis; white-space: nowrap; }
.session-card button { border: 0; padding: 7px 9px; color: var(--accent); background: transparent; font-size: 11px; font-weight: 700; cursor: pointer; }

.login-form { margin-top: 26px; }
.login-form > label, .password-label label { display: block; margin: 0 0 8px; color: #344054; font-size: 12px; font-weight: 700; }
.login-form > .field + label, .password-label { margin-top: 18px; }
.password-label { display: flex; align-items: center; justify-content: space-between; }
.reveal { border: 0; padding: 3px; color: #667085; background: transparent; font-size: 10px; cursor: pointer; }
.reveal:hover { color: var(--accent); }

.field { min-height: 50px; display: flex; align-items: center; gap: 11px; padding: 0 14px; border: 1px solid #dfe5e9; border-radius: 12px; background: #fff; transition: border-color .18s, box-shadow .18s, background .18s; }
.field svg { width: 18px; height: 18px; flex: 0 0 auto; fill: none; stroke: #7b8794; stroke-width: 1.7; stroke-linecap: round; stroke-linejoin: round; }
.field:focus-within { border-color: var(--accent); box-shadow: 0 0 0 4px rgba(29,78,216,.1); background: #feffff; }
.field:focus-within svg { stroke: var(--accent); }
.field input { width: 100%; min-width: 0; height: 48px; border: 0; outline: 0; color: #101828; background: transparent; font: inherit; font-size: 13px; }
.field input::placeholder { color: #98a2b3; }
.field input:-webkit-autofill { -webkit-text-fill-color: #101828; box-shadow: 0 0 0 40px #fff inset; }

.error-message { margin: 12px 0 0; padding: 10px 12px; border-left: 3px solid #d92d20; border-radius: 7px; color: #912018; background: #fff5f4; font-size: 11px; line-height: 1.6; }
.submit-button { width: 100%; min-height: 50px; margin-top: 20px; border: 0; border-radius: 12px; display: flex; align-items: center; justify-content: center; gap: 9px; color: #fff; background: linear-gradient(135deg, var(--accent), var(--accent-strong)); box-shadow: 0 10px 22px rgba(29,78,216,.18); font-size: 13px; font-weight: 800; letter-spacing: .02em; cursor: pointer; transition: transform .18s, box-shadow .18s, opacity .18s; }
.submit-button:hover:not(:disabled) { transform: translateY(-1px); box-shadow: 0 13px 28px rgba(29,78,216,.24); }
.submit-button:active:not(:disabled) { transform: translateY(0); }
.submit-button:disabled { opacity: .48; cursor: not-allowed; box-shadow: none; }
.submit-button svg { width: 17px; height: 17px; fill: none; stroke: currentColor; stroke-width: 1.8; stroke-linecap: round; stroke-linejoin: round; }
.spinner { width: 15px; height: 15px; border: 2px solid rgba(255,255,255,.35); border-top-color: #fff; border-radius: 50%; animation: spin .75s linear infinite; }
@keyframes spin { to { transform: rotate(360deg); } }

.form-help { margin: 12px 0 0; color: #98a2b3; font-size: 10px; line-height: 1.6; }
.security-note { display: flex; align-items: flex-start; gap: 8px; margin-top: 30px; padding-top: 18px; border-top: 1px solid #edf0f2; color: #7b8794; font-size: 9.5px; line-height: 1.6; }
.security-note svg { width: 15px; height: 15px; flex: 0 0 auto; margin-top: 1px; fill: none; stroke: var(--accent); stroke-width: 1.7; stroke-linecap: round; stroke-linejoin: round; }
.panel-foot { width: 100%; margin: auto 0 0; padding-top: 28px; color: #b3bbc4; font-size: 8.5px; letter-spacing: .16em; text-align: center; }
.page-note { position: relative; margin: 0; color: #7d8c98; font-size: 10px; text-align: center; letter-spacing: .04em; }

button, input { font: inherit; }
button:focus-visible, input:focus-visible { outline: 2px solid var(--accent); outline-offset: 2px; }

@media (max-width: 920px) {
  .login-page { padding: 24px 18px; }
  .login-shell { grid-template-columns: 1fr; width: min(560px, 100%); min-height: auto; }
  .story-panel { min-height: 240px; padding: 28px 30px 24px; }
  .story-copy { margin-top: 34px; }
  .story-copy h1 { margin: 12px 0 10px; font-size: 34px; }
  .story-copy p { max-width: 560px; }
  .workflow-card, .feature-list, .story-panel::after { display: none; }
  .form-panel { padding: 34px 34px 26px; }
  .form-content { max-width: none; margin: 0; }
  .panel-foot { padding-top: 24px; }
}

@media (max-width: 560px) {
  .login-page { display: block; min-height: 100vh; padding: 0; background: #fff; }
  .ambient, .page-note, .story-panel { display: none; }
  .login-shell { width: 100%; min-height: 100vh; border: 0; border-radius: 0; box-shadow: none; }
  .form-panel { min-height: 100vh; padding: max(24px, env(safe-area-inset-top)) 22px max(22px, env(safe-area-inset-bottom)); }
  .mobile-brand { display: flex; align-items: center; gap: 10px; margin-bottom: 40px; }
  .mobile-brand .brand-mark { width: 38px; height: 38px; border-radius: 11px; }
  .mobile-brand .brand-copy b { font-size: 14px; }
  .mobile-brand .brand-copy small { color: #667085; }
  .form-content { margin: auto 0; }
  .form-content h2 { margin-top: 18px; font-size: 32px; }
  .panel-foot { margin-top: 40px; }
}

@media (prefers-reduced-motion: reduce) {
  *, *::before, *::after { scroll-behavior: auto !important; transition: none !important; animation-duration: .01ms !important; animation-iteration-count: 1 !important; }
}
</style>

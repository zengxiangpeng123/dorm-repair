<script setup>
import { useRouter } from 'vue-router'
import { userOf } from '../api/session'

const router = useRouter()
const hasSession = !!userOf()

function start () {
  router.replace(hasSession ? '/student' : '/student/login')
}
</script>

<template>
  <main class="welcome">
    <div class="photo" aria-hidden="true"></div>
    <div class="shade" aria-hidden="true"></div>
    <div class="content">
      <header class="brand">
        <span class="mark" aria-hidden="true">智</span>
        <div><b>智居报修</b><small>校园宿舍维修服务</small></div>
      </header>
      <section class="hero">
        <span class="tag"><i aria-hidden="true"></i>校园后勤 · 学生端</span>
        <h1>报修不排队，<br />进度随时看</h1>
        <div class="trust" aria-label="服务特点">
          <span>身份匹配</span><span>进度通知</span><span>现场留证</span>
        </div>
        <button type="button" class="start" @click="start">开始使用</button>
        <router-link class="skip" to="/student/login">已有账号，直接登录</router-link>
      </section>
      <section class="guide" aria-label="报修流程简介">
        <div><b>1</b><span>四步填写报修</span></div>
        <div><b>2</b><span>师傅上门留证</span></div>
        <div><b>3</b><span>验收或申请返修</span></div>
      </section>
    </div>
  </main>
</template>

<style scoped>
.welcome { position: relative; min-height: 100dvh; overflow: hidden; background: #f7f4ec; color: var(--ink); }
.photo {
  position: absolute; inset: 0;
  background: var(--navy) url('../assets/repair_hero_wide.jpg') 62% 30% / cover;
  transform: scale(1.04);
  animation: enter 760ms cubic-bezier(.2,.7,.2,1) both;
}
.shade {
  position: absolute; inset: 0;
  background:
    linear-gradient(180deg, rgba(10,32,27,.82) 0%, rgba(10,32,27,.28) 30%, rgba(247,244,236,.04) 56%, rgba(247,244,236,.94) 78%, #f7f4ec 100%),
    linear-gradient(90deg, rgba(10,32,27,.42), transparent 55%);
}
.content {
  position: relative; z-index: 1; min-height: 100dvh;
  display: flex; flex-direction: column; padding: max(20px, env(safe-area-inset-top)) 22px max(22px, env(safe-area-inset-bottom));
  animation: rise 520ms 80ms cubic-bezier(.2,.7,.2,1) both;
}
.brand { display: flex; align-items: center; gap: 10px; color: #fff; }
.brand .mark { display: grid; place-items: center; width: 40px; height: 40px; border-radius: 12px; background: rgba(255,253,248,.96); color: var(--accent); font-weight: 800; font-size: 20px; }
.brand b { display: block; font-size: 18px; }
.brand small { display: block; font-size: 11px; color: rgba(255,255,255,.75); }
.hero { margin-top: auto; padding-top: 38vh; }
.tag { display: inline-flex; align-items: center; gap: 7px; padding: 6px 10px; border-radius: 999px; background: rgba(10,32,27,.72); color: #fff; font-size: 12px; font-weight: 600; }
.tag i { width: 7px; height: 7px; border-radius: 50%; background: #4ade80; }
h1 { margin: 16px 0 14px; font-size: clamp(2rem, 9.5vw, 2.375rem); line-height: 1.2; letter-spacing: -0.01em; color: var(--ink); }
.trust { display: flex; flex-wrap: wrap; gap: 8px; margin-bottom: 24px; }
.trust span { padding: 8px 9px; border-radius: 9px; background: color-mix(in srgb, var(--accent) 10%, #fff); color: var(--accent); font-size: 12px; font-weight: 600; }
.start { width: 100%; min-height: 52px; border: 0; border-radius: 12px; background: var(--accent); color: #fff; font-size: 16px; font-weight: 700; box-shadow: 0 12px 26px color-mix(in srgb, var(--accent) 26%, transparent); }
.skip { display: block; text-align: center; padding: 14px 0 4px; color: var(--accent); font-size: 14px; font-weight: 600; text-decoration: none; }
.guide { display: grid; grid-template-columns: repeat(3, 1fr); gap: 8px; margin-top: 18px; padding-top: 14px; border-top: 1px solid rgba(23,35,31,.08); }
.guide div { display: flex; align-items: center; gap: 6px; font-size: 12px; color: var(--ink-2); }
.guide b { display: grid; place-items: center; width: 18px; height: 18px; border-radius: 50%; background: var(--accent); color: #fff; font-size: 11px; flex: none; }
@keyframes enter { from { opacity: .25; transform: scale(1.08); } to { opacity: 1; transform: scale(1.04); } }
@keyframes rise { from { opacity: 0; transform: translateY(18px); } to { opacity: 1; transform: translateY(0); } }
@media (min-width: 620px) {
  .welcome { display: grid; place-items: center; background: #edf1f4; padding: 24px; }
  .photo { position: relative; inset: auto; width: min(430px, 100%); height: 760px; border-radius: 24px; position: absolute; }
  .shade { position: absolute; inset: auto; width: min(430px, calc(100% - 48px)); height: 760px; border-radius: 24px; }
  .content { width: min(430px, 100%); min-height: 760px; max-height: 760px; border-radius: 24px; }
  .hero { padding-top: 300px; }
}
</style>

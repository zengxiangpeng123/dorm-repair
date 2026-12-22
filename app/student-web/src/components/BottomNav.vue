<script setup>
import { nextTick, ref } from 'vue'
import { useRoute } from 'vue-router'

defineProps({ role: String })
const route = useRoute()

const ICONS = {
  home: 'M3 10.5 12 3l9 7.5V21H3z',
  list: 'M4 6h16M4 12h16M4 18h10',
  plus: 'M12 5v14M5 12h14',
  wrench: 'M21 6a6 6 0 0 1-8 8L6 21a2 2 0 0 1-3-3l7-7a6 6 0 0 1 8-8l-4 4 3 3z',
  stairs: 'M4 19h5v-4h5v-4h5V7',
  box: 'M4 8h16v12H4zM4 8l8-4 8 4',
  monitor: 'M3 5h18v11H3zM8 20h8',
  info: 'M12 8h.01M11 12h1v5h1M21 12a9 9 0 1 1-18 0 9 9 0 1 1 18 0'
}

const items = [
  { to: '/student', label: '首页', icon: 'home', match: (p) => p.replace(/\/$/, '') === '/student' },
  { to: '/student/list', label: '我的报修', icon: 'list', match: (p) => p.startsWith('/student/list') || p.startsWith('/student/detail') },
  { to: '/student/new', label: '报修', icon: 'plus', match: (p) => p.startsWith('/student/new') },
  { to: '#help', label: '说明', icon: 'info', match: () => false, sheet: true }
]

const help = ref(false)
const helpPanel = ref(null)
const trigger = ref(null)

async function openHelp (event) {
  trigger.value = event.currentTarget
  help.value = true
  await nextTick()
  helpPanel.value?.showModal()
}

function closeHelp () {
  help.value = false
  trigger.value?.focus()
}

</script>

<template>
  <nav class="bottom-nav" aria-label="底部导航">
    <template v-for="it in items" :key="it.to">
      <a v-if="it.sheet" href="#help" aria-haspopup="dialog" @click.prevent="openHelp">
        <span class="icon"><svg viewBox="0 0 24 24" aria-hidden="true"><path :d="ICONS.info" /></svg></span>
        说明
      </a>
      <router-link v-else :to="it.to" :aria-current="it.match(route.path) ? 'page' : undefined" :class="{ on: it.match(route.path) }">
        <span class="icon"><svg viewBox="0 0 24 24" aria-hidden="true"><path :d="ICONS[it.icon]" /></svg></span>
        {{ it.label }}
      </router-link>
    </template>
  </nav>

  <dialog v-if="help" id="help" ref="helpPanel" aria-labelledby="help-title" @close="closeHelp" @click.self="helpPanel.close()">
    <article>
      <header><h2 id="help-title">报修说明</h2><button autofocus aria-label="关闭说明" @click="helpPanel.close()">关闭</button></header>
      <h3>照片与描述</h3>上传现场照片，说明故障和方便上门的时段。系统会根据描述判断类型和紧急程度。
      <h3>查进度</h3>提交后工单自动进入本楼队列。打开「我的报修」查看派工和到门记录。
      <h3>验收提醒</h3>请在详情标注的期限内验收。超时可能自动验收，归档后工单只读。
      <h3>撤销</h3>师傅到门前可直接撤销，维修中需提交申请并等待管理员审批。
      <h3>返修</h3>验收时可申请返修。管理员批准后生成关联返修单，原单历史保留。
    </article>
  </dialog>

</template>

<style scoped>
.bottom-nav { background: #fffefa; border-color: #ebeae5; }
.bottom-nav a.on { background: transparent; }
.icon { display: grid; place-items: center; width: 56px; height: 28px; border-radius: 18px; }
.on .icon { background: color-mix(in srgb, var(--accent) 11%, white); }
.icon svg { stroke: currentColor; stroke-width: 1.9; stroke-linecap: round; stroke-linejoin: round; fill: none; }

dialog { border: 0; padding: 0; border-radius: 18px; max-height: 80dvh; width: min(90%, 400px); color: var(--ink-2); }
dialog::backdrop { background: #0d203982; }
article { background: #f8f7f2; padding: 20px; font-size: var(--body-size); line-height: 1.65; }
header { display: flex; justify-content: space-between; align-items: center; }
h2, h3 { font-size: 18px; color: var(--ink); margin: 0; }
h3 { margin: 16px 0 6px; border-top: 1px solid #dedfd9; padding-top: 14px; font-size: 16px; color: var(--accent); }
button { border: 0; background: transparent; color: var(--accent); min-height: 44px; min-width: 52px; }
</style>

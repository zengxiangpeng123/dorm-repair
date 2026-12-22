<script setup>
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
  { to: '/worker', label: '工作台', icon: 'home', match: (p) => p.replace(/\/$/, '') === '/worker' },
  { to: '/worker/building', label: '本楼', icon: 'stairs', match: (p) => p.startsWith('/worker/building') },
  { to: '/worker/task', label: '任务', icon: 'wrench', match: (p) => p.startsWith('/worker/task') },
  { to: '/worker/parts', label: '等配件', icon: 'box', match: (p) => p.startsWith('/worker/parts') }
]

</script>

<template>
  <nav class="bottom-nav" aria-label="底部导航">
    <template v-for="it in items" :key="it.to">
      <router-link :to="it.to" :aria-current="it.match(route.path) ? 'page' : undefined" :class="{ on: it.match(route.path) }">
        <span class="icon"><svg viewBox="0 0 24 24" aria-hidden="true"><path :d="ICONS[it.icon]" /></svg></span>
        {{ it.label }}
      </router-link>
    </template>
  </nav>

</template>

<style scoped>
.bottom-nav { background: #fffefa; border-color: #ebeae5; }
.bottom-nav a.on { background: transparent; }
.icon { display: grid; place-items: center; width: 56px; height: 28px; border-radius: 18px; }
.on .icon { background: color-mix(in srgb, var(--accent) 11%, white); }
.icon svg { stroke: currentColor; stroke-width: 1.9; stroke-linecap: round; stroke-linejoin: round; fill: none; }
</style>

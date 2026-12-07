<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'

const props = defineProps({ role: { type: String, default: 'student' } })
const route = useRoute()
const router = useRouter()

const ICONS = {
  home: 'M3 10.5 12 3l9 7.5V21H3z',
  list: 'M4 6h16M4 12h16M4 18h10',
  plus: 'M12 5v14M5 12h14',
  wrench: 'M14 7a4 4 0 1 0 5 5L9 22l-3-3 10-10z',
  stairs: 'M4 19h5v-4h5v-4h5V7',
  box: 'M4 8h16v12H4zM4 8l8-4 8 4',
  monitor: 'M3 5h18v11H3zM8 20h8',
  info: 'M12 8h.01M11 12h1v5h1'
}

const items = computed(() => {
  return [
    { to: '/worker', label: '工作台', icon: 'home', match: (p) => p === '/worker' },
    { to: '/worker/building', label: '本楼', icon: 'stairs', match: (p) => p.startsWith('/worker/building') },
    { to: '/worker/task', label: '开工', icon: 'wrench', match: (p) => p.startsWith('/worker/task') },
    { to: '/worker/parts', label: '等配件', icon: 'box', match: (p) => p.startsWith('/worker/parts') }
  ]
})

function go (it) {
  router.push(it.to)
}
</script>

<template>
  <nav class="bottom-nav">
    <a
      v-for="it in items" :key="it.to" href="#"
      :class="{ on: it.match(route.path), cta: it.cta }"
      @click.prevent="go(it)"
    >
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">
        <path :d="ICONS[it.icon]" />
      </svg>
      <span>{{ it.label }}</span>
    </a>
  </nav>

</template>

<style scoped>
.bottom-nav a.cta {
  margin: -18px 6px 0;
  border-radius: 16px;
  background: var(--navy);
  color: #fff;
  box-shadow: var(--sh-md);
}
.bottom-nav a.cta span { color: #fff; }
.bottom-nav a.cta svg { width: 22px; height: 22px; }</style>

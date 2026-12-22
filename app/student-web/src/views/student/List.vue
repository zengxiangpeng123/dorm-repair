<script setup>
import { ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import BottomNav from '../../components/BottomNav.vue'
import StatusPill from '../../components/StatusPill.vue'
import { studentApi } from '../../api/orders'
import { describeError } from '../../api/request'
import { parseAt } from '../../constants/timers'
import { shortLeft } from '../../constants/status'

import { userOf } from '../../api/session'

const me = userOf()
const route = useRoute()
const router = useRouter()
const rows = ref([])
const total = ref(0)
const page = ref(1)
const tab = ref('ACTIVE')
const hasMore = ref(false)
const loading = ref(true)
const err = ref('')
let requestNumber = 0

const tabs = [
  { key: 'ACTIVE', label: '进行中' },
  { key: 'DONE', label: '已结束' },
  { key: 'ALL', label: '全部' }
]

function timing (order) {
  const deadline = parseAt(order.nextAt)
  if (deadline === null || order.status !== 'DONE') return ''
  return '归档 ' + shortLeft(deadline - Date.now())
}

async function load () {
  const version = ++requestNumber
  loading.value = true
  err.value = ''
  try {
    const result = await studentApi.myOrders(tab.value, { page: page.value, pageSize: 20, view: 'summary' })
    if (version !== requestNumber) return
    rows.value = result.items
    total.value = result.total
    hasMore.value = result.hasMore
  } catch (e) {
    if (version !== requestNumber) return
    err.value = describeError(e)
    rows.value = []
    total.value = 0
    hasMore.value = false
  } finally {
    if (version === requestNumber) loading.value = false
  }
}

function navigate (targetTab, targetPage) {
  router.push({ query: { tab: targetTab, page: targetPage } })
}

watch(() => [route.query.tab, route.query.page], ([segment, value]) => {
  tab.value = tabs.some((item) => item.key === segment) ? segment : 'ACTIVE'
  const number = Number(value)
  page.value = Number.isSafeInteger(number) && number >= 1 && number <= 2147483647 ? number : 1
  load()
}, { immediate: true })
</script>

<template>
  <header class="top">
    <h1>我的报修</h1>
    <router-link to="/student/new">＋ 发起报修</router-link>
  </header>
  <main class="body">
    <div class="profile">
      <span>{{ me.name?.slice(0, 1) || '学' }}</span>
      <div><strong>{{ me.name }}</strong><small>{{ me.building }} · {{ me.room }} 室</small></div>
      <div class="total"><b>{{ loading ? '…' : total }}</b> 单</div>
    </div>
    <div class="seg">
      <button v-for="t in tabs" :key="t.key" :aria-pressed="tab === t.key" :class="{ on: tab === t.key }" @click="navigate(t.key, 1)">
        {{ t.label }}
      </button>
    </div>

    <p v-if="loading" role="status">正在加载报修</p>
    <div v-else-if="err" class="err" role="alert">{{ err }} <button @click="load">重试</button></div>

    <div v-else style="margin-top: 12px">
      <router-link
        v-for="o in rows" :key="o.no" class="ticket" :data-st="o.status"
        :to="`/student/detail/${o.no}`"
      >
        <div class="tx">
          <div class="r1"><strong>{{ o.desc }}</strong><StatusPill :status="o.status" /></div>
          <div class="place">{{ o.building }} · {{ o.floor }}F · {{ o.room }} 室　{{ o.category }}</div>
          <small>{{ o.no }}</small>
          <div class="link"><span>{{ timing(o) || (['DONE','CLOSED','CANCELLED'].includes(o.status) ? '查看记录' : '查看进度') }}</span><span aria-hidden="true">›</span></div>
        </div>
      </router-link>
      <div v-if="page > 1 || hasMore" class="pagination">
        <button :disabled="page === 1" @click="navigate(tab, page - 1)">上一页</button>
        <span>第 {{ page }} 页</span>
        <button :disabled="!hasMore" @click="navigate(tab, page + 1)">下一页</button>
      </div>

      <div v-if="!loading && !rows.length" class="card empty">
        {{ tab === 'DONE' ? '还没有完工的报修' : '这一栏是空的' }}
      </div>
    </div>
  </main>

  <BottomNav role="student" />
</template>

<style scoped>
.top a, .link { display: flex; align-items: center; color: var(--accent); font-weight: 650; font-size: 14px; min-height: 44px; }
.profile { display: flex; align-items: center; gap: 14px; border-radius: 18px; padding: 18px; background: #fffefa; margin-bottom: 16px; }
.profile > span { display: grid; place-items: center; width: 46px; height: 46px; border-radius: 50%; background: #e3efeb; color: var(--accent); font-weight: bold; }
.profile strong { font-size: 18px; }
.total { margin-left: auto; color: var(--ink-2); font-size: 14px; }
.total b { font-size: 24px; color: var(--accent); }
small, .place { color: var(--ink-2); display: block; margin-top: 5px; font-size: 13px; }
.seg button { min-height: 44px; }
.body .ticket { display: block; padding: 18px 16px 4px; margin-bottom: 12px; color: inherit; text-decoration: none; }
.ticket::before { display: none; }
.ticket .tx .r1 { display: flex; align-items: start; justify-content: space-between; flex-wrap: nowrap; gap: 12px; }
.r1 strong { font-size: 17px; line-height: 1.5; display: -webkit-box; overflow: hidden; -webkit-line-clamp: 2; -webkit-box-orient: vertical; }
.link, .pagination { display: flex; justify-content: space-between; align-items: center; margin-top: 14px; }
.link { border-top: 1px solid #eceae5; }
.link span:last-child { font-size: 22px; }
.pagination button { min-height: 44px; padding: 8px 14px; border: 1px solid var(--line); border-radius: 10px; background: #fffefa; }
</style>

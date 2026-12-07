<script setup>
import { ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import BottomNav from '../../components/BottomNav.vue'
import StatusPill from '../../components/StatusPill.vue'
import { studentApi } from '../../api/orders'
import { describeError } from '../../api/request'
import { parseAt } from '../../constants/timers'
import { shortLeft } from '../../constants/status'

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
  <header class="top"><b>我的报修</b><span class="tiny muted">当前共 {{ total }} 单</span></header>

  <div class="body">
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
          <div class="r1">
            <b>{{ o.building }} {{ o.floor }}F-{{ o.room }}</b>
            <StatusPill :status="o.status" />
          </div>
          <div class="r2">{{ o.desc }}</div>
          <div class="r3">
            {{ o.no }} · {{ o.category }}
          </div>
          <div v-if="timing(o)" class="r4">{{ timing(o) }}</div>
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
  </div>

  <BottomNav role="student" />
</template>

<style scoped>
.ticket { color: inherit; text-decoration: none; }
.pagination { display: flex; align-items: center; justify-content: space-between; margin-block: 12px; }
.pagination button { min-height: 44px; }

.top { display: flex; align-items: center; justify-content: space-between; padding: 13px 16px 10px; font-size: 16px; }
.err { color: var(--danger); font-size: 13px; }
.r1 { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
.r1 b { font-size: 14px; }
.r2 {
  font-size: 12.5px; color: var(--ink-2); margin: 4px 0 3px;
  overflow: hidden; display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical;
}
.r3 { font-size: 11px; color: var(--ink-3); font-variant-numeric: tabular-nums; }
.r4 {
  margin-top: 7px; padding-top: 7px; border-top: 1px dashed var(--line);
  font-size: 11.5px; color: var(--orange); font-variant-numeric: tabular-nums;
}
</style>

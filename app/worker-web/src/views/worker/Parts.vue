<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import BottomNav from '../../components/BottomNav.vue'
import TaskPhoto from '../../components/TaskPhoto.vue'
import StatusPill from '../../components/StatusPill.vue'
import { workerApi } from '../../api/orders'
import { describeError } from '../../api/request'

const router = useRouter()
const list = ref([])
const meta = ref(null)
const loading = ref(true)
const err = ref('')

const budgetLine = computed(() => meta.value?.budgetLine ?? 200)
const over = (o) => Number(o.partsAmount) > budgetLine.value

async function load () {
  loading.value = true
  err.value = ''
  try {
    const [t, m] = await Promise.all([workerApi.workerTodo(), workerApi.meta()])
    list.value = (t.buildings || [])
      .flatMap((b) => b.orders || [])
      .filter((o) => o.status === 'PARTS')
    meta.value = m
    err.value = ''
  } catch (e) {
    err.value = describeError(e)
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<template>
  <header class="top">
    <button class="back" aria-label="工作台" @click="router.push('/worker')">←</button>
    <h1>等配件</h1>
    <span class="muted tiny">{{ list.length }} 单</span>
  </header>
  <main class="body">
    <p v-if="err" class="err" role="alert">{{ err }} <button @click="load">重试</button></p>
    <p v-else-if="loading" role="status">正在查询配件…</p>
    <div v-if="meta" class="budget">
      <div><span>待到货工单</span><b>{{ list.length }} 单</b></div>
      <div><span>超预算</span><b>{{ list.filter(over).length }} 单</b></div>
      <div><span>预算线</span><b>¥{{ budgetLine }}</b></div>
    </div>
    <article v-for="o in list" :key="o.no" class="card">
      <div class="entry">
        <TaskPhoto :order="o" />
        <div><strong>{{ o.building }} · {{ o.room }} 室</strong><small>{{ o.floor }}F · {{ o.category }}</small></div>
        <StatusPill status="PARTS" />
      </div>
      <div class="line"><b>{{ o.partsName || '配件' }}</b><b :class="{ hot: over(o) }">{{ o.partsAmount != null && o.partsAmount !== '' ? '¥' + o.partsAmount : '金额待确认' }}</b></div>
      <div class="line"><span>预计到货</span><span>{{ o.partsEta || '待确认' }}</span></div>
      <div v-if="over(o)" class="note" data-tone="warn" style="margin-top: 10px">
        ¥{{ o.partsAmount }} 超过 {{ budgetLine }} 元预算线，这单在管理端「超预算采购」清单里。
      </div>
      <footer><small>{{ o.no }}</small><router-link :to="`/worker/task/${o.no}`">任务详情　›</router-link></footer>
    </article>

    <div v-if="!err && !loading && !list.length" class="card empty">
      暂无待件工单。管理员确认到货后，工单会返回任务队列。
    </div>

    <div class="note" style="margin-top: 12px">
      <b>配件到货后如何继续维修</b><br />
      超过预算线的配件会进入管理端例外清单。管理员确认到货后，工单返回队列，紧急程度保持不变。
    </div>
  </main>

  <BottomNav role="worker" />
</template>

<style scoped>
.budget { display: grid; grid-template-columns: repeat(3,1fr); text-align: center; background: var(--navy); color: white; padding: 20px 6px; border-radius: 18px; margin-bottom: 18px; }
.budget span { font-size: 13px; }
.budget b { font-size: 20px; display: block; margin-top: 6px; }
.budget div + div { border-left: 1px solid #ffffff33; }
.entry { display: grid; grid-template-columns: auto 1fr auto; align-items: center; gap: 10px; padding-bottom: 14px; border-bottom: 1px solid var(--line); }
small { display: block; color: var(--ink-2); margin-top: 4px; font-size: 13px; }
.line, footer { display: flex; align-items: center; justify-content: space-between; gap: 12px; margin-top: 12px; font-size: 14px; }
.line b { font-size: 17px; }
.hot, footer a { color: var(--accent); }
footer { border-top: 1px solid var(--line); }
footer a { display: flex; align-items: center; min-height: 44px; font-weight: 650; }
.body article.card { padding-bottom: 4px; }
</style>

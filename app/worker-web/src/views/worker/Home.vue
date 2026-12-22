<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import BottomNav from '../../components/BottomNav.vue'
import LevelPill from '../../components/LevelPill.vue'
import ProtectedImage from '../../components/ProtectedImage.vue'
import StatusPill from '../../components/StatusPill.vue'
import { workerApi } from '../../api/orders'
import { userOf } from '../../api/session'
import { describeError } from '../../api/request'
import { shortWindow, shortLeft } from '../../constants/status'
import { timersOf } from '../../constants/timers'

import water from '../../assets/category_water.jpg'
import appliance from '../../assets/category_appliance.jpg'
import furniture from '../../assets/category_furniture.jpg'

const categoryImages = { 给排水: water, 电器: appliance, 门窗家具: furniture }
const router = useRouter()
const me = userOf()
const todo = ref(null)
const meta = ref(null)
const loading = ref(true)
const err = ref('')

const ORDER = { REPAIRING: 0, ASSIGNED: 1, PARTS: 2, PENDING: 3 }
const hasCancelRequest = (o) => (o.events || []).some((e) => e.event === 'CANCEL_REQUEST')

const buildings = computed(() => todo.value?.buildings || [])
const summary = computed(() => todo.value?.summary || { todo: 0, repairing: 0, parts: 0 })
const main = computed(() => buildings.value[0] || null)
const arrived = computed(() => !!main.value?.arrived && main.value.orders.some((o) => o.arriveAt))

const queue = computed(() => {
  const list = [...(main.value?.orders || [])]
  return list.sort((a, b) => (ORDER[a.status] ?? 9) - (ORDER[b.status] ?? 9) || b.floor - a.floor)
})
const next = computed(() => queue.value[0] || null)

const doneCount = computed(() => main.value?.progress?.done ?? 0)
const photo = computed(() => next.value?.photosBefore?.find(src => src && !src.startsWith('demo://')))
const action = computed(() => {
  if (next.value?.status === 'REPAIRING') return '继续维修'
  if (next.value?.status === 'ASSIGNED' && !next.value.arriveAt) return '到门打卡'
  return '查看任务'
})

const stayed = computed(() => {
  if (!next.value) return ''
  const t = timersOf(next.value, meta.value)
  return t.stayedMs ? shortLeft(t.stayedMs) : ''
})

async function load () {
  loading.value = true
  try {
    const [t, m] = await Promise.all([workerApi.workerTodo(), workerApi.meta()])
    todo.value = t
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
  <main class="home-page">
    <header class="bar">
      <span class="avatar" aria-hidden="true">{{ me.name?.slice(0, 1) }}</span>
      <div class="identity"><h1>{{ me.name }}</h1><small>{{ me.team }} · {{ main?.buildingName || me.building || '待分配楼栋' }}</small></div>
      <span v-if="main" class="badge">{{ arrived ? '已在楼内' : '还没进楼' }}</span>
    </header>
    <div v-if="err" role="alert" class="notice error">{{ err }}<button :disabled="loading" @click="load">重试</button></div>
    <p v-else-if="loading" class="notice" role="status">正在加载本楼任务…</p>
    <template v-else>
      <section v-if="next" class="next">
        <div class="scene" aria-hidden="true">
          <ProtectedImage v-if="photo" :src="photo" alt="现场照片" />
          <img v-else-if="categoryImages[next.category]" :src="categoryImages[next.category]" alt="" />
        </div>
        <div class="row"><b>下一单</b><LevelPill :level="next.level" /><StatusPill :status="next.status" /></div>
        <h2>{{ next.building }} · {{ next.room }} 室 <span>{{ next.floor }}F</span></h2>
        <strong class="summary-text">{{ next.desc }}</strong>
        <div class="visit">
          <svg width="16" height="16" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2" fill="none" aria-hidden="true"><circle cx="12" cy="12" r="9"/><path d="M12 6v6l4 2"/></svg>
          {{ shortWindow(next.window) || '全天' }} · {{ next.studentName }}
        </div>
        <p>{{ next.category }}<template v-if="stayed"> · 已停留 {{ stayed }}</template> · {{ next.no }}</p>
        <p v-if="next.riskReviewPending" class="warning">安全风险待核实</p>
        <p v-if="hasCancelRequest(next)" class="warning">学生申请撤销，等待管理员决定</p>
        <button class="go" @click="router.push('/worker/task/' + next.no)">{{ action }} <i class="chevron" /></button>
      </section>
      <section v-else class="notice">
        <h2>本楼暂无待处理任务</h2>
        <router-link class="go" to="/worker/task">查看任务</router-link>
      </section>
      <section class="tally" aria-label="任务统计">
        <div><b>{{ summary.todo }}</b>待我上门</div>
        <div><b>{{ summary.repairing }}</b>正在修</div>
        <div><b>{{ summary.parts }}</b>等配件</div>
        <div><b>{{ doneCount }}</b>本楼已完</div>
      </section>
      <div class="bar heading">
        <h2>本楼其他任务 · {{ Math.max(queue.length - 1, 0) }}</h2>
        <router-link :to="{ path: '/worker/building', query: arrived ? {} : { building: main?.buildingId } }">
          {{ arrived ? '看本楼清单' : '选择到门工单' }}<i class="chevron" />
        </router-link>
      </div>
      <router-link v-for="o in queue.slice(1)" :key="o.no" class="task" :to="'/worker/task/' + o.no">
        <b class="time">{{ shortWindow(o.window).replace(' ', '\n') || '全天' }}</b>
        <div class="detail">
          <b>{{ o.floor }}F · {{ o.room }} 室</b>
          <p class="summary-text">{{ o.desc }}</p>
          <small>{{ o.category }} · {{ o.level }}</small>
          <p v-if="hasCancelRequest(o)" class="cancel">学生申请撤销，等待管理员决定</p>
        </div>
        <StatusPill :status="o.status" />
      </router-link>
      <p class="tip">请在本楼清单中勾选实际到门的工单，确认后学生才能看到到门记录。</p>
    </template>
  </main>
  <BottomNav role="worker" />
</template>

<style scoped>
.home-page { padding-inline: 18px; }
header { padding: max(18px, env(safe-area-inset-top)) 0; }
.avatar { display: grid; place-content: center; width: 46px; height: 46px; border-radius: 50%; color: white; font-size: 20px; font-weight: 700; background: var(--navy); }
.identity { flex: 1; margin-left: 4px; }
h1 { font-size: 20px; }
.badge { color: var(--navy); background: #e6edf4; border-radius: 7px; padding: 6px 9px; font-size: 13px; font-weight: 600; }
.next { position: relative; isolation: isolate; border-radius: 24px; padding: 20px; box-shadow: 0 12px 30px rgba(18,41,75,.18); overflow: hidden; background: var(--navy); color: white; }
.scene { position: absolute; inset: 0; z-index: -1; background: var(--navy-2); }
.scene::after { content: ''; position: absolute; inset: 0; background: linear-gradient(90deg, #102845 6%, #12294be0 42%, #12294b55 95%), linear-gradient(0deg, #102845, transparent 82%); }
.scene img { display: block; margin-left: auto; width: 82%; height: 100%; object-fit: cover; mask-image: linear-gradient(90deg, transparent, black 36%); }
.next .row { flex-wrap: wrap; }
.next h2 { font-size: 1.875rem; margin: 14px 0 10px; }
.next h2 span { font-size: 16px; }
.next strong { font-size: 17px; }
.visit { display: flex; align-items: center; gap: 6px; margin: 9px 0; }
.next p { font-size: 13px; color: #e8effc; }
.next .warning { margin-top: 6px; color: #ffdaa8; font-weight: 600; }
.home-page .go { margin-top: 15px; min-height: 50px; width: 100%; display: flex; justify-content: center; align-items: center; gap: 8px; font-size: 16px; font-weight: 700; border-radius: 14px; background: #fffefa; color: var(--navy); border: 0; }
.go .chevron { color: var(--accent); }
.tally { display: grid; grid-template-columns: repeat(4, 1fr); margin: 16px 0; padding: 12px 0; background: #fffefa; border-radius: 17px; color: var(--ink-2); font-size: 13px; text-align: center; }
.tally div + div { border-left: 1px solid var(--line); }
.tally b { display: block; font-size: 20px; color: var(--navy); }
h2 { font-size: 17px; }
.task { display: grid; grid-template-columns: 84px minmax(0,1fr) auto; gap: 10px; align-items: center; border-bottom: 1px solid #e1e1dc; padding: 14px 0; }
.time { white-space: pre-line; color: var(--navy); font-size: 13px; font-variant-numeric: tabular-nums; }
.detail b { font-size: 16px; }
.detail p, .tip { color: var(--ink-2); }
.detail .cancel { color: var(--warn); }
.tip { margin: 16px 0; font-size: 13px; }
@media (max-width: 359px) { .home-page { padding-inline: 12px; } .next { padding: 16px; } .task { grid-template-columns: 60px minmax(0,1fr) auto; } }
</style>

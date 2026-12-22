<script setup>
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import BottomNav from '../../components/BottomNav.vue'
import TaskPhoto from '../../components/TaskPhoto.vue'
import StatusPill from '../../components/StatusPill.vue'
import { workerApi } from '../../api/orders'
import { userOf } from '../../api/session'
import { describeError } from '../../api/request'
import { WALK_STATUS, shortWindow } from '../../constants/status'

const router = useRouter()
const route = useRoute()
const me = userOf()
const buildingId = computed(() => typeof route.query.building === 'string' ? route.query.building : me?.building)
const board = ref(null)
const meta = ref(null)
const loading = ref(true)
const err = ref('')
const busy = ref(false)
const result = ref(null)
const selected = ref([])

const all = computed(() => (board.value?.floors || []).flatMap((f) => f.orders || []))
const mine = (order) => order.workerId === me?.id
const canArrive = (order) => mine(order) && order.status === 'ASSIGNED'
const arrived = computed(() => all.value.some((order) => mine(order) && order.arriveAt))
const candidates = computed(() => all.value.filter(canArrive))
// 只列要上楼的；等验收、返修的单不用跑腿，别塞进清单让人白爬楼
const floors = computed(() =>
  (board.value?.floors || [])
    .map((f) => ({ floor: f.floor, orders: (f.orders || []).filter((o) => WALK_STATUS.includes(o.status)) }))
    .filter((f) => f.orders.length)
)
const other = computed(() => all.value.filter((o) => !WALK_STATUS.includes(o.status)).length)
const count = computed(() => floors.value.reduce((n, f) => n + f.orders.length, 0))

let requestId = 0
async function load () {
  const id = ++requestId
  loading.value = true
  err.value = ''
  try {
    const m = meta.value || await workerApi.meta()
    if (id !== requestId) return
    meta.value = m
    const b = m.buildings.find((x) => x.id === buildingId.value)
    if (!b) throw new Error('账号没有配置负责楼栋')
    const data = await workerApi.board(b.id, b.floors)
    if (id !== requestId) return
    board.value = data
    selected.value = selected.value.filter((no) => candidates.value.some((order) => order.no === no))
  } catch (e) {
    if (id === requestId) err.value = describeError(e)
  } finally {
    if (id === requestId) loading.value = false
  }
}

async function arriveBatch () {
  const targets = candidates.value.filter((order) => selected.value.includes(order.no))
  if (!targets.length || busy.value) return
  busy.value = true
  err.value = ''
  try {
    const selection = Object.fromEntries(targets.map((order) => [order.no, order.version]))
    result.value = await workerApi.arriveBuilding(buildingId.value, { selection })
    await load()
  } catch (e) {
    err.value = describeError(e)
  } finally {
    busy.value = false
  }
}

watch(buildingId, () => {
  board.value = null
  selected.value = []
  result.value = null
  load()
}, { immediate: true })
</script>

<template>
  <header class="top">
    <button class="back" aria-label="工作台" @click="router.push('/worker')">←</button>
    <h1>{{ board?.buildingName || '本楼' }} · 任务清单</h1>
    <small class="muted">{{ count }} 单</small>
  </header>
  <main class="body has-dock">
    <p v-if="err" class="err" role="alert">{{ err }} <button :disabled="busy" @click="load">重试</button></p>
    <p v-if="loading" role="status">正在读取楼栋任务…</p>
    <div v-else-if="board" class="route">
      <b>{{ arrived ? '已在楼内' : '待到门' }}</b>
      <span>{{ candidates.length ? '到门后勾选实际到访的工单' : '暂无需要打卡的工单' }}</span>
      <div v-if="floors.length" class="floors">
        <a v-for="f in floors" :key="f.floor" :href="'#floor-' + f.floor">{{ f.floor }}F · {{ f.orders.length }} 单</a>
      </div>
    </div>

    <section v-if="result" class="note" role="status">
      到门 {{ result.ok.length }} 单，已到门 {{ result.skipped.length }} 单，未成功 {{ result.failed.length }} 单
      <ul v-if="result.failed.length">
        <li v-for="no in result.failed" :key="no">{{ no }} · {{ result.failureReasons[no] }}</li>
      </ul>
    </section>

    <section v-for="f in floors" :id="'floor-' + f.floor" :key="f.floor">
      <h2>{{ f.floor }} 楼 <small>{{ f.orders.length }} 单</small></h2>
      <article v-for="o in f.orders" :key="o.no" class="card" :class="{ picked: selected.includes(o.no) }">
        <div class="entry">
          <TaskPhoto :order="o" />
          <div><strong>{{ o.room }} 室</strong><small>{{ o.studentName }} · {{ shortWindow(o.window) || '全天' }}</small></div>
          <StatusPill :status="o.status" />
        </div>
        <p>{{ o.desc }}</p>
        <small>{{ o.category }} · {{ o.no }}</small>
        <footer v-if="mine(o)">
          <label v-if="canArrive(o)"><input v-model="selected" type="checkbox" :value="o.no"
            :aria-label="`选择 ${o.room} 室工单 ${o.no}`" :disabled="busy" />本次到门</label>
          <span v-else>{{ o.arriveAt ? '已到门' : '无需打卡' }}</span>
          <router-link :to="`/worker/task/${o.no}`">查看任务　›</router-link>
        </footer>
      </article>
    </section>

    <div v-if="board?.emptyFloors?.length" class="empty-mini">
      {{ board.emptyFloors.map((n) => n + 'F').join('、') }} 暂无任务
    </div>
    <div v-if="other" class="tiny muted" style="margin-top: 10px">
      另有 {{ other }} 单在等学生验收或返修，不用上楼。
    </div>
    <div v-if="!loading && !err && !count" class="card empty">本楼暂无待上门任务。</div>
  </main>

  <div class="dock">
    <button v-if="candidates.length" class="dbtn primary" :disabled="busy || loading || !selected.length" @click="arriveBatch">
      {{ busy ? '打卡中…' : `确认到门（${selected.length} 单）` }}
    </button>
    <button v-else class="dbtn" @click="router.push('/worker')">回工作台</button>
  </div>

  <BottomNav role="worker" />
</template>

<style scoped>
.route { background: var(--navy); color: white; padding: 18px; border-radius: 18px; }
.route b { display: block; font-size: 20px; margin-bottom: 4px; }
.route span, footer, p { font-size: 14px; }
.floors { display: flex; gap: 8px; flex-wrap: wrap; margin-top: 14px; }
.floors a, footer a { text-decoration: none; }
.floors a { display: grid; place-items: center; min-height: 44px; padding: 0 12px; border-radius: 10px; background: #ffffff1a; font-size: 14px; color: white; }
section { scroll-margin-top: 12px; }
h2 { margin: 20px 0 10px; font-size: 19px; }
h2 small { margin-left: 6px; }
small, .empty-mini { display: block; font-size: 13px; color: var(--ink-2); font-weight: 400; margin-top: 4px; }
h2 small { display: inline; }
.empty-mini { margin-top: 16px; }
.body article.card { padding-bottom: 4px; }
.body article.picked { border-color: var(--accent); background: #fff8f3; }
.entry { display: grid; grid-template-columns: auto 1fr auto; gap: 10px; align-items: center; }
strong { font-size: 18px; }
p { margin: 12px 0 6px; line-height: 1.6; }
footer { display: flex; align-items: center; justify-content: space-between; border-top: 1px solid var(--line); margin-top: 12px; }
label, footer a { display: flex; align-items: center; gap: 8px; min-height: 48px; cursor: pointer; }
input { width: 21px; height: 21px; margin: 0; accent-color: var(--accent); }
footer a { font-weight: 650; color: var(--accent); }
</style>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import BottomNav from '../../components/BottomNav.vue'
import Plate from '../../components/Plate.vue'
import StatusPill from '../../components/StatusPill.vue'
import { workerApi } from '../../api/orders'
import { userOf } from '../../api/session'
import { describeError } from '../../api/request'
import { shortWindow, shortLeft } from '../../constants/status'
import { timersOf } from '../../constants/timers'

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
const totalCount = computed(() => main.value?.progress?.total ?? 0)

const stayed = computed(() => {
  if (!next.value) return ''
  const t = timersOf(next.value, meta.value)
  return t.stayedMs ? shortLeft(t.stayedMs) : ''
})

async function load () {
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
  <header class="worktop">
    <div class="who">
      <div>
        <div class="name">{{ me.name }}</div>
        <div class="team">{{ me.team }} · 负责{{ main?.buildingName || me.building || '待分配楼栋' }}</div>
      </div>
      <div class="badge">{{ arrived ? '已在楼内' : '还没进楼' }}</div>
    </div>
  </header>

  <div class="body has-dock">
    <p v-if="err" class="err">{{ err }}</p>

    <div v-if="next" class="card next">
      <div class="between">
        <span class="tiny muted">当前优先任务</span>
        <StatusPill :status="next.status" />
      </div>
      <div class="nx">
        <Plate :room="next.room" :floor="next.floor" :status="next.status" large />
        <div class="nx-tx">
          <div class="nx-r">{{ next.building }} {{ next.floor }}F-{{ next.room }}</div>
          <div class="nx-d">{{ next.desc }}</div>
          <div class="nx-m">
            {{ next.studentName }} · {{ shortWindow(next.window) || '全天' }}
            <template v-if="stayed"> · 已停留 {{ stayed }}</template>
          </div>
        </div>
      </div>
      <button class="go" @click="router.push(`/worker/task/${next.no}`)">
        {{ next.status === 'REPAIRING' ? '继续维修' : next.status === 'ASSIGNED' ? '到门打卡' : '查看任务' }}
      </button>
    </div>

    <div v-else-if="!loading" class="card empty">
      本楼暂无待处理任务。
    </div>

    <div class="tally card" aria-label="任务统计">
      <div><div class="n num">{{ summary.todo }}</div><div class="k">待我上门</div></div>
      <div><div class="n num">{{ summary.repairing }}</div><div class="k">正在修</div></div>
      <div><div class="n num">{{ summary.parts }}</div><div class="k">等配件</div></div>
      <div><div class="n num">{{ doneCount }}</div><div class="k">本楼已完</div></div>
    </div>

    <div class="section-title" v-if="queue.length > 1">本楼还有 {{ queue.length - 1 }} 单</div>
    <router-link
      v-for="o in queue.slice(1)" :key="o.no" class="ticket" :data-st="o.status"
      :to="`/worker/task/${o.no}`"
    >
      <Plate :room="o.room" :floor="o.floor" :status="o.status" />
      <div class="tx">
        <div class="r1">
          <b>{{ o.floor }}F-{{ o.room }}</b>
          <StatusPill :status="o.status" />
        </div>
        <div class="r2">{{ o.desc }}</div>
        <div class="r3">{{ o.category }} · {{ o.level }} · {{ shortWindow(o.window) || '全天' }}</div>
        <div v-if="hasCancelRequest(o)" class="tiny" style="color: var(--orange); margin-top: 3px">学生申请撤销，等管理员定</div>
      </div>
    </router-link>
    <div class="tip" data-tone="info">
      进入本楼清单后，勾选本次实际到门的工单。学生只会看到已确认到门的那几单。
    </div>
  </div>

  <div class="dock">
    <button v-if="!arrived" class="dbtn primary" :disabled="!main"
            @click="router.push({ path: '/worker/building', query: { building: main?.buildingId } })">
      {{ `选择到门工单 · ${main?.buildingName || '本楼'}` }}
    </button>
    <button v-else class="dbtn" @click="router.push('/worker/building')">看本楼清单</button>
  </div>



  <BottomNav role="worker" />
</template>

<style scoped>
.ticket { color: inherit; text-decoration: none; }
.tally { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 6px; text-align: center; }
.tally .n { font-size: 20px; font-weight: 700; }
.tally .k { font-size: 11px; }

.worktop { background: var(--navy); color: #fff; padding: 16px 16px 18px; }
.badge { font-size: 11px; padding: 4px 9px; border-radius: 999px; background: rgba(255,255,255,.14); }
.err { color: var(--danger); font-size: 13px; }
.next { border-radius: 14px; box-shadow: var(--sh-md); }
.nx { display: flex; gap: 12px; align-items: center; margin: 9px 0 12px; }
.nx-tx { min-width: 0; }
.nx-r { font-size: 17px; font-weight: 700; }
.nx-d {
  font-size: 12.5px; color: var(--ink-2); margin: 3px 0 4px;
  overflow: hidden; display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical;
}
.nx-m { font-size: 11.5px; color: var(--ink-3); }
.go {
  width: 100%; height: 44px; border: 0; border-radius: 11px; background: var(--orange);
  color: #fff; font-size: 15px; font-weight: 650;
}
.ticket { align-items: center; }
.r1 { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
.r1 b { font-size: 14px; }
.r2 {
  font-size: 12.5px; color: var(--ink-2); margin: 3px 0 3px;
  overflow: hidden; display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical;
}
.r3 { font-size: 11px; color: var(--ink-3); }
.dock {
  position: fixed; left: 10px; right: 10px; bottom: calc(var(--nav-h) + 10px + env(safe-area-inset-bottom, 0px));
  max-width: 410px; margin: 0 auto; padding: 9px; background: #fff;
  border-radius: 14px; box-shadow: var(--sh-md); z-index: 20;
}
.dbtn { width: 100%; height: 46px; border-radius: 11px; border: 1px solid var(--line); background: #fff; font-size: 15px; font-weight: 650; }
.dbtn.primary { background: var(--navy); border-color: var(--navy); color: #fff; }
.tip {
  margin: 0 16px 12px; padding: 10px 12px; border-radius: 10px; font-size: 12px; line-height: 1.6;
  background: #eff4ff; border: 1px solid #d1e0ff; color: #1a3fa8;
}
</style>

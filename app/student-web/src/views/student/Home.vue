<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import water from '../../assets/category_water.jpg'
import door from '../../assets/category_door.jpg'
import furniture from '../../assets/category_furniture.jpg'
import appliance from '../../assets/category_appliance.jpg'
import BottomNav from '../../components/BottomNav.vue'
import StatusPill from '../../components/StatusPill.vue'
import LevelPill from '../../components/LevelPill.vue'
import { studentApi } from '../../api/orders'
import { userOf } from '../../api/session'
import { timersOf } from '../../constants/timers'
import { shortWindow, shortLeft, steps } from '../../constants/status'

const meta = ref(null)
const shortcuts = computed(() => {
  const categories = meta.value?.categories || []
  return [
    { name: '给排水', image: water, category: '给排水' },
    { name: '门锁', image: door, category: '门窗家具' },
    { name: '家具', image: furniture, category: '门窗家具' },
    { name: '电器', image: appliance, category: '电器' }
  ].filter(item => categories.includes(item.category))
})
const me = userOf()
const active = ref([])
const current = computed(() => active.value[0] || null)
const total = ref(0)
const building = computed(() => meta.value?.buildings?.find(b => b.id === me.building)?.name || me.building)
// 列表可能只返回申请与驳回事件，详情才有 reworkReview 对象。
const awaitingReview = computed(() => {
  const o = current.value
  if (o?.status !== 'VERIFYING') return false
  if (o.reworkReview) return o.reworkReview.status === 'PENDING'
  const review = o.events?.filter(e => ['REWORK_REQUEST', 'REWORK_REJECTED'].includes(e.event)).at(-1)
  return o.verifyPaused || o.waitingReason === 'REWORK_REVIEW_PENDING' || review?.event === 'REWORK_REQUEST'
})
const nextStep = computed(() => {
  const o = current.value
  if (o.cancelRequestAt || o.cancelRequest) return '撤销申请待管理员处理'
  if (awaitingReview.value) return '返修申请待管理员审查'
  if (o.riskReviewPending) return '安全风险待核实'
  return {
    PENDING: '等待系统派工',
    ASSIGNED: o.arriveAt ? '师傅已到门' : (o.workerName || '维修师傅') + ' 已接到派工',
    REPAIRING: '师傅正在维修',
    PARTS: '等待配件到货',
    VERIFYING: '请核对完工记录并验收',
    REWORKING: '查看关联返修单'
  }[o.status] || '查看工单详情'
})
const recent = ref([])
const loading = ref(true)
const err = ref('')
let timer = null

const stepList = computed(() => (current.value ? steps(current.value) : []))

const countdown = computed(() => {
  if (!current.value || awaitingReview.value) return ''
  const t = current.value.timers || timersOf(current.value, meta.value)
  if (t.t1) return '验收剩余 ' + shortLeft(t.t1.leftMs)
  if (t.t2) return '归档剩余 ' + shortLeft(t.t2.leftMs)
  return ''
})

let fetching = false
async function load () {
  if (fetching) return
  fetching = true
  loading.value = true
  try {
    const [a, all] = await Promise.all([studentApi.myOrders('ACTIVE', { pageSize: 50 }), studentApi.myOrders('ALL', { pageSize: 50 })])
    active.value = a.items || []
    total.value = a.total ?? active.value.length
    recent.value = (all.items || []).filter(o => o.no !== current.value?.no).slice(0, 4)
    err.value = ''
  } catch (e) {
    err.value = e.message || '加载失败'
  } finally {
    fetching = false
    loading.value = false
  }
}


onMounted(() => {
  studentApi.meta().then(data => { meta.value = data }).catch(() => { meta.value = null })
  load()
  timer = setInterval(load, 30000)
})
onUnmounted(() => clearInterval(timer))
</script>


<template>
  <main class="home-page">
    <header class="bar">
      <span class="brand" aria-hidden="true">智</span>
      <div class="identity"><b>智居报修</b><small>{{ building }} · {{ me.room }} 室</small></div>
      <router-link class="new" to="/student/new">＋ 发起报修</router-link>
    </header>
    <section class="banner">
      <span>学生服务</span>
      <h1>你好，{{ me.name }}</h1>
      <p v-if="err">工单刷新失败</p>
      <p v-else-if="current">你有 {{ total }} 张在办工单</p>
      <p v-else>{{ loading ? '正在查询工单…' : '宿舍设施有问题？在这里报修' }}</p>
    </section>
    <div v-if="err" role="alert" class="notice error">{{ err }}<button :disabled="loading" @click="load">重试</button></div>
    <router-link v-if="current" class="card current" :to="'/student/detail/' + current.no">
      <div class="bar">
        <span class="row"><StatusPill :status="current.status" /><LevelPill :level="current.level" /></span>
        <small>{{ current.no }}</small>
      </div>
      <h2 class="summary-text">{{ current.desc }}</h2>
      <small>{{ current.location || current.room }} · {{ current.category }}</small>
      <div class="next">
        <svg width="17" height="17" viewBox="0 0 24 24" aria-hidden="true" stroke="currentColor" stroke-width="2" fill="none"><circle cx="12" cy="12" r="9"/><path d="M12 6v6l4 2"/></svg>
        {{ nextStep }}
        <strong v-if="countdown">{{ countdown }}</strong>
        <span v-else-if="['PENDING', 'ASSIGNED'].includes(current.status) && current.window">· {{ shortWindow(current.window) }}</span>
      </div>
      <div class="steps">
        <span v-for="step in stepList" :key="step.label" :data-state="step.state"
              :aria-current="step.state === 'now' ? 'step' : undefined">{{ step.label }}</span>
      </div>
      <div class="bar progress">查看进度<i class="chevron" /></div>
    </router-link>
    <div v-else-if="!err" class="card current" role="status">
      <h2>{{ loading ? '正在加载报修记录…' : '当前没有在办报修' }}</h2>
      <router-link class="start" to="/student/new">发起报修</router-link>
    </div>
    <section v-if="shortcuts.length">
      <div class="bar heading"><h2>常用报修</h2><router-link to="/student/new">其他故障<i class="chevron" /></router-link></div>
      <div class="services">
        <router-link v-for="item in shortcuts" :key="item.name" :to="{ path: '/student/new', query: { hint: item.name } }">
          <img :src="item.image" alt="" />{{ item.name }}
        </router-link>
      </div>
    </section>
    <section v-if="recent.length">
      <div class="bar heading"><h2>最近工单</h2><router-link to="/student/list">查看全部<i class="chevron" /></router-link></div>
      <router-link v-for="o in recent" :key="o.no" class="recent" :to="'/student/detail/' + o.no">
        <div><b class="summary-text">{{ o.desc }}</b>
          <small>{{ o.location || o.room }} · {{ o.category }} · {{ o.level }} · {{ o.statusAt?.slice(5, 16) }}</small>
        </div>
        <StatusPill :status="o.status" />
      </router-link>
    </section>
  </main>
  <BottomNav role="student" />
</template>

<style scoped>
.home-page { padding-inline: 20px; }
header { padding: max(16px, env(safe-area-inset-top)) 0 14px; }
.brand { display: grid; place-items: center; width: 38px; height: 38px; border-radius: 11px; font-size: 19px; font-weight: 700; background: var(--accent); color: white; }
.identity { flex: 1; font-size: 16px; }
small { display: block; }
.bar .new { color: var(--accent); }
.banner {
  margin: 0 -4px; padding: 22px 20px 44px; border-radius: 22px; min-height: 208px; color: white;
  background: linear-gradient(95deg, #0a3a35f5, #0f766ed6 46%, #0f766e26 90%), var(--navy) url('../../assets/repair_hero_wide.jpg') 58% center / cover;
}
.banner span { display: inline-block; font-size: 13px; font-weight: 600; padding: 4px 10px; border-radius: 6px; background: #ffffff24; }
.banner h1 { max-width: 78%; margin: 18px 0 6px; font-size: var(--title-size); }
.home-page .current, .notice { display: block; margin-top: -26px; background: #fffefa; box-shadow: 0 9px 22px #1529431a; border: 1px solid #e6e4dd; }
.notice + .current { margin-top: 14px; }
h2 { font-size: 17px; }
.current h2 { margin: 12px 0 4px; font-size: 18px; }
.next { display: flex; gap: 5px; align-items: center; flex-wrap: wrap; color: #145750; background: #e6f2ef; width: fit-content; padding: 8px; border-radius: 9px; margin-block: 12px; font-size: 13px; }
.steps { display: grid; grid-template-columns: repeat(5,1fr); gap: 3px; text-align: center; font-size: var(--caption-size); color: var(--ink-2); }
.steps span { border-top: 3px solid var(--line); padding-top: 5px; }
.steps [data-state=done] { border-color: var(--accent); }
.steps [data-state=now] { font-weight: 700; color: var(--navy); border-color: var(--orange); }
.progress { color: var(--accent); font-weight: 700; margin-top: 14px; }
.current .start { display: grid; place-items: center; margin-top: 14px; min-height: 48px; color: white; background: var(--navy); border-radius: 12px; }
.heading { margin: 16px 0 4px; }
.services { display: grid; grid-template-columns: repeat(4, minmax(0,1fr)); gap: 8px; }
.services a { text-align: center; padding: 6px 6px 8px; background: #fffefa; border-radius: 14px; border: 1px solid var(--line); font-weight: 600; transition: transform 120ms ease; }
.services a:active { transform: scale(.985); }
.services img { display: block; width: 100%; aspect-ratio: 1.15; object-fit: cover; border-radius: 9px; margin-bottom: 6px; }
.recent { display: flex; gap: 8px; align-items: center; justify-content: space-between; padding: 13px 0; border-bottom: 1px solid #e2e3de; }
.recent b { font-size: 15px; margin-bottom: 4px; }
@media (max-width: 359px) { .home-page { padding-inline: 14px; } .banner { min-height: 180px; } }
</style>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import StatusPill from '../../components/StatusPill.vue'
import LevelPill from '../../components/LevelPill.vue'
import ProtectedImage from '../../components/ProtectedImage.vue'
import { adminApi } from '../../api/orders'
import { aiSettingsApi } from '../../api/ai'
import { describeError } from '../../api/request'
import { shortLeft, STATUS } from '../../constants/status'
import { timersOf } from '../../constants/timers'
import People from './People.vue'
import ModelSettings from './ModelSettings.vue'
import AdminAssistant from '../../components/AdminAssistant.vue'
import dashboardIcon from '../../assets/admin-icons/dashboard.png'
import tasksIcon from '../../assets/admin-icons/tasks.png'
import operationsIcon from '../../assets/admin-icons/operations.png'
import ledgersIcon from '../../assets/admin-icons/ledgers.png'
import peopleIcon from '../../assets/admin-icons/people.png'
import modelIcon from '../../assets/admin-icons/model.png'

const route = useRoute()
const router = useRouter()
const peoplePanel = ref(null)
const settingsPanel = ref(null)
const section = computed(() => {
  const tab = String(route.query.tab || '')
  return ['people', 'settings', 'tasks', 'operations', 'ledgers'].includes(tab) ? tab : 'dashboard'
})
const dash = ref(null)
const ex = ref(null)
const orders = ref([])
const cfg = ref(null)
const aiRuntime = ref(null)
const meta = ref(null)
const reviews = ref({ items: [], total: 0 })
const aiReviews = ref({ items: [], total: 0, page: 1, pageSize: 50, hasMore: false })
const riskItems = ref([])
const riskError = ref('')
const riskLoading = ref(true)
const riskSelection = ref(null)
const riskReason = ref('')
const riskBusy = ref(false)
const reviewSel = ref(null)
const reviewDecision = ref('APPROVE')
const reviewReason = ref('')
const err = ref('')
const busy = ref('')
const exceptionKind = ref('ALL')
const cfgDraft = ref({})
const assistantOpen = ref(false)
const sectionIcons = {
  dashboard: dashboardIcon,
  tasks: tasksIcon,
  operations: operationsIcon,
  ledgers: ledgersIcon,
  people: peopleIcon,
  settings: modelIcon
}

const taskTotal = computed(() => (
  riskItems.value.length + (reviews.value?.total || 0) + (ex.value?.total || 0)
))
const activeCount = computed(() => active.value.length)
const buildingCount = computed(() => (dash.value?.byBuilding || []).length)
const sectionMeta = computed(() => {
  const now = new Date().toLocaleTimeString('zh-CN', { hour12: false })
  return {
    dashboard: {
      group: '运营工作台',
      title: '监测台',
      hint: `在办 ${dash.value?.active ?? '—'} 单 · 待办 ${taskTotal.value} 项 · 数据更新 ${now}`
    },
    tasks: {
      group: '处置中心',
      title: '待办中心',
      hint: `AI 风险 ${riskItems.value.length} 项 · 返修审查 ${reviews.value?.total || 0} 项 · 例外 ${ex.value?.total || 0} 项`
    },
    operations: {
      group: '处置中心',
      title: '工单运行',
      hint: `在办 ${active.value.length} 单 · 待归档 ${dash.value?.pendingArchive ?? '—'} 单 · 只读观察正常流转`
    },
    ledgers: {
      group: '基础资料',
      title: '台账与参数',
      hint: `楼栋 ${buildingCount.value} 个 · 规则口径与可调参数集中维护`
    },
    people: {
      group: '组织管理',
      title: '人员管理',
      hint: '账号、角色与启停状态 · 关键操作全程留痕'
    },
    settings: {
      group: '系统设置',
      title: '模型设置',
      hint: 'Agnes 模型、密钥与降级策略 · 保存后立即生效'
    }
  }[section.value]
})
const pageTitle = computed(() => sectionMeta.value.title)
const pageHint = computed(() => sectionMeta.value.hint)
const pageGroup = computed(() => sectionMeta.value.group)
const pageIcon = computed(() => sectionIcons[section.value] || dashboardIcon)

function openSection (next) {
  const valid = ['dashboard', 'tasks', 'operations', 'ledgers', 'people', 'settings']
  if (!valid.includes(next)) return
  const target = next === 'dashboard'
    ? { path: '/admin/' }
    : { path: '/admin/', query: { tab: next } }
  const currentTab = String(route.query.tab || '')
  const targetTab = String(target.query?.tab || '')
  if (next === section.value && currentTab === targetTab) return
  router.push(target)
}

async function refreshCurrent () {
  if (section.value === 'people') await peoplePanel.value?.load()
  else if (section.value === 'settings') await settingsPanel.value?.load()
  else await refresh()
}

const kindLabel = computed(() => {
  const m = {}
  for (const k of meta.value?.exceptionKinds || []) m[k.code] = k.label
  return m
})
const visibleExceptions = computed(() => (ex.value?.items || []).filter(
  (item) => exceptionKind.value === 'ALL' || item.kind === exceptionKind.value
))
const active = computed(() => orders.value.filter((o) => !['DONE', 'CLOSED', 'CANCELLED'].includes(o.status)))
const archive = computed(() => orders.value.filter((o) => ['DONE', 'CLOSED'].includes(o.status)).slice(0, 6))

function leftOf (o) {
  const t = timersOf(o, meta.value)
  const one = t.t1 || t.t2
  if (!one) return ''
  return `${t.t1 ? 'T1' : 'T2'} ${shortLeft(one.leftMs)}`
}

function manualCount (o) {
  return (o.events || []).filter((e) => e.manual === 1).length
}

async function loadRisk () {
  riskLoading.value = true
  riskError.value = ''
  try {
    const result = await adminApi.riskReviews()
    riskItems.value = result.items
  } catch (e) {
    riskError.value = describeError(e)
  } finally {
    riskLoading.value = false
  }
}

function openRisk (item) {
  riskSelection.value = item
  riskReason.value = ''
  riskError.value = ''
}

async function decideRisk (decision) {
  const item = riskSelection.value
  if (!item || riskBusy.value || !riskReason.value.trim()) return
  riskBusy.value = true
  riskError.value = ''
  try {
    await adminApi.decideRiskReview(item.id, {
      decision, reason: riskReason.value.trim(), orderVersion: item.orderVersion
    })
    riskSelection.value = null
    riskReason.value = ''
    await Promise.all([loadRisk(), load()])
  } catch (e) {
    if (e.status === 409) {
      await loadRisk()
      riskSelection.value = riskItems.value.find((row) => row.id === item.id) ?? null
    }
    riskError.value = describeError(e)
  } finally {
    riskBusy.value = false
  }
}

async function refresh () {
  await Promise.all([load(), loadRisk()])
}

async function load () {
  try {
    const [d, e, o, c, m, rv, ar, air] = await Promise.all([
      adminApi.dashboard(),
      adminApi.exceptions(),
      adminApi.list({ pageSize: 200 }),
      adminApi.config(),
      adminApi.meta(),
      adminApi.reworkReviews(),
      adminApi.aiReviews(1, 50),
      aiSettingsApi.get()
    ])
    dash.value = d
    ex.value = e
    orders.value = o.items || o || []
    cfg.value = c
    cfgDraft.value = { budgetLine: c.budgetLine, verifyHours: c.verifyHours, archiveDays: c.archiveDays }
    meta.value = m
    reviews.value = rv || { items: [], total: 0 }
    aiReviews.value = ar || { items: [], total: 0, page: 1, pageSize: 50, hasMore: false }
    aiRuntime.value = air || null
    err.value = ''
  } catch (e2) {
    err.value = describeError(e2)
  }
}

async function saveCfg () {
  busy.value = 'cfg'
  err.value = ''
  try {
    cfg.value = await adminApi.saveConfig(cfgDraft.value)
    await load()
  } catch (e) {
    err.value = describeError(e)
  } finally {
    busy.value = ''
  }
}

async function assignPendingBuilding (buildingId) {
  busy.value = 'assign-' + buildingId
  err.value = ''
  try {
    const result = await adminApi.assignBuilding(buildingId)
    keeper.value = `${buildingId} 批量派工：成功 ${result.ok?.length || 0} 单，失败 ${result.failed?.length || 0} 单，跳过 ${result.skipped?.length || 0} 单`
    window.clearTimeout(keeperTimer)
    keeperTimer = window.setTimeout(() => { keeper.value = '' }, 5000)
    await load()
  } catch (e) {
    err.value = describeError(e)
  } finally {
    busy.value = ''
  }
}

async function partsArrived (item) {
  busy.value = 'parts-' + item.no
  err.value = ''
  try {
    await adminApi.partsArrived(item.no, { version: item.version })
    keeper.value = `${item.no} 配件已确认到货，工单已回到待派工`
    window.clearTimeout(keeperTimer)
    keeperTimer = window.setTimeout(() => { keeper.value = '' }, 4000)
    await load()
  } catch (e) {
    err.value = describeError(e)
    if (e.status === 409) await load()
  } finally {
    busy.value = ''
  }
}

const cancelSel = ref(null)
const cancelReason = ref('')

function openCancel (item) {
  cancelSel.value = item
  cancelReason.value = ''
}

async function submitCancel () {
  if (!cancelSel.value || cancelReason.value.trim().length < 2) return
  busy.value = 'cancel-' + cancelSel.value.no
  err.value = ''
  try {
    const no = cancelSel.value.no
    await adminApi.adminCancel(no, {
      version: cancelSel.value.version,
      reason: cancelReason.value.trim()
    })
    cancelSel.value = null
    keeper.value = `${no} 已批准撤销`
    window.clearTimeout(keeperTimer)
    keeperTimer = window.setTimeout(() => { keeper.value = '' }, 4000)
    await load()
  } catch (e) {
    err.value = describeError(e)
    if (e.status === 409) await load()
  } finally {
    busy.value = ''
  }
}

function openReview (item, decision) {
  reviewSel.value = item
  reviewDecision.value = decision
  reviewReason.value = ''
}

async function submitReview () {
  if (!reviewSel.value || reviewReason.value.trim().length < 2) return
  busy.value = 'review-' + reviewSel.value.id
  err.value = ''
  try {
    const decidedNo = reviewSel.value.no
    const decision = reviewDecision.value
    const result = await adminApi.reworkReview(decidedNo, {
      version: reviewSel.value.version,
      decision,
      reason: reviewReason.value.trim()
    })
    reviewSel.value = null
    reviewReason.value = ''
    keeper.value = decision === 'APPROVE'
      ? `审查通过：已生成 ${result.reworkOrder?.no || '返修单'}`
      : `申请已驳回：${decidedNo} 继续验收/归档`
    window.clearTimeout(keeperTimer)
    keeperTimer = window.setTimeout(() => { keeper.value = '' }, 5000)
    await load()
  } catch (e2) {
    err.value = describeError(e2)
    if (e2.status === 409) await load()
  } finally {
    busy.value = ''
  }
}

function keep (item) {
  busy.value = ''
  window.setTimeout(() => {}, 0)
  alertKeeper(item)
}
const keeper = ref('')
function alertKeeper (item) {
  keeper.value = `${item.no} 先不动，等师傅报完工再看过`
  window.clearTimeout(keeperTimer)
  keeperTimer = window.setTimeout(() => { keeper.value = '' }, 2600)
}
let keeperTimer = null

onMounted(refresh)
</script>

<template>
  <div class="desk admin-shell">
    <aside class="desk-side admin-sidebar">
      <div class="brand">
        <div class="logo">修</div>
        <div class="brand-copy">
          <div class="bt">宿舍维修系统</div>
          <div class="bs">后勤维修部 · 管理控制台</div>
        </div>
      </div>
      <div class="service-state"><i aria-hidden="true"></i><span>运营服务正常</span></div>

      <nav class="admin-nav" aria-label="管理端功能导航">
        <div class="nav-group">
          <span class="nav-group-label">WORKSPACE</span>
          <button type="button" class="nav-item" aria-label="监测台" :aria-current="section === 'dashboard' ? 'page' : undefined" :class="{ on: section === 'dashboard' }" @click="openSection('dashboard')">
            <img class="nav-icon generated-nav-icon" :src="dashboardIcon" alt="" aria-hidden="true" />
            <span class="nav-copy"><b>监测台</b><small>运行概览</small></span>
          </button>
        </div>

        <div class="nav-group">
          <span class="nav-group-label">OPERATIONS</span>
          <button type="button" class="nav-item" aria-label="待办中心" :aria-current="section === 'tasks' ? 'page' : undefined" :class="{ on: section === 'tasks' }" @click="openSection('tasks')">
            <img class="nav-icon generated-nav-icon" :src="tasksIcon" alt="" aria-hidden="true" />
            <span class="nav-copy"><b>待办中心</b><small>风险 · 返修 · 例外</small></span>
            <span v-if="taskTotal" class="nav-count" aria-hidden="true">{{ taskTotal }}</span>
          </button>
          <button type="button" class="nav-item" aria-label="工单运行" :aria-current="section === 'operations' ? 'page' : undefined" :class="{ on: section === 'operations' }" @click="openSection('operations')">
            <img class="nav-icon generated-nav-icon" :src="operationsIcon" alt="" aria-hidden="true" />
            <span class="nav-copy"><b>工单运行</b><small>在办 · 计时 · 归档</small></span>
          </button>
        </div>

        <div class="nav-group">
          <span class="nav-group-label">GOVERNANCE</span>
          <button type="button" class="nav-item" aria-label="台账与参数" :aria-current="section === 'ledgers' ? 'page' : undefined" :class="{ on: section === 'ledgers' }" @click="openSection('ledgers')">
            <img class="nav-icon generated-nav-icon" :src="ledgersIcon" alt="" aria-hidden="true" />
            <span class="nav-copy"><b>台账与参数</b><small>楼栋 · 规则 · 配置</small></span>
          </button>
          <button type="button" class="nav-item" aria-label="人员管理" :aria-current="section === 'people' ? 'page' : undefined" :class="{ on: section === 'people' }" @click="openSection('people')">
            <img class="nav-icon generated-nav-icon" :src="peopleIcon" alt="" aria-hidden="true" />
            <span class="nav-copy"><b>人员管理</b><small>账号 · 角色 · 状态</small></span>
          </button>
        </div>

        <div class="nav-group">
          <span class="nav-group-label">SYSTEM</span>
          <button type="button" class="nav-item" aria-label="模型设置" :aria-current="section === 'settings' ? 'page' : undefined" :class="{ on: section === 'settings' }" @click="openSection('settings')">
            <img class="nav-icon generated-nav-icon" :src="modelIcon" alt="" aria-hidden="true" />
            <span class="nav-copy"><b>模型设置</b><small>Agnes · 密钥 · 降级</small></span>
          </button>
        </div>
      </nav>

      <div class="side-standards">
        <span>CONTROL RULE</span>
        <b>只审关键例外</b>
        <small>正常工单不催办、不改道。模型只提供建议，人工决定仍会留痕。</small>
      </div>
      <div class="side-foot">9 个状态 · 14 条转移<br />管理动作进入审计记录</div>
    </aside>

    <main class="desk-main">
      <header class="desk-top module-topbar">
        <div class="top-title">
          <span class="page-symbol" aria-hidden="true"><img :src="pageIcon" alt="" /></span>
          <div class="top-title-copy">
            <div class="breadcrumb" aria-label="当前位置"><span>管理端</span><i>/</i><span>{{ pageGroup }}</span><i>/</i><b>{{ pageTitle }}</b></div>
            <h1>{{ pageTitle }}</h1>
            <p>{{ pageHint }}</p>
          </div>
        </div>
        <div class="sp" />
        <div class="top-actions">
          <div class="who"><span class="who-dot" aria-hidden="true"></span>后勤维修部</div>
          <button class="assistant-trigger" type="button" aria-label="打开 AI 工作台助手" @click="assistantOpen = true">
            <span class="assistant-trigger-mark" aria-hidden="true">AI</span>
            <span>工作台助手</span>
          </button>
          <button class="dbtn refresh-btn" type="button" @click="refreshCurrent">
            <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M20 11a8 8 0 1 0-2.3 5.7M20 4v7h-7"/></svg>
            <span>刷新</span>
          </button>
        </div>
      </header>

      <div class="desk-wrap">
        <template v-if="section === 'dashboard'">
          <p v-if="err" class="err">{{ err }}</p>

          <section class="overview-hero" aria-label="运行概览">
            <div class="hero-copy">
              <span class="module-kicker">CONTROL ROOM · 运营监测</span>
              <h2>把关键例外留在眼前，<em>把正常工单交给流程。</em></h2>
              <p>先看需要人工判断的事项，再进入具体模块处理。监测台只做状态呈现与入口分流，不接管正常工单推进。</p>
              <div class="hero-actions">
                <button class="dbtn primary" type="button" @click="openSection('tasks')">处理当前待办</button>
                <button class="dbtn" type="button" @click="openSection('operations')">查看工单运行</button>
              </div>
            </div>
            <div class="hero-signals">
              <div class="signal-lead"><span>当前需要人工关注</span><strong>{{ taskTotal }}</strong><small>项待办</small></div>
              <div class="signal-row"><span>AI 模型</span><b>{{ aiRuntime?.mode === 'llm' ? 'Agnes 已启用' : '规则模式' }}</b></div>
              <div class="signal-row"><span>数据时间</span><b>{{ new Date().toLocaleTimeString('zh-CN', { hour12: false }) }}</b></div>
            </div>
          </section>

          <section class="metric-grid" aria-label="运行指标">
            <button class="metric-card" type="button" @click="openSection('operations')">
              <span class="metric-label">在办工单</span><strong class="num">{{ dash?.active ?? '—' }}</strong><small>持续跟踪正常流转</small>
            </button>
            <button class="metric-card" type="button" @click="openSection('tasks')">
              <span class="metric-label">人工待办</span><strong class="num accent">{{ taskTotal }}</strong><small>风险、返修与例外合计</small>
            </button>
            <button class="metric-card" type="button" @click="openSection('operations')">
              <span class="metric-label">待归档</span><strong class="num">{{ dash?.pendingArchive ?? '—' }}</strong><small>验收完成后进入归档窗口</small>
            </button>
            <button class="metric-card" type="button" @click="openSection('ledgers')">
              <span class="metric-label">运行完成率</span><strong class="num">{{ dash ? Math.round((dash.zeroManual?.rate ?? 0) * 100) : '—' }}<sup>%</sup></strong><small>{{ dash?.zeroManual?.zero ?? 0 }}/{{ dash?.zeroManual?.total ?? 0 }} 张无管理员介入</small>
            </button>
          </section>

          <section class="module-map" aria-label="管理模块">
            <header class="module-map-head">
              <div><span class="module-kicker">MODULE MAP · 功能分区</span><h2>按任务进入，不在一个页面里混着处理</h2></div>
              <p>监测台负责分流。处置、运行、台账、人员与模型分别有独立工作区。</p>
            </header>
            <div class="module-grid">
              <article class="module-card" data-tone="blue">
                <div class="module-card-top"><span>01</span><img :src="tasksIcon" alt="" aria-hidden="true" /></div>
                <h3>待办中心</h3>
                <p>只处理需要人工判断的 AI 风险、返修申请和工单例外。</p>
                <div class="module-facts"><span>AI 风险 <b>{{ riskItems.length }}</b></span><span>返修 <b>{{ reviews?.total || 0 }}</b></span><span>例外 <b>{{ ex?.total || 0 }}</b></span></div>
                <button type="button" @click="openSection('tasks')">进入待办中心 <span aria-hidden="true">→</span></button>
              </article>
              <article class="module-card" data-tone="orange">
                <div class="module-card-top"><span>02</span><img :src="operationsIcon" alt="" aria-hidden="true" /></div>
                <h3>工单运行</h3>
                <p>集中查看在办状态、两类倒计时、近期归档和路由节奏。</p>
                <div class="module-facts"><span>在办 <b>{{ activeCount }}</b></span><span>待归档 <b>{{ dash?.pendingArchive ?? '—' }}</b></span></div>
                <button type="button" @click="openSection('operations')">查看工单运行 <span aria-hidden="true">→</span></button>
              </article>
              <article class="module-card" data-tone="slate">
                <div class="module-card-top"><span>03</span><img :src="ledgersIcon" alt="" aria-hidden="true" /></div>
                <h3>台账与参数</h3>
                <p>楼栋统计、介入规则和业务参数独立维护，避免和处置动作混淆。</p>
                <div class="module-facts"><span>楼栋 <b>{{ buildingCount }}</b></span><span>参数来源 <b>{{ cfg?.source || '—' }}</b></span></div>
                <button type="button" @click="openSection('ledgers')">打开台账与参数 <span aria-hidden="true">→</span></button>
              </article>
            </div>
          </section>

          <section class="panel priority-panel" aria-label="当前优先工单">
            <header><div><b>当前优先工单</b><small>按现有状态顺序展示，仅作为监测快照</small></div><span class="spacer" /><button class="text-link" type="button" @click="openSection('operations')">查看全部</button></header>
            <table class="dt">
              <thead><tr><th>单号</th><th>位置</th><th>故障</th><th>紧急</th><th>状态</th><th>师傅</th><th class="r">倒计时</th></tr></thead>
              <tbody>
                <tr v-for="o in active.slice(0, 5)" :key="o.no">
                  <td class="num">{{ o.no }}<span v-if="o.reworkOf" class="mini">R{{ o.reworkIndex }}</span></td>
                  <td>{{ o.building }} {{ o.floor }}F-{{ o.room }}</td>
                  <td>{{ o.category }}</td>
                  <td><LevelPill :level="o.level" /></td>
                  <td><StatusPill :status="o.status" /></td>
                  <td>{{ o.workerName || '—' }}</td>
                  <td class="r num">{{ leftOf(o) || '—' }}</td>
                </tr>
              </tbody>
            </table>
            <div v-if="!active.length" class="empty">当前没有在办工单。</div>
          </section>
        </template>

        <template v-else-if="section === 'tasks'">
          <p v-if="err" class="err">{{ err }}</p>
          <section class="module-banner" aria-label="待办中心说明">
            <div><span class="module-kicker">MANUAL REVIEW · 人工判断</span><h2>需要介入的事项，集中处理</h2><p>AI 风险复核、返修审查和例外处置各有独立责任边界。处理前先核对依据，动作会自动留痕。</p></div>
            <div class="banner-stats"><div><b>{{ riskItems.length }}</b><span>AI 风险</span></div><div><b>{{ reviews?.total || 0 }}</b><span>返修审查</span></div><div><b>{{ ex?.total || 0 }}</b><span>例外事项</span></div></div>
          </section>

          <div class="tasks-grid">
            <section class="panel review-panel" aria-label="AI 风险复核">
              <header><div><b>01 · AI 风险复核</b><small>模型建议，人工确认</small></div><span class="spacer" /><span class="hint">待核实 {{ riskItems.length }} 条</span></header>
              <p v-if="riskError" class="err" role="alert">{{ riskError }}</p>
              <div v-if="riskLoading" class="review-empty" role="status">正在加载风险复核</div>
              <div v-else-if="!riskError && !riskItems.length" class="review-empty">当前没有待核实风险</div>
              <div v-for="item in riskItems" :key="item.id" class="review-row">
                <div class="review-main">
                  <b class="num">{{ item.orderNo }}</b>
                  <div class="why">当前 {{ item.currentLevel || '未定级' }}，建议 {{ item.proposedLevel }} · {{ item.category }}</div>
                  <div class="why">{{ item.basis }}</div>
                  <div class="why">责任师傅 {{ item.workerId || '待派' }} · {{ item.requestedAt }}</div>
                  <form v-if="riskSelection?.id === item.id" class="risk-form" @submit.prevent>
                    <label>复核意见<textarea v-model="riskReason" maxlength="300" rows="2" required :disabled="riskBusy" /></label>
                    <div class="review-actions">
                      <button type="button" class="dbtn sm" :disabled="riskBusy || !riskReason.trim()" @click="decideRisk('REJECT')">驳回建议</button>
                      <button type="button" class="dbtn sm primary" :disabled="riskBusy || !riskReason.trim()" @click="decideRisk('APPROVE')">确认升险</button>
                    </div>
                  </form>
                </div>
                <button type="button" class="dbtn sm" :disabled="riskBusy" @click="openRisk(item)">处理</button>
              </div>
            </section>

            <section class="panel review-panel" aria-label="返修审查">
              <header><div><b>02 · 返修审查</b><small>先审质量问题，再生成返修单</small></div><span class="spacer" /><span class="hint">待审 {{ reviews?.total || 0 }} 条</span></header>
              <div v-if="!(reviews?.items || []).length" class="review-empty">当前没有待审返修申请</div>
              <div v-for="r in reviews?.items || []" :key="r.id" class="review-row">
                <div class="review-main">
                  <div class="ln1"><span class="tag">{{ r.attemptNo > 1 ? '再次申请' : '首次申请' }}</span><b class="num">{{ r.no }}</b><span class="loc">{{ r.location }}</span></div>
                  <div class="why">学生原因：{{ r.reason }}</div>
                  <div class="why">师傅：{{ r.workerName || '—' }} · 历史返修 {{ r.reworkCount }} 次</div>
                  <div v-if="(r.photosBefore || []).length || (r.photosAfter || []).length" class="thumbs review-thumbs">
                    <div v-for="(p, i) in r.photosBefore || []" :key="p" class="thumb" data-tone="ok">
                      <ProtectedImage v-if="!p.startsWith('demo://')" :src="p" :alt="'现场 ' + (i + 1)" style="width:100%;height:100%;object-fit:cover;border-radius:inherit" />
                      <template v-else><span>📷</span><span>现场 {{ i + 1 }}</span></template>
                    </div>
                    <div v-for="(p, i) in r.photosAfter || []" :key="p" class="thumb" data-tone="ok">
                      <ProtectedImage v-if="!p.startsWith('demo://')" :src="p" :alt="'完工 ' + (i + 1)" style="width:100%;height:100%;object-fit:cover;border-radius:inherit" />
                      <template v-else><span>📸</span><span>完工 {{ i + 1 }}</span></template>
                    </div>
                  </div>
                </div>
                <div class="review-actions">
                  <button class="dbtn sm" :disabled="busy === 'review-' + r.id" @click="openReview(r, 'REJECT')">驳回申请</button>
                  <button class="dbtn sm primary" :disabled="busy === 'review-' + r.id" @click="openReview(r, 'APPROVE')">确认返修</button>
                </div>
              </div>
            </section>
          </div>

          <section class="panel exception-panel" aria-label="例外待处理">
            <header>
              <div><b>03 · 例外待处理</b><small>例外不占工单状态，只有撤销审批会改变状态</small></div><span class="spacer" />
              <label class="filter-field">类型<select v-model="exceptionKind"><option value="ALL">全部</option><option v-for="(label, key) in kindLabel" :key="key" :value="key">{{ label }}</option></select></label>
            </header>
            <div class="exception-list">
              <div v-for="it in visibleExceptions" :key="it.id" class="ex-row">
                <div class="ex-main">
                  <div class="ln1"><span class="pill plain tag">{{ kindLabel[it.kind] || it.kind }}</span><b class="num">{{ it.no }}</b><span class="loc">{{ it.building }} {{ it.floor }}F-{{ it.room }}</span></div>
                  <div class="why">{{ it.detail }}</div>
                </div>
                <div class="acts">
                  <template v-if="it.kind === 'CANCEL_REQUEST'">
                    <button class="dbtn sm primary" :disabled="busy === 'cancel-' + it.no" @click="openCancel(it)">批准撤销</button>
                    <button class="dbtn sm ghost" @click="keep(it)">先不动</button>
                  </template>
                  <template v-else><span class="then">核对单据与照片后，再进入相应处置入口</span></template>
                </div>
              </div>
              <div v-if="!visibleExceptions.length" class="empty">当前类型没有待处理例外。</div>
            </div>
            <div class="panel-foot">前三类不占状态位；只有「学生申请撤销」能改状态，且要过变更单 CR-001。</div>
          </section>
        </template>

        <template v-else-if="section === 'operations'">
          <p v-if="err" class="err">{{ err }}</p>
          <section class="module-banner compact" aria-label="工单运行说明">
            <div><span class="module-kicker">LIVE OPERATIONS · 工单运行</span><h2>看状态、看时限，不催办正常流程</h2><p>在办、倒计时与归档按职责分组展示，工单状态仍由原状态机推进。</p></div>
            <div class="banner-stats"><div><b>{{ activeCount }}</b><span>在办</span></div><div><b>{{ dash?.pendingArchive ?? '—' }}</b><span>待归档</span></div><div><b>{{ dash?.timers?.length || 0 }}</b><span>计时中</span></div></div>
          </section>

          <section class="panel orders-panel" aria-label="在办工单">
            <header><div><b>在办工单</b><small>按楼层倒序 · 只读 · 状态变化自动记录</small></div><span class="spacer" /><span class="hint">最近归档 {{ archive.length }} 张</span></header>
            <div class="table-scroll">
              <table class="dt">
                <thead><tr><th>单号</th><th>位置</th><th>故障</th><th>紧急</th><th>状态</th><th>师傅</th><th>操作</th><th class="r">状态时间</th></tr></thead>
                <tbody>
                  <tr v-for="o in active" :key="o.no">
                    <td class="num">{{ o.no }}<span v-if="o.reworkOf" class="mini">R{{ o.reworkIndex }}</span></td>
                    <td>{{ o.building }} {{ o.floor }}F-{{ o.room }}</td><td>{{ o.category }}</td><td><LevelPill :level="o.level" /></td>
                    <td><StatusPill :status="o.status" /><span v-if="leftOf(o)" class="timer-inline num">{{ leftOf(o) }}</span></td>
                    <td>{{ o.workerName || '—' }}</td>
                    <td><button v-if="o.status === 'PARTS'" class="dbtn sm primary" :disabled="busy === 'parts-' + o.no" @click="partsArrived(o)">{{ busy === 'parts-' + o.no ? '确认中…' : '确认配件到货' }}</button><span v-else class="tiny muted">—</span></td>
                    <td class="r num">{{ o.statusAt ? String(o.statusAt).slice(5, 16) : '—' }}</td>
                  </tr>
                </tbody>
              </table>
            </div>
            <div class="panel-foot">排队：安全闸 → 截止时间 → 紧急度 → 先来先修。楼栋只用来攒批，不参与排队先后。</div>
          </section>

          <div class="operations-grid">
            <section class="panel" aria-label="两颗计时器">
              <header><div><b>T1 / T2 计时器</b><small>起点不同，分别计算</small></div><span class="spacer" /><span class="hint">同一张单不会同时有两颗表</span></header>
              <table class="dt"><thead><tr><th>单号</th><th>位置</th><th>哪颗</th><th>起点</th><th class="r">还剩</th></tr></thead><tbody>
                <tr v-for="t in dash?.timers || []" :key="t.no + (t.t1 ? 'a' : 'b')"><td class="num">{{ t.no }}</td><td>{{ t.room }}</td><td>{{ (t.t1 || t.t2)?.label }}</td><td class="num tiny">{{ (t.t1 || t.t2)?.from }}</td><td class="r num">{{ shortLeft((t.t1 || t.t2)?.leftMs) }}</td></tr>
              </tbody></table>
              <div class="panel-foot">T1 从师傅完工起算；T2 从学生签字起算。</div>
            </section>
            <section class="panel" aria-label="最近归档">
              <header><div><b>最近归档</b><small>归档后回看，不回改在办单</small></div><span class="spacer" /></header>
              <table class="dt"><thead><tr><th>单号</th><th>位置</th><th>状态</th><th class="r">返修</th><th class="r">人工介入</th></tr></thead><tbody>
                <tr v-for="o in archive" :key="o.no"><td class="num">{{ o.no }}</td><td>{{ o.building }} {{ o.floor }}F-{{ o.room }}</td><td><StatusPill :status="o.status" /></td><td class="r num">{{ o.reworkCount || 0 }}</td><td class="r num">{{ manualCount(o) }} 步</td></tr>
              </tbody></table>
            </section>
          </div>
        </template>

        <template v-else-if="section === 'ledgers'">
          <p v-if="err" class="err">{{ err }}</p>
          <section class="module-banner compact" aria-label="台账与参数说明">
            <div><span class="module-kicker">REFERENCE DATA · 基础资料</span><h2>运行口径与业务参数单独维护</h2><p>楼栋台账用于事后回看，可调参数立即生效；两类内容与日常处置分开，避免误操作。</p></div>
          </section>

          <div class="ledger-grid">
            <section class="panel" aria-label="楼栋台账">
              <header><div><b>楼栋台账</b><small>按楼栋查看在办、完成与例外</small></div><span class="spacer" /><span class="hint">事后回看用</span></header>
              <table class="dt"><thead><tr><th>楼栋</th><th class="r">在办</th><th class="r">已完成</th><th class="r">例外</th></tr></thead><tbody>
                <tr v-for="b in dash?.byBuilding || []" :key="b.buildingId"><td><span>{{ b.buildingName }}</span><button class="dbtn sm" :disabled="busy === 'assign-' + b.buildingId" @click="assignPendingBuilding(b.buildingId)">{{ busy === 'assign-' + b.buildingId ? '派工中…' : '批量派待派单' }}</button></td><td class="r num">{{ b.active }}</td><td class="r num">{{ b.done }}</td><td class="r num">{{ b.exceptions }}</td></tr>
              </tbody></table>
            </section>
            <section class="panel" aria-label="可调参数">
              <header><div><b>可调参数</b><small>保存后立即生效</small></div><span class="spacer" /><span class="hint">{{ cfg?.source || '—' }}</span></header>
              <div class="config-grid">
                <label><span>预算线（元）</span><input v-model.number="cfgDraft.budgetLine" class="in num" /></label>
                <label><span>验收超时（小时）</span><input v-model.number="cfgDraft.verifyHours" class="in num" /></label>
                <label><span>归档天数</span><input v-model.number="cfgDraft.archiveDays" class="in num" /></label>
              </div>
              <div class="config-actions"><button class="dbtn primary" type="button" :disabled="busy === 'cfg'" @click="saveCfg">{{ busy === 'cfg' ? '保存中…' : '保存参数' }}</button><small>存进 t_config，改完立刻生效，不用重启。</small></div>
            </section>
          </div>

          <section class="panel rule-panel" aria-label="口径与介入点">
            <header><div><b>口径与介入点</b><small>SYS-004 · 管理边界</small></div><span class="spacer" /></header>
            <div class="rule-grid">
              <div class="rule-row"><span class="n">01</span><div><b>建单判不出来</b><div class="why">AI 置信度低就往急里判并留依据，不拦单。</div></div></div>
              <div class="rule-row"><span class="n">02</span><div><b>缺件超预算</b><div class="why">金额超预算线进入例外清单，管理员据此决策；例外不改工单状态。</div></div></div>
              <div class="rule-row"><span class="n">03</span><div><b>返修审查</b><div class="why">每次返修都先由管理员核对，确认质量问题后才生成返修单。</div></div></div>
              <div class="rule-row"><span class="n">04</span><div><b>学生申请撤销</b><div class="why">师傅已进楼才有的情况，唯一能改状态的入口。</div></div></div>
            </div>
            <div class="panel-foot">9 个状态、14 条转移。管理端只处理返修审查和例外，不接管正常工单推进。</div>
          </section>
        </template>

        <People v-else-if="section === 'people'" ref="peoplePanel" embedded />
        <ModelSettings v-else ref="settingsPanel" />
      </div>

      <div v-if="cancelSel" class="rv-mask" @click.self="cancelSel = null">
        <div class="rv-sheet">
          <div class="sheet-hd"><b>批准撤销申请</b><button @click="cancelSel = null">取消</button></div>
          <div class="why">工单 <span class="num">{{ cancelSel.no }}</span> · {{ cancelSel.location }}</div>
          <label class="lb">管理员决定原因</label>
          <textarea v-model="cancelReason" rows="3" class="in ta" placeholder="说明为什么批准撤销，以及后续处理方式" />
          <p class="note" data-tone="warn">批准后工单进入已取消；该决定会写入事件时间线。</p>
          <button class="dbtn primary review-submit" :disabled="cancelReason.trim().length < 2 || !!busy" @click="submitCancel">{{ busy ? '处理中…' : '确认撤销' }}</button>
        </div>
      </div>

      <div v-if="reviewSel" class="rv-mask" @click.self="reviewSel = null">
        <div class="rv-sheet">
          <div class="sheet-hd"><b>{{ reviewDecision === 'APPROVE' ? '确认返修' : '驳回返修申请' }}</b><button @click="reviewSel = null">取消</button></div>
          <div class="why">工单 <span class="num">{{ reviewSel.no }}</span> · 学生原因：{{ reviewSel.reason }}</div>
          <label class="lb">审查意见</label>
          <textarea v-model="reviewReason" rows="3" class="in ta" :placeholder="reviewDecision === 'APPROVE' ? '说明为什么属于维修质量问题' : '说明为什么是学生误报或非维修质量问题'" />
          <p v-if="reviewDecision === 'APPROVE'" class="note" data-tone="warn">批准后原单进入返修中，并生成新的 -R 子单重新排队。</p>
          <p v-else class="note" data-tone="ok">驳回后不生成返修单，原单继续正常验收与归档。</p>
          <button class="dbtn primary review-submit" :disabled="reviewReason.trim().length < 2 || !!busy" @click="submitReview">{{ busy ? '处理中…' : '提交审查' }}</button>
        </div>
      </div>
      <div v-if="keeper" class="toast">{{ keeper }}</div>
      <AdminAssistant v-model:open="assistantOpen" />
    </main>
  </div>
</template>

<style scoped>
.risk-form { margin-top: 12px; display: grid; gap: 8px; }
.risk-form textarea { display: block; width: 100%; margin-top: 4px; color: inherit; }

.brand .logo {
  width: 30px; height: 30px; border-radius: 9px; background: #2563eb; display: grid; place-items: center;
  font-size: 15px; font-weight: 700;
}
.bt { font-size: 13px; font-weight: 700; }
.bs { font-size: 10.5px; color: #8fa3bd; margin-top: 1px; }
.side-foot { margin-top: 18px; padding: 0 8px; font-size: 10.5px; color: #6f8299; line-height: 1.7; }
.desk-top { display: flex; align-items: center; gap: 12px; }
.t1 { font-size: 16px; font-weight: 700; }
.t2 { font-size: 11.5px; color: var(--ink-3); margin-top: 2px; }
.sp { flex: 1; }
.who { font-size: 12px; color: var(--ink-2); }
.dbtn {
  height: 32px; padding: 0 13px; border-radius: 8px; border: 1px solid var(--line);
  background: #fff; font-size: 12.5px; color: var(--ink); font-weight: 600;
}
.dbtn.primary { background: #1b4ed8; border-color: #1b4ed8; color: #fff; }
.dbtn.sm { height: 26px; padding: 0 10px; font-size: 11.5px; }
.dbtn.ghost { color: var(--ink-2); }
.assistant-trigger {
  height: 33px; padding: 0 11px 0 5px; display: inline-flex; align-items: center; gap: 7px;
  border: 1px solid #cad9f4; border-radius: 9px; color: #194185; background: linear-gradient(180deg, #f8fbff, #edf4ff);
  font-size: 11.5px; font-weight: 700; cursor: pointer; box-shadow: 0 2px 8px rgba(29, 78, 216, .07);
}
.assistant-trigger:hover { border-color: #8fb3ea; background: #eef5ff; }
.assistant-trigger-mark {
  width: 23px; height: 23px; display: grid; place-items: center; border-radius: 7px;
  color: #fff; background: linear-gradient(145deg, #1d4ed8, #2563eb); font-size: 7px; font-weight: 900; letter-spacing: .03em;
}
@media (max-width: 720px) {
  .assistant-trigger { width: 44px; height: 44px; padding: 0; justify-content: center; }
  .assistant-trigger > span:last-child { display: none; }
}
.dbtn:disabled { opacity: .55; }
.err { color: var(--danger); font-size: 12.5px; margin: 0 0 12px; }
.strip { margin-bottom: 14px; }
.hint-inline { color: #98a2b3; margin-left: 6px; }
.row2 { display: grid; grid-template-columns: minmax(0, 1.62fr) minmax(340px, 1fr); gap: 14px; }
.row2 + .row2 { margin-top: 14px; }
.col { display: flex; flex-direction: column; gap: 14px; }
.pn { padding: 0; }
.mini {
  display: inline-block; margin-left: 4px; padding: 0 5px; border-radius: 4px;
  background: #fef3f2; color: #b42318; font-size: 10px; line-height: 15px;
}
.timer-inline { display: block; margin-top: 2px; font-size: 10.5px; color: #98a2b3; font-variant-numeric: tabular-nums; }
.ex-row { padding: 12px 16px; border-bottom: 1px solid #f3f6fa; }
.ex-row:last-child { border-bottom: 0; }
.ln1 { display: flex; align-items: center; gap: 8px; }
.ln1 .tag { background: #f2f4f7; border-color: #e4e7ec; color: #475467; font-size: 11px; }
.ln1 b { font-size: 13px; }
.ln1 .loc { font-size: 12px; color: var(--ink-3); }
.why { font-size: 12px; color: var(--ink-2); line-height: 1.6; margin-top: 4px; }
.acts { margin-top: 7px; display: flex; gap: 7px; align-items: center; }
.then { font-size: 11.5px; color: var(--ink-3); }
.rule-row { display: flex; gap: 10px; padding: 11px 16px; border-bottom: 1px solid #f3f6fa; }
.rule-row:last-child { border-bottom: 0; }
.rule-row .n { font-size: 12px; color: #1b4ed8; font-weight: 700; }
.rule-row b { font-size: 12.5px; }
.cfg { display: flex; flex-direction: column; gap: 9px; padding: 12px 16px; }
.cfg label { font-size: 11.5px; color: var(--ink-3); display: flex; align-items: center; justify-content: space-between; gap: 10px; }
.in {
  width: 130px; border: 1px solid var(--line); border-radius: 8px; padding: 6px 9px;
  font-size: 13px; text-align: right; font-family: inherit; color: var(--ink);
}
.foot-note {
  margin-top: 12px; padding: 11px 14px; border-radius: 10px; font-size: 12px; line-height: 1.7;
  background: #fff; box-shadow: var(--sh-sm);
}
.foot-note .tag {
  display: inline-block; margin-right: 7px; padding: 1px 7px; border-radius: 5px;
  font-size: 11px; background: #f2f4f7; color: #475467;
}
.foot-note.warn { border-left: 3px solid #f59e0b; }
.foot-note.info { border-left: 3px solid #2563eb; }
.link { border: 0; background: transparent; color: #1b4ed8; font-size: 11.5px; padding: 0; margin-left: 4px; cursor: pointer; }
.review-panel { margin-bottom: 14px; }
.ai-audit-panel { margin-bottom: 14px; }
.ai-audit-scroll { overflow-x: auto; }
.ai-audit-table { min-width: 860px; }
.ai-model { max-width: 240px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-size: 11.5px; }
.ai-status { display: inline-block; padding: 1px 7px; border-radius: 5px; background: #f2f4f7; color: #475467; font-size: 10.5px; font-weight: 650; }
.ai-status[data-status="SUCCEEDED"] { background: #ecfdf3; color: #067647; }
.ai-status[data-status="FALLBACK"] { background: #fffaeb; color: #b54708; }
.ai-status[data-status="FAILED"], .ai-status[data-status="SUPERSEDED"] { background: #fef3f2; color: #b42318; }
.ai-status[data-status="RUNNING"] { background: #eff8ff; color: #175cd3; }
.review-empty { padding: 18px 16px; color: var(--ink-3); font-size: 12px; }
.review-row { display: flex; align-items: center; gap: 14px; padding: 12px 16px; border-top: 1px solid #f3f6fa; }
.review-thumbs { margin-top: 8px; }
.review-main { flex: 1; min-width: 0; }
.review-actions { display: flex; gap: 7px; flex: none; }
.review-actions .primary { background: #1b4ed8; border-color: #1b4ed8; color: #fff; }
.rv-mask { position: fixed; inset: 0; background: rgba(11,21,36,.42); display: grid; place-items: center; z-index: 60; }
.rv-sheet { width: min(480px, calc(100vw - 36px)); background: #fff; border-radius: 14px; padding: 18px; box-shadow: var(--sh-lg); }
.sheet-hd { display: flex; align-items: center; justify-content: space-between; margin-bottom: 12px; }
.sheet-hd b { font-size: 16px; }
.sheet-hd button { border: 0; background: transparent; color: var(--ink-3); }
.lb { display: block; margin-top: 12px; font-size: 12.5px; color: var(--ink-3); }
.in { width: 100%; margin-top: 6px; border: 1px solid var(--line); border-radius: 10px; padding: 10px 12px; font-family: inherit; }
.ta { resize: none; }
.review-submit { width: 100%; margin-top: 12px; height: 42px; }
.toast {
  position: fixed; bottom: 24px; left: 50%; transform: translateX(-50%);
  background: rgba(11,21,36,.92); color: #fff; padding: 9px 14px; border-radius: 9px; font-size: 12.5px; z-index: 40;
}

/* 管理端重新分区：侧栏分组、模块首页与独立工作区 */
.desk.admin-shell {
  grid-template-columns: 264px minmax(0, 1fr);
  min-height: 100vh;
  background: #f2f5f9;
}
.admin-sidebar {
  position: sticky;
  top: 0;
  height: 100vh;
  padding: 22px 16px 18px;
  display: flex;
  flex-direction: column;
  color: #fff;
  background:
    radial-gradient(circle at 18% 0%, rgba(37, 99, 235, .22), transparent 28%),
    linear-gradient(180deg, #0b1930 0%, #0b1728 58%, #091424 100%);
  box-shadow: 12px 0 30px rgba(15, 31, 54, .08);
}
.admin-sidebar::after {
  content: '';
  position: absolute;
  inset: 0;
  pointer-events: none;
  opacity: .18;
  background-image: linear-gradient(rgba(255,255,255,.08) 1px, transparent 1px), linear-gradient(90deg, rgba(255,255,255,.08) 1px, transparent 1px);
  background-size: 36px 36px;
  mask-image: linear-gradient(to bottom, #000, transparent 70%);
}
.admin-sidebar > * { position: relative; z-index: 1; }
.admin-sidebar .brand {
  align-items: center;
  padding: 0 6px 16px;
  border-bottom: 1px solid rgba(255,255,255,.09);
}
.admin-sidebar .brand .logo {
  width: 38px;
  height: 38px;
  border-radius: 12px;
  background: linear-gradient(145deg, #2d67e8, #1d4ed8);
  box-shadow: 0 8px 20px rgba(29,78,216,.32);
}
.admin-sidebar .bt { font-size: 14px; font-weight: 750; }
.admin-sidebar .bs { color: #91a6c2; font-size: 10.5px; margin-top: 3px; }
.service-state {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  margin: 14px 6px 8px;
  color: #a9bdd7;
  font-size: 10.5px;
}
.service-state i {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #35d07f;
  box-shadow: 0 0 0 4px rgba(53,208,127,.1);
}
.admin-nav {
  display: flex;
  flex-direction: column;
  gap: 16px;
  margin-top: 8px;
}
.nav-group { display: grid; gap: 4px; }
.nav-group-label {
  padding: 0 10px 4px;
  color: #627b9d;
  font-size: 9px;
  font-weight: 750;
  letter-spacing: .16em;
}
.admin-nav .nav-item {
  min-height: 51px;
  width: 100%;
  display: flex;
  align-items: center;
  gap: 11px;
  padding: 8px 10px;
  border: 1px solid transparent;
  border-radius: 11px;
  color: #a8bbd3;
  background: transparent;
  text-align: left;
  cursor: pointer;
  transition: background .18s ease, border-color .18s ease, color .18s ease, transform .18s ease;
}
.admin-nav .nav-item:hover {
  color: #fff;
  background: rgba(255,255,255,.055);
  border-color: rgba(255,255,255,.06);
  transform: translateX(2px);
}
.admin-nav .nav-item.on {
  color: #fff;
  background: linear-gradient(90deg, rgba(37,99,235,.92), rgba(37,99,235,.56));
  border-color: rgba(96,165,250,.32);
  box-shadow: 0 8px 22px rgba(3, 21, 49, .26);
}
.nav-icon {
  width: 21px;
  height: 21px;
  flex: 0 0 auto;
  object-fit: contain;
}
.generated-nav-icon {
  opacity: .82;
  filter: brightness(0) invert(1);
  transition: opacity .18s ease, transform .18s ease;
}
.nav-item:hover .generated-nav-icon,
.nav-item.on .generated-nav-icon { opacity: 1; }
.nav-item:hover .generated-nav-icon { transform: scale(1.05); }
.nav-copy { min-width: 0; display: grid; gap: 2px; }
.nav-copy b { font-size: 12.5px; font-weight: 700; }
.nav-copy small { color: #7188a5; font-size: 9.5px; white-space: nowrap; }
.admin-nav .nav-item.on .nav-copy small { color: #d7e5ff; }
.nav-count {
  margin-left: auto;
  min-width: 22px;
  height: 20px;
  padding: 0 6px;
  display: grid;
  place-items: center;
  border-radius: 999px;
  color: #fff;
  background: #ef6a32;
  font-size: 10px;
  font-weight: 800;
  font-variant-numeric: tabular-nums;
}
.side-standards {
  margin-top: auto;
  padding: 14px;
  border: 1px solid rgba(122,158,212,.16);
  border-radius: 13px;
  background: rgba(11,28,52,.65);
}
.side-standards span { color: #6e91bd; font-size: 8.5px; letter-spacing: .14em; font-weight: 750; }
.side-standards b { display: block; margin-top: 7px; color: #edf5ff; font-size: 12px; }
.side-standards small { display: block; margin-top: 5px; color: #8197b1; font-size: 9.5px; line-height: 1.65; }
.admin-sidebar .side-foot { margin-top: 12px; padding: 0 7px; font-size: 9.5px; color: #607896; line-height: 1.6; }

.module-topbar {
  min-height: 96px;
  padding: 14px 28px;
  gap: 12px;
  background: rgba(255,255,255,.96);
  backdrop-filter: blur(14px);
  box-shadow: 0 1px 0 rgba(15,31,54,.04);
}
.top-title { min-width: 0; display: flex; align-items: center; gap: 13px; }
.top-title-copy { min-width: 0; }
.page-symbol { width: 46px; height: 46px; flex: 0 0 auto; display: grid; place-items: center; border: 1px solid #dfe8f3; border-radius: 13px; background: linear-gradient(145deg, #f8fbff, #edf4ff); box-shadow: 0 5px 14px rgba(29,78,216,.08); }
.page-symbol img { width: 31px; height: 31px; object-fit: contain; }
.breadcrumb { display: flex; align-items: center; gap: 7px; color: #7f8fa5; font-size: 9.5px; }
.breadcrumb i { color: #c0cad6; font-style: normal; }
.breadcrumb b { color: #31567e; font-weight: 700; }
.top-title h1 { margin: 6px 0 0; font-size: 21px; line-height: 1.15; letter-spacing: -.02em; color: #0b1d35; }
.top-title-copy > p { margin: 4px 0 0; color: #66788d; font-size: 10.5px; }
.top-actions { display: flex; align-items: center; gap: 9px; flex: 0 0 auto; }
.who {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 9px;
  border: 1px solid #e3e9f1;
  border-radius: 8px;
  background: #f8fafc;
  color: #52657d;
  white-space: nowrap;
}
.who-dot { width: 6px; height: 6px; border-radius: 50%; background: #22a06b; }
.refresh-btn { min-height: 36px; display: inline-flex; align-items: center; gap: 6px; }
.refresh-btn svg { width: 15px; height: 15px; fill: none; stroke: currentColor; stroke-width: 1.7; stroke-linecap: round; stroke-linejoin: round; }
.desk-wrap { width: 100%; max-width: 1500px; margin: 0 auto; padding: 26px 28px 48px; }

.overview-hero {
  position: relative;
  overflow: hidden;
  display: grid;
  grid-template-columns: minmax(0, 1.45fr) minmax(260px, .55fr);
  gap: 26px;
  padding: 30px;
  border-radius: 20px;
  color: #fff;
  background:
    radial-gradient(circle at 86% 18%, rgba(76,139,255,.35), transparent 25%),
    radial-gradient(circle at 8% 100%, rgba(194,65,12,.22), transparent 30%),
    linear-gradient(135deg, #0b1d37 0%, #112e56 58%, #173d70 100%);
  box-shadow: 0 16px 36px rgba(15,31,54,.16);
}
.overview-hero::after {
  content: '';
  position: absolute;
  inset: 0;
  background-image: linear-gradient(rgba(255,255,255,.055) 1px, transparent 1px), linear-gradient(90deg, rgba(255,255,255,.055) 1px, transparent 1px);
  background-size: 42px 42px;
  mask-image: linear-gradient(90deg, transparent 30%, #000);
  pointer-events: none;
}
.overview-hero > * { position: relative; z-index: 1; }
.module-kicker { display: block; color: #466fd8; font-size: 9.5px; font-weight: 800; letter-spacing: .15em; }
.overview-hero .module-kicker { color: #80b2ff; }
.hero-copy h2, .module-banner h2, .module-map-head h2 {
  margin: 10px 0 0;
  font-size: clamp(25px, 3vw, 38px);
  line-height: 1.18;
  letter-spacing: -.035em;
}
.hero-copy h2 em { color: #94c2ff; font-style: normal; }
.hero-copy p { max-width: 720px; margin: 13px 0 0; color: #b5c8df; font-size: 12.5px; line-height: 1.8; }
.hero-actions { display: flex; gap: 9px; margin-top: 21px; }
.hero-actions .dbtn { height: 38px; border-color: rgba(255,255,255,.18); background: rgba(255,255,255,.08); color: #e9f2ff; }
.hero-actions .dbtn.primary { background: #2b62dc; border-color: #4b7dea; color: #fff; }
.hero-signals { align-self: stretch; display: grid; gap: 9px; padding: 16px; border: 1px solid rgba(255,255,255,.12); border-radius: 15px; background: rgba(5,20,42,.42); backdrop-filter: blur(8px); }
.signal-lead { padding: 6px 4px 14px; border-bottom: 1px solid rgba(255,255,255,.1); }
.signal-lead span, .signal-lead small { display: block; color: #9fb7d3; font-size: 10px; }
.signal-lead strong { display: inline-block; margin: 4px 7px 0 0; font-size: 38px; line-height: 1; color: #fff; font-variant-numeric: tabular-nums; }
.signal-lead small { display: inline; }
.signal-row { display: flex; align-items: center; justify-content: space-between; gap: 8px; padding: 4px 2px; font-size: 10.5px; }
.signal-row span { color: #8fa8c5; }
.signal-row b { color: #e5effd; font-weight: 650; text-align: right; }

.metric-grid { display: grid; grid-template-columns: repeat(4, minmax(0, 1fr)); gap: 12px; margin-top: 16px; }
.metric-card {
  min-width: 0;
  padding: 17px 17px 15px;
  border: 1px solid #e4eaf2;
  border-radius: 15px;
  background: #fff;
  text-align: left;
  box-shadow: 0 4px 16px rgba(15,31,54,.045);
  cursor: pointer;
  transition: transform .18s ease, border-color .18s ease, box-shadow .18s ease;
}
.metric-card:hover { transform: translateY(-2px); border-color: #b9cdf0; box-shadow: 0 10px 24px rgba(15,31,54,.08); }
.metric-label { display: block; color: #617389; font-size: 10px; font-weight: 700; }
.metric-card strong { display: block; margin-top: 7px; color: #102744; font-size: 30px; line-height: 1; font-variant-numeric: tabular-nums; }
.metric-card strong.accent { color: #2563eb; }
.metric-card strong sup { font-size: 13px; margin-left: 2px; }
.metric-card small { display: block; margin-top: 8px; color: #8795a6; font-size: 9.5px; line-height: 1.45; }

.module-map { margin-top: 22px; }
.module-map-head { display: flex; align-items: end; justify-content: space-between; gap: 24px; margin: 0 2px 13px; }
.module-map-head h2 { color: #0e223c; font-size: 20px; }
.module-map-head > p { max-width: 410px; margin: 0 0 2px; color: #6f8092; font-size: 10.5px; line-height: 1.65; }
.module-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 13px; }
.module-card { position: relative; overflow: hidden; min-width: 0; padding: 18px; border: 1px solid #e2e9f2; border-radius: 16px; background: #fff; box-shadow: 0 4px 16px rgba(15,31,54,.045); }
.module-card::before { content: ''; position: absolute; inset: 0 auto 0 0; width: 4px; background: var(--tone); }
.module-card[data-tone="blue"] { --tone: #2563eb; }
.module-card[data-tone="orange"] { --tone: #ea6a2d; }
.module-card[data-tone="slate"] { --tone: #425775; }
.module-card-top { display: flex; align-items: center; justify-content: space-between; color: #8b9aab; font-size: 10px; font-weight: 750; letter-spacing: .12em; }
.module-card-top img { width: 42px; height: 42px; object-fit: contain; }
.module-card h3 { margin: 16px 0 6px; color: #102744; font-size: 17px; }
.module-card p { min-height: 44px; margin: 0; color: #65778b; font-size: 10.5px; line-height: 1.65; }
.module-facts { display: flex; flex-wrap: wrap; gap: 7px; margin: 15px 0; }
.module-facts span { padding: 5px 7px; border-radius: 6px; background: #f5f8fc; color: #718197; font-size: 9.5px; }
.module-facts b { color: #263e5b; font-variant-numeric: tabular-nums; }
.module-card > button { min-height: 34px; padding: 0; border: 0; color: var(--tone); background: transparent; font: inherit; font-size: 10.5px; font-weight: 750; cursor: pointer; }
.module-card > button span { margin-left: 4px; }

.priority-panel { margin-top: 20px; }
.priority-panel > header, .exception-panel > header, .orders-panel > header { min-height: 58px; }
.panel > header > div { display: grid; gap: 2px; min-width: 0; }
.panel > header small { display: block; color: #8795a6; font-size: 9.5px; font-weight: 400; line-height: 1.35; }
.text-link { border: 0; background: transparent; color: #2459b8; font: inherit; font-size: 10.5px; font-weight: 700; cursor: pointer; }


.module-banner {
  display: flex;
  align-items: end;
  justify-content: space-between;
  gap: 24px;
  padding: 23px 25px;
  border: 1px solid #dfe7f1;
  border-radius: 18px;
  background: linear-gradient(120deg, #fff, #f4f8ff);
  box-shadow: 0 6px 20px rgba(15,31,54,.045);
}
.module-banner.compact { margin-bottom: 15px; }
.module-banner h2 { color: #112946; font-size: 24px; }
.module-banner p { max-width: 760px; margin: 8px 0 0; color: #697b90; font-size: 10.5px; line-height: 1.7; }
.banner-stats { display: flex; flex: 0 0 auto; gap: 1px; overflow: hidden; border: 1px solid #dce6f2; border-radius: 12px; background: #dce6f2; }
.banner-stats > div { min-width: 88px; padding: 12px 14px; text-align: center; background: #fff; }
.banner-stats b { display: block; color: #183a68; font-size: 20px; line-height: 1.1; font-variant-numeric: tabular-nums; }
.banner-stats span { display: block; margin-top: 4px; color: #7a899b; font-size: 9px; }

.tasks-grid { display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 1fr); gap: 14px; margin-top: 14px; }
.tasks-grid .review-panel { margin-bottom: 0; min-width: 0; }
.tasks-grid .review-row { align-items: flex-start; }
.tasks-grid .review-actions { flex-direction: column; }
.exception-panel { margin-top: 14px; }
.filter-field { display: inline-flex; align-items: center; gap: 7px; color: #7a899b; font-size: 9.5px; }
.filter-field select { height: 30px; padding: 0 26px 0 9px; border: 1px solid #dbe3ec; border-radius: 7px; background: #fff; color: #40536a; font: inherit; }
.exception-list { display: grid; }
.ex-main { min-width: 0; }
.exception-list .ex-row { display: flex; align-items: center; justify-content: space-between; gap: 16px; }
.exception-list .acts { flex: 0 0 auto; }

.orders-panel { margin-bottom: 14px; }
.table-scroll { overflow-x: auto; }
.operations-grid { display: grid; grid-template-columns: minmax(0, 1.1fr) minmax(0, .9fr); gap: 14px; }
.operations-grid .panel { min-width: 0; }
.operations-grid header div { display: grid; gap: 2px; }

.ledger-grid { display: grid; grid-template-columns: minmax(0, 1.2fr) minmax(320px, .8fr); gap: 14px; }
.ledger-grid .panel { min-width: 0; }
.ledger-grid td > span { margin-right: 8px; }
.config-grid { display: grid; gap: 10px; padding: 15px 16px; }
.config-grid label { display: flex; align-items: center; justify-content: space-between; gap: 12px; color: #65778b; font-size: 10.5px; }
.config-grid .in { width: 154px; margin: 0; }
.config-actions { display: flex; align-items: center; gap: 10px; padding: 0 16px 15px; }
.config-actions small { color: #8795a6; font-size: 9px; }
.rule-panel { margin-top: 14px; }
.rule-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); }
.rule-grid .rule-row { border-right: 1px solid #f0f3f7; padding: 15px 17px; }
.rule-grid .rule-row:nth-child(2n) { border-right: 0; }
.rule-grid .rule-row:nth-child(-n+2) { border-bottom: 1px solid #f0f3f7; }
.rule-row .n { color: #2563eb; font-weight: 800; }

@media (max-width: 1180px) {
  .desk.admin-shell { grid-template-columns: 224px minmax(0, 1fr); }
  .admin-sidebar { padding-inline: 12px; }
  .module-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .module-card:last-child { grid-column: 1 / -1; }
  .metric-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
  .overview-hero { grid-template-columns: 1fr; }
  .hero-signals { grid-template-columns: repeat(3, minmax(0, 1fr)); }
  .signal-lead { border-bottom: 0; border-right: 1px solid rgba(255,255,255,.1); padding-right: 14px; }
  .signal-row { flex-direction: column; align-items: flex-start; justify-content: center; }
}
@media (max-width: 900px) {
  .desk.admin-shell { grid-template-columns: 1fr; }
  .admin-sidebar { position: static; height: auto; padding: 12px 14px; display: block; }
  .admin-sidebar .brand { border-bottom: 0; padding: 0 0 10px; }
  .service-state, .side-standards, .admin-sidebar .side-foot, .nav-group-label { display: none; }
  .admin-nav { margin: 0; display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 4px; overflow: visible; }
  .nav-group { display: contents; }
  .admin-nav .nav-item { width: 100%; min-width: 0; min-height: 44px; padding: 6px 8px; }
  .admin-nav .nav-item:hover { transform: none; }
  .nav-icon { width: 19px; height: 19px; }
  .nav-copy { display: block; }
  .nav-copy small { display: none; }
  .module-topbar { position: sticky; min-height: 80px; padding: 12px 18px; }
  .who { display: none; }
  .desk-wrap { padding: 20px 18px 42px; }
  .tasks-grid { grid-template-columns: 1fr; }
  .operations-grid, .ledger-grid { grid-template-columns: 1fr; }
  .module-banner { align-items: flex-start; flex-direction: column; }
  .banner-stats { width: 100%; }
  .banner-stats > div { flex: 1; min-width: 0; }
}
@media (max-width: 640px) {
  .admin-sidebar .brand-copy small { display: none; }
  .admin-sidebar .brand .logo { width: 34px; height: 34px; }
  .admin-nav .nav-item { padding: 5px 8px; }
  .admin-nav .nav-item.on { box-shadow: none; }
  .nav-count { min-width: 18px; height: 18px; font-size: 9px; padding: 0 4px; }
  .module-topbar { align-items: center; flex-wrap: nowrap; gap: 8px; padding: 12px 14px; }
  .top-title { flex: 1; min-width: 0; width: auto; gap: 9px; }
  .page-symbol { width: 38px; height: 38px; border-radius: 11px; }
  .page-symbol img { width: 27px; height: 27px; }
  .top-title h1 { font-size: 19px; }
  .top-title-copy > p { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
  .module-topbar > .sp { display: none; }
  .top-actions { gap: 7px; }
  .assistant-trigger { width: 44px; height: 44px; padding: 0; justify-content: center; }
  .assistant-trigger > span:last-child { display: none; }
  .refresh-btn { width: 44px; height: 44px; padding: 0; justify-content: center; }
  .refresh-btn span { display: none; }
  .desk-wrap { padding: 14px 12px 36px; }
  .breadcrumb { display: none; }
  .overview-hero { padding: 22px 18px; border-radius: 16px; }
  .hero-copy h2 { font-size: 26px; }
  .hero-actions { display: grid; grid-template-columns: 1fr; }
  .hero-signals { grid-template-columns: 1fr; }
  .signal-lead { border-right: 0; border-bottom: 1px solid rgba(255,255,255,.1); }
  .signal-row { flex-direction: row; align-items: center; }
  .metric-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 9px; }
  .metric-card { padding: 14px; }
  .metric-card strong { font-size: 25px; }
  .module-grid { grid-template-columns: 1fr; }
  .module-card:last-child { grid-column: auto; }
  .module-map-head { align-items: flex-start; flex-direction: column; gap: 7px; }
  .module-map-head h2 { font-size: 18px; }
  .module-banner { padding: 18px; border-radius: 15px; }
  .module-banner h2 { font-size: 21px; }
  .banner-stats > div { min-width: 0; padding: 10px 6px; }
  .exception-list .ex-row { align-items: flex-start; flex-direction: column; }
  .exception-list .acts { width: 100%; flex-wrap: wrap; }
  .rule-grid { grid-template-columns: 1fr; }
  .rule-grid .rule-row { border-right: 0; }
  .rule-grid .rule-row:nth-child(-n+3) { border-bottom: 1px solid #f0f3f7; }
  .config-grid label { align-items: flex-start; flex-direction: column; }
  .config-grid .in { width: 100%; }
  .config-actions { align-items: flex-start; flex-direction: column; }
}
@media (prefers-reduced-motion: reduce) {
  .admin-nav .nav-item, .metric-card { transition: none; }
}

</style>

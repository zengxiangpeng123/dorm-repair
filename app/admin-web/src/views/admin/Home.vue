<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import StatusPill from '../../components/StatusPill.vue'
import LevelPill from '../../components/LevelPill.vue'
import OrderDesk from '../../components/OrderDesk.vue'
import TaskCenter from '../../components/TaskCenter.vue'
import { userOf, clearSession } from '../../api/session'
import { authApi } from '../../api/auth'
import { adminApi } from '../../api/orders'
import { aiSettingsApi } from '../../api/ai'
import { describeError } from '../../api/request'
import { shortLeft } from '../../constants/status'
import { timersOf } from '../../constants/timers'
import People from './People.vue'
import ModelSettings from './ModelSettings.vue'
import AdminAssistant from '../../components/AdminAssistant.vue'

const user = userOf()
const updated = ref('')
const loading = ref(true)
const navigation = [
  { key: 'dashboard', title: '监测台', icon: 'M3 3h18v18H3zM3 10h18M10 10v11' },
  { key: 'tasks', title: '待办中心', icon: 'M8 5H4v16h16V5h-4M8 3h8v4H8zM8 13l3 3 5-6' },
  { key: 'operations', title: '工单运行', icon: 'M3 4h18v16H3zM3 13h5l2-5 4 9 2-4h5' },
  { key: 'ledgers', title: '台账与参数', icon: 'M5 3h14v18H5zM3 8h4m-4 8h4m3-8h6m-6 5h6' },
  { key: 'people', title: '人员管理', icon: 'M16 21v-2a5 5 0 0 0-5-5H7a5 5 0 0 0-5 5v2M13 7a4 4 0 1 1-8 0 4 4 0 1 1 8 0M17 4q6 3 0 7m1 4q4 1 4 6' },
  { key: 'settings', title: '模型设置', icon: 'M3 6h5m6 0h7M3 18h9m6 0h3M8 3h6v6H8zM12 15h6v6h-6z' }
]

async function logout () {
  try { await authApi.logout() } catch {}
  clearSession()
  await router.replace('/admin/login')
}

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
const aiReviewCount = ref(null)
const riskItems = ref([])
const riskError = ref('')
const err = ref('')
const busy = ref('')
const cfgDraft = ref({})
const assistantOpen = ref(false)
const taskTotal = computed(() => (
  riskItems.value.length + (reviews.value?.total || 0) + (ex.value?.total || 0)
))
const buildingCount = computed(() => (dash.value?.byBuilding || []).length)
const sectionMeta = computed(() => {
  const now = updated.value || '—'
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
      hint: `在办 ${active.value.length} 单 · 待归档 ${dash.value?.pendingArchive ?? '—'} 单 · 计时中 ${runningTimers.value.length} 单`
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
function openSection (next, group) {
  const valid = ['dashboard', 'tasks', 'operations', 'ledgers', 'people', 'settings']
  if (!valid.includes(next)) return
  const target = next === 'dashboard'
    ? { path: '/admin/' }
    : { path: '/admin/', query: { tab: next, group } }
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
const active = computed(() => orders.value.filter((o) => !['DONE', 'CLOSED', 'CANCELLED'].includes(o.status)))
const paused = computed(() => new Set(reviews.value.items.map(row => row.orderNo || row.no)))
const runningTimers = computed(() => (dash.value?.timers || []).filter(t => !t.t1 || !paused.value.has(t.no)))
const archive = computed(() => orders.value.filter(o => ['DONE', 'CLOSED'].includes(o.status)))

function leftOf (o) {
  if (paused.value.has(o.no) || o.verifyPaused) return '验收暂停'
  const t = timersOf(o, meta.value)
  const one = t.t1 || t.t2
  if (!one) return ''
  return `${t.t1 ? 'T1' : 'T2'} ${shortLeft(one.leftMs)}`
}

async function loadRisk () {
  riskError.value = ''
  try {
    const result = await adminApi.riskReviews()
    riskItems.value = result.items
  } catch (e) {
    riskError.value = describeError(e)
  }
}

async function refresh () {
  loading.value = true
  try {
    await Promise.all([load(), loadRisk()])
  } finally {
    loading.value = false
  }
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
      adminApi.aiReviews(1, 50).catch(() => null),
      aiSettingsApi.get().catch(() => null)
    ])
    updated.value = new Date().toLocaleTimeString('zh-CN', { hour12: false })
    dash.value = d
    ex.value = e
    orders.value = o.items || o || []
    cfg.value = c
    cfgDraft.value = { budgetLine: c.budgetLine, verifyHours: c.verifyHours, archiveDays: c.archiveDays }
    meta.value = m
    reviews.value = rv || { items: [], total: 0 }
    aiReviewCount.value = ar?.total ?? null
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
    keeper.value = '参数已保存'
    window.clearTimeout(keeperTimer)
    keeperTimer = window.setTimeout(() => { keeper.value = '' }, 3500)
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
    if (e.status === 409) {
      await load()
      err.value ||= '工单状态已变化，请核对最新状态后再确认配件到货。'
    } else {
      err.value = describeError(e)
    }
  } finally {
    busy.value = ''
  }
}

async function submitDecision (group, item, decision, reason) {
  if (busy.value || loading.value || !reason) throw new Error('请稍后重试')
  busy.value = 'decision'
  try {
    let message
    if (group === 'risk') {
      await adminApi.decideRiskReview(item.id, { decision, reason, orderVersion: item.orderVersion })
      message = item.orderNo + ' 风险复核已完成'
    } else if (group === 'review') {
      const result = await adminApi.reworkReview(item.no, { version: item.version, decision, reason })
      message = decision === 'APPROVE'
        ? '审查通过，已生成 ' + (result.reworkOrder?.no || '返修单')
        : item.no + ' 申请已驳回，继续验收或归档'
    } else if (group === 'exception' && item.kind === 'CANCEL_REQUEST') {
      await adminApi.adminCancel(item.no, { version: item.version, reason })
      message = item.no + ' 已批准撤销'
    } else {
      throw new Error('当前事项只读')
    }
    keeper.value = message
    window.clearTimeout(keeperTimer)
    keeperTimer = window.setTimeout(() => { keeper.value = '' }, 4500)
    await refresh()
  } catch (e) {
    if (e.status === 409) await refresh()
    throw e
  } finally {
    busy.value = ''
  }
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
    <aside class="desk-side">
      <div class="brand"><span class="logo">智</span><div>智居报修<small>后勤管理台</small></div></div>
      <nav aria-label="管理端功能导航">
        <template v-for="link in navigation" :key="link.key">
          <small v-if="link.key === 'dashboard'">工单管理</small>
          <small v-if="link.key === 'ledgers'">系统管理</small>
          <button type="button" :aria-label="link.title" :aria-current="section === link.key ? 'page' : undefined"
            :class="{ on: section === link.key }" @click="openSection(link.key)">
            <svg viewBox="0 0 24 24" aria-hidden="true"><path :d="link.icon" /></svg>
            {{ link.title }}
            <span v-if="link.key === 'tasks' && taskTotal" aria-hidden="true">{{ taskTotal }}</span>
          </button>
        </template>
      </nav>
      <footer><b>{{ user.name?.slice(0, 1) }}</b><div>{{ user.name }}<small>管理员</small></div><button @click="logout">退出</button></footer>
    </aside>
    <main class="desk-main">
      <header class="desk-top">
        <span>后勤维修部 <small> / {{ pageGroup }}</small></span>
        <button class="assistant" aria-label="打开 AI 工作台助手" @click="assistantOpen = true">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M10 3q1 8 8 9-7 1-8 9-1-8-8-9 7-1 8-9ZM19 2v6m-3-3h6"/></svg>
          工作台助手
        </button>
        <button class="refresh" :disabled="loading || !!busy" @click="refreshCurrent">刷新</button>
      </header>
      <div class="desk-wrap">
        <div class="headline"><h1>{{ pageTitle }}</h1><small>{{ pageHint }}</small></div>
        <template v-if="section === 'dashboard'">
          <p v-if="err || riskError" class="err" role="alert">{{ err || riskError }}</p>
          <section class="metrics" aria-label="运行概览">
            <button type="button" @click="openSection('tasks')">
              人工待办<strong>{{ dash && !riskError ? taskTotal : '—' }}</strong><small>风险、返修与例外合计</small>
            </button>
            <button type="button" @click="openSection('operations')">
              在办工单<strong>{{ dash?.active ?? '—' }}</strong><small>查看工单运行</small>
            </button>
            <button type="button" @click="openSection('operations', 'archive')">
              待归档<strong>{{ dash?.pendingArchive ?? '—' }}</strong><small>验收完成，等待归档</small>
            </button>
            <button type="button" @click="openSection('ledgers')">
              无管理员介入完成率<strong>{{ dash ? Math.round((dash.zeroManual?.rate ?? 0) * 100) + '%' : '—' }}</strong>
              <small>{{ dash?.zeroManual?.zero ?? 0 }} / {{ dash?.zeroManual?.total ?? 0 }} 张 · 查看统计口径</small>
            </button>
          </section>
          <div class="overview">
            <section class="box" aria-label="当前优先工单">
              <div class="line"><h2>当前优先工单</h2><button @click="openSection('operations')">查看全部 ›</button></div>
              <div v-for="o in active.slice(0, 5)" :key="o.no" class="order">
                <div><b>{{ o.desc || o.category }}</b><small>{{ o.location || o.room }} · {{ o.category }} · <span>{{ o.no }}</span></small></div>
                <span>{{ o.workerName || '—' }}<small>{{ leftOf(o) }}</small></span>
                <LevelPill :level="o.level" /><StatusPill :status="o.status" />
              </div>
              <p v-if="!active.length && !err">{{ loading ? '读取中…' : '当前没有在办工单' }}</p>
            </section>
            <div>
              <section class="box">
                <div class="line"><h2>待办分布</h2><button @click="openSection('tasks')">处理当前待办 ›</button></div>
                <div class="line">AI 风险复核<b>{{ riskError ? '—' : riskItems.length }}</b></div>
                <div class="line">返修审查<b>{{ reviews.total }}</b></div>
                <div class="line">例外事项<b>{{ ex?.total ?? '—' }}</b></div>
              </section>
              <section class="box">
                <h2>运行信息</h2>
                <div class="line">AI 配置<b>{{ !aiRuntime ? '暂不可用' : aiRuntime.mode === 'llm' ? '模型增强' : '规则模式' }}</b></div>
                <div class="line">AI 复核记录<b>{{ aiReviewCount ?? '—' }}</b></div>
                <div class="line">楼栋数<b>{{ buildingCount }}</b></div>
                <div class="line">参数来源<b>{{ cfg?.source || '—' }}</b></div>
                <button @click="openSection('ledgers')">打开台账与参数 ›</button>
              </section>
            </div>
          </div>
        </template>
        <TaskCenter v-else-if="section === 'tasks'" :risks="riskItems" :reviews="reviews.items"
          :exceptions="ex?.items || []" :orders="orders" :kinds="kindLabel" :busy="busy === 'decision'"
          :loading="loading" :error="err" :risk-error="riskError" :submit="submitDecision"
          @refresh="refresh" @keep="alertKeeper" />

        <template v-else-if="section === 'operations'">
          <p v-if="err" class="err">{{ err }}</p>

          <OrderDesk :active="active" :archive="archive" :timers="runningTimers" :initial-group="route.query.group" :busy="!!busy || loading"
            @arrived="partsArrived" @home="openSection('dashboard')" />
        </template>

        <template v-else-if="section === 'ledgers'">
          <p v-if="err" class="err">{{ err }}</p>

          <div class="ledger-grid">
            <section class="panel" aria-label="楼栋台账">
              <header><div><b>楼栋台账</b><small>按楼栋批量处理待派工单</small></div><span class="spacer" /><span class="hint">{{ buildingCount }} 栋</span></header>
              <article v-for="b in dash?.byBuilding || []" :key="b.buildingId" class="building">
                <div class="line"><h2>{{ b.buildingName }}</h2>
                  <button class="dbtn" :disabled="!!busy || loading" @click="assignPendingBuilding(b.buildingId)">{{ busy === 'assign-' + b.buildingId ? '派工中…' : '批量派待派单' }}</button>
                </div>
                <div class="totals"><span>在办 <b>{{ b.active }}</b></span><span>已完成 <b>{{ b.done }}</b></span><span>例外 <b>{{ b.exceptions }}</b></span></div>
              </article>
              <p v-if="!buildingCount" class="panel-foot">{{ loading ? '正在读取楼栋…' : '暂无楼栋记录' }}</p>
            </section>
            <section class="panel" aria-label="可调参数">
              <header><div><b>可调参数</b><small>保存后立即生效</small></div><span class="spacer" /><span class="hint">{{ cfg?.source || '—' }}</span></header>
              <div class="config-grid">
                <label><span>预算线（元）</span><input v-model.number="cfgDraft.budgetLine" class="in num" /></label>
                <label><span>验收超时（小时）</span><input v-model.number="cfgDraft.verifyHours" class="in num" /></label>
                <label><span>归档天数</span><input v-model.number="cfgDraft.archiveDays" class="in num" /></label>
              </div>
              <div class="config-actions"><button class="dbtn primary" type="button" :disabled="busy === 'cfg'" @click="saveCfg">{{ busy === 'cfg' ? '保存中…' : '保存参数' }}</button><small>保存后立即生效，请核对各项单位。</small></div>
            </section>
          </div>

          <section class="panel rule-panel" aria-label="口径与介入点">
            <header><div><b>管理员处理范围</b><small>工单处理规则</small></div><span class="spacer" /></header>
            <div class="rule-grid">
              <div class="rule-row"><span class="n">01</span><div><b>故障定级</b><div class="why">置信度较低时优先按高风险处理，记录判断依据并继续建单。</div></div></div>
              <div class="rule-row"><span class="n">02</span><div><b>缺件超预算</b><div class="why">金额超预算线进入例外清单，管理员据此决策；例外不改工单状态。</div></div></div>
              <div class="rule-row"><span class="n">03</span><div><b>返修审查</b><div class="why">每次返修都先由管理员核对，确认质量问题后才生成返修单。</div></div></div>
              <div class="rule-row"><span class="n">04</span><div><b>学生申请撤销</b><div class="why">师傅到门后，学生可提交申请。管理员批准后才会撤销工单。</div></div></div>
            </div>
            <div class="panel-foot">常规工单按队列流转，返修、撤销与风险事项请到待办中心核对。</div>
          </section>
        </template>

        <People v-else-if="section === 'people'" ref="peoplePanel" embedded />
        <ModelSettings v-else ref="settingsPanel" />
      </div>

      <div v-if="keeper" class="toast" role="status">{{ keeper }}</div>
      <AdminAssistant v-model:open="assistantOpen" />
    </main>
  </div>
</template>


<style scoped>
.admin-shell { grid-template-columns: 216px minmax(0,1fr); background: #f6f6f2; font-size: var(--body-size); line-height: 1.55; }
button, input { font: inherit; }
button { border: 0; color: var(--accent); background: none; cursor: pointer; min-height: 44px; }
button:disabled { opacity: .6; cursor: wait; }
button:hover { filter: brightness(.96); }
svg { flex: none; width: 19px; height: 19px; fill: none; stroke: currentColor; stroke-width: 1.7; stroke-linejoin: round; stroke-linecap: round; }
small, .tiny, .panel .hint { font-size: .8125rem; color: var(--ink-2); }
.desk-side { position: sticky; top: 0; height: 100dvh; display: flex; flex-direction: column; background: linear-gradient(180deg, #0c1a2b 0%, var(--navy) 100%); color: white; padding: 22px 14px 12px; }
.desk-side .brand { align-items: center; font-size: 17px; font-weight: 700; padding-inline: 6px; }
.desk-side .brand .logo { width: 39px; height: 39px; color: var(--navy); background: #fff9e8; font-size: 21px; }
.desk-side small { display: block; color: #bdcee4; font-size: 12px; font-weight: 400; }
.desk-side nav { flex: 1; overflow-y: auto; }
nav small { margin: 17px 12px 6px; }
.desk-side nav button { display: flex; gap: 13px; align-items: center; padding: 10px 12px; font-size: 14px; color: #e4edf8; }
.desk-side nav button.on { color: var(--navy); background: #fffaf0; font-weight: 700; }
.desk-side nav button.on::before { content: none; }
nav button span { margin-left: auto; min-width: 22px; border-radius: 6px; background: #869dbc35; }
.desk-side button:focus-visible { outline: 2px solid #eeac42; outline-offset: -3px; }
footer { display: flex; align-items: center; gap: 10px; border-top: 1px solid #ffffff29; padding-top: 12px; overflow-wrap: anywhere; }
footer b { display: grid; place-items: center; flex: none; width: 36px; height: 36px; border-radius: 50%; background: #ebf3fe; color: var(--navy); }
footer button { margin-left: auto; color: white; flex: none; min-width: 44px; }
.desk-top { padding: 10px 28px; gap: 10px; flex-wrap: wrap; background: #fffefa; }
.assistant, .refresh { display: flex; align-items: center; gap: 6px; font-weight: 600; padding-inline: 12px; border-radius: 10px; }
.assistant { margin-left: auto; background: #eaf1fc; color: #17488c; }
.refresh { border: 1px solid var(--control-line); color: var(--navy); }
.desk-wrap { padding: 24px 28px 48px; margin: auto; }
.headline, .line { display: flex; align-items: center; justify-content: space-between; gap: 8px; flex-wrap: wrap; }
.headline { margin-bottom: 18px; }
h1, h2 { margin: 0; font-size: var(--title-size); }
h2 { font-size: 17px; }
.metrics, .overview, .ledger-grid { display: grid; gap: 18px; align-items: start; }
.metrics { grid-template-columns: repeat(4,minmax(0,1fr)); margin-bottom: 18px; align-items: stretch; }
.metrics button, .box, .panel { border: 1px solid var(--line); background: white; border-radius: 18px; box-shadow: var(--sh-sm); }
.box, .metrics button { padding: 18px 20px; color: var(--ink); min-width: 0; }
.metrics button { text-align: left; font-weight: 600; }
.metrics button::after { content: '↗'; position: absolute; top: 16px; right: 15px; font-weight: 400; }
.metrics button { position: relative; padding-right: 30px; }
.metrics button:hover { border-color: var(--accent); text-decoration: none; }
.metrics button:first-child { background: linear-gradient(125deg, var(--navy), #1d4ed8); color: white; border-color: transparent; box-shadow: 0 10px 24px rgba(18,41,75,.16); }
.metrics button:first-child small { color: #e1ebfa; }
.metrics strong { display: block; font-size: 34px; line-height: 1.35; margin: 6px 0; }
.metrics small { font-weight: 400; }
.overview { grid-template-columns: minmax(0, 2fr) minmax(280px,1fr); }
.box + .box, .rule-panel { margin-top: 18px; }
.line { min-height: 42px; }
.order { display: grid; grid-template-columns: minmax(0,1fr) 80px auto auto; gap: 12px; padding: 16px 0; align-items: center; border-top: 1px solid var(--line); }
.order b { display: block; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.order small, .panel header small { display: block; margin-top: 4px; }
.panel { min-width: 0; overflow: auto; }
.panel header { padding: 16px; flex-wrap: wrap; }
.panel header b { font-size: 17px; }
.panel header small { font-weight: 400; }
.panel-foot { font-size: 13px; }
.ledger-grid, .rule-grid { display: grid; grid-template-columns: repeat(2,minmax(0,1fr)); }
.config-grid, .config-actions { padding: 16px; display: grid; gap: 12px; }
.config-grid label { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 10px; }
.config-grid input { width: min(100%, 145px); border: 1px solid var(--control-line); border-radius: 10px; padding: 10px; }
.building { padding: 12px 20px 18px; }
.building + .building { border-top: 1px solid var(--line); }
.building .dbtn { min-height: 44px; color: var(--accent); }
.totals { display: grid; grid-template-columns: repeat(3,minmax(0,1fr)); gap: 10px; margin-top: 10px; padding: 12px; border-radius: 10px; background: #f4f7fa; color: var(--ink-2); }
.totals b { font-size: 19px; margin-left: 5px; color: var(--ink); }
.config-grid { gap: 18px; padding: 22px 20px; }
.config-grid input { font-size: 16px; min-height: 46px; }
.config-actions { padding: 0 20px 20px; }
.config-actions button { min-height: 46px; }
.rule-grid { padding: 16px; gap: 12px; }
.rule-row { display: flex; gap: 12px; padding: 16px; background: #f5f7fa; border-radius: 12px; }
.rule-row .n { font-weight: bold; font-size: 16px; }
.n { color: var(--accent); }
.why { color: var(--ink-2); margin-top: 5px; }
.err { color: var(--danger); }
.toast { position: fixed; bottom: 24px; left: 50%; transform: translateX(-50%); padding: 12px; background: var(--navy); color: white; border-radius: 10px; z-index: 40; }
@media (max-width: 1100px) {
  .desk.admin-shell { grid-template-columns: minmax(0,1fr); }
  .desk-side { display: grid; position: static; grid-template-columns: 1fr auto; gap: 8px; height: auto; padding: 10px 16px; }
  .desk-side nav { display: grid; grid-template-columns: repeat(6, minmax(0,1fr)); grid-column: 1/-1; order: 3; gap: 4px; }
  .desk-side .brand, footer { padding: 0; border: 0; }
  .desk-side nav small, footer b { display: none; }
  .desk-side nav button { padding: 6px; gap: 5px; justify-content: center; }
  .ledger-grid { grid-template-columns: minmax(0,1fr); }
}
@media (max-width: 900px) {
  .desk-side nav { grid-template-columns: repeat(3, minmax(0,1fr)); }
  .desk-wrap { padding: 18px 14px 40px; }
  .desk-top { padding: 8px 14px; }
  .overview, .rule-grid { grid-template-columns: minmax(0,1fr); }
  .metrics { grid-template-columns: repeat(2, minmax(0,1fr)); gap: 10px; }
}
@media (max-width: 600px) {
  .desk-side { padding: 10px; }
  .desk-side nav button { font-size: 13px; gap: 4px; }
  .desk-side nav button span, .desk-top small, footer div { display: none; }
  .desk-top { font-size: 13px; gap: 6px; }
  .assistant, .refresh { padding-inline: 8px; }
  .metrics button { padding: 14px; }
  .metrics button::after { display: none; }
  .order { grid-template-columns: 1fr auto auto; }
  .order > div { grid-column: 1/-1; min-width: 0; }
}
@media (max-width: 365px) { nav svg, .assistant svg { display: none; } }
</style>

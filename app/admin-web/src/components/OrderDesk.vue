<script setup>
import { computed, nextTick, ref, watch } from 'vue'
import { adminApi } from '../api/orders'
import { describeError } from '../api/request'
import { STATUS, shortLeft } from '../constants/status'
import OrderEvidence from './OrderEvidence.vue'
import StatusPill from './StatusPill.vue'
import LevelPill from './LevelPill.vue'

const props = defineProps({ initialGroup: String, active: Array, archive: Array, timers: Array, busy: Boolean })
defineEmits(['arrived', 'home'])
const scope = ref(props.initialGroup === 'archive' ? 'archive' : 'active')
const query = ref('')
const status = ref('')
const selected = ref('')
const showing = ref(false)
const detail = ref(null)
const pending = ref(false)
const error = ref('')
const retry = ref(0)
const evidence = ref(null)
const queue = ref(null)
const timerMap = computed(() => new Map(props.timers.map(row => [row.no, row.t1 || row.t2])))
const groups = computed(() => [
  { id: 'active', label: '在办工单', rows: props.active },
  { id: 'timer', label: '计时中', rows: props.timers },
  { id: 'archive', label: '最近归档', rows: props.archive }
])
const current = computed(() => groups.value.find(g => g.id === scope.value))
const statuses = computed(() => [...new Set(current.value.rows.map(o => o.status).filter(Boolean))])
const rows = computed(() => current.value.rows.filter(o => {
  if (status.value && status.value !== o.status) return false
  return [o.no, o.desc, o.room, o.location, o.building, o.category, o.workerName].join(' ').toLowerCase().includes(query.value.trim().toLowerCase())
}))
const chosen = computed(() => rows.value.find(o => o.no === selected.value) || rows.value[0])
const timer = computed(() => timerMap.value.get(chosen.value?.no))
const manualCount = computed(() => (detail.value?.events || []).filter(e => e.manual === 1).length)

watch(statuses, values => { if (!values.includes(status.value)) status.value = '' })
watch([chosen, retry], async ([row], _, onCleanup) => {
  let stale = false
  onCleanup(() => { stale = true })
  detail.value = null
  error.value = ''
  pending.value = !!row
  if (!row) { showing.value = false; return }
  try {
    const data = await adminApi.detail(row.no)
    if (data.no !== row.no) throw new Error('工单不匹配，请刷新重试')
    if (!stale) detail.value = data
  } catch (e) {
    if (!stale) error.value = describeError(e)
  } finally {
    if (!stale) pending.value = false
  }
}, { immediate: true })

function changeGroup (id) {
  scope.value = id
  selected.value = status.value = query.value = ''
  showing.value = false
}
async function choose (no) {
  selected.value = no
  showing.value = true
  await nextTick()
  evidence.value?.focus({ preventScroll: true })
  if (evidence.value?.getBoundingClientRect().top < 64) evidence.value.scrollIntoView()
}
async function back () {
  showing.value = false
  await nextTick()
  queue.value?.querySelector('[aria-pressed=true]')?.focus()
}
</script>

<template>
  <div class="desk-orders" :class="{ showing }">
    <div class="filters">
      <button v-for="g in groups" :key="g.id" :aria-pressed="scope === g.id" @click="changeGroup(g.id)">{{ g.label }}　{{ g.rows.length }}</button>
    </div>
    <div class="workspace">
      <section ref="queue" class="box queue" :aria-label="current.label">
        <h2>工单队列 · {{ rows.length }}</h2>
        <input v-model="query" type="search" aria-label="搜索工单" placeholder="单号、位置、故障或师傅" />
        <select v-if="statuses.length" v-model="status" aria-label="筛选工单状态">
          <option value="">全部状态</option>
          <option v-for="value in statuses" :key="value" :value="value">{{ STATUS[value] || value }}</option>
        </select>
        <div class="entries">
          <button v-for="o in rows" :key="o.no" class="entry" :aria-pressed="chosen?.no === o.no" @click="choose(o.no)">
            <div class="line"><small>{{ o.statusAt?.slice(5,16) || (o.t1 || o.t2)?.label }}</small><StatusPill v-if="o.status" :status="o.status" /></div>
            <b>{{ o.desc || o.category || o.room }}</b>
            <small>{{ o.location || [o.building, o.room].filter(Boolean).join(' · ') }}　{{ o.workerName }}</small>
            <small>{{ o.no }} <template v-if="o.reworkOf"> · 返修 R{{ o.reworkIndex }}</template></small>
            <small v-if="timerMap.get(o.no)">{{ timerMap.get(o.no).label }} · {{ shortLeft(timerMap.get(o.no).leftMs) }}</small>
          </button>
        </div>
        <p v-if="!rows.length">{{ busy ? '正在加载…' : '当前条件下没有工单' }}</p>
      </section>
      <section v-if="chosen" ref="evidence" class="box evidence" aria-label="工单详情" tabindex="-1">
        <button class="back" @click="back">‹ 返回队列</button>
        <div class="line"><h2>{{ detail?.category || '工单' }} · 详情</h2><StatusPill v-if="detail" :status="detail.status" /></div>
        <small>{{ chosen.no }}</small>
        <p v-if="pending" role="status">正在读取工单…</p>
        <p v-else-if="error" role="alert">{{ error }} <button @click="retry++">重试</button></p>
        <OrderEvidence v-else-if="detail" :key="detail.no" :order="detail" />
      </section>
      <aside v-if="detail" class="box progress" aria-label="当前进度">
        <h2>当前进度</h2>
        <div class="state"><b>{{ STATUS[detail.status] }}</b><LevelPill :level="detail.level" /></div>
        <small>状态时间</small><p>{{ detail.statusAt || chosen.statusAt || '—' }}</p>
        <small>维修师傅</small><p>{{ detail.workerName || '待派工' }}</p>
        <p v-if="detail.verifyPaused || detail.reworkReview?.status === 'PENDING'">返修审查中，验收计时已暂停。</p>
        <template v-else-if="timer">
          <small>{{ timer.label }} · {{ detail.status === 'DONE' ? 'T2' : 'T1' }}</small>
          <p>{{ shortLeft(timer.leftMs) }}</p><small>起算时间　{{ timer.from }}</small>
        </template>
        <p>返修 {{ detail.reworkCount || 0 }} 次 · 人工介入 {{ manualCount }} 步</p>
        <template v-if="detail.status === 'PARTS'">
          <h3>{{ detail.partsName || '配件' }} · {{ detail.partsAmount != null && detail.partsAmount !== '' ? '¥' + detail.partsAmount : '金额待确认' }}</h3>
          <p>预计到货　{{ detail.partsEta || '待确认' }}</p>
          <button class="primary" :disabled="busy" @click="$emit('arrived', detail)">确认配件到货</button>
        </template>
        <button v-else @click="$emit('home')">返回监测台</button>
        <details><summary>查看排队与计时规则</summary>
          <p>工单按安全要求、截止时间、紧急度、提交时间依次排序。楼栋仅用于合并上门任务。</p>
          <p>T1 从师傅完工开始计算验收时间，T2 从学生签字开始计算归档时间。</p>
        </details>
      </aside>
    </div>
  </div>
</template>

<style scoped>
.desk-orders { font-size: 14px; line-height: 1.6; overflow-wrap: anywhere; }
.workspace { display: grid; grid-template-columns: minmax(238px, 1fr) minmax(0, 1.85fr) minmax(220px, 1fr); gap: 16px; align-items: start; }
.box { background: white; border-radius: 16px; box-shadow: var(--sh-sm); padding: 20px; border: 1px solid var(--line); min-width: 0; }
h2, h3 { font-size: 17px; margin: 0; }
.filters, .line, .state { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.line, .state { justify-content: space-between; }
.filters { margin-bottom: 16px; }
button, input, select { min-height: 44px; border-radius: 10px; border: 1px solid var(--control-line); padding: 8px 12px; font: inherit; color: inherit; background: white; }
button { font-weight: 600; cursor: pointer; }
button:hover, button[aria-pressed=true] { border-color: var(--accent); background: #edf4ff; color: #123d86; }
input, select, .entry, .progress button { display: block; width: 100%; margin-top: 10px; }
.entries { max-height: max(380px,calc(100dvh - 414px)); overflow-y: auto; padding: 4px; margin: 0 -4px; }
.entry { text-align: left; padding: 12px; border-color: var(--line); }
.entry b { display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden; margin: 6px 0; }
small { display: block; font-size: 13px; color: var(--ink-2); }
.state { margin: 14px 0; padding: 12px; background: #eef4f8; border-radius: 10px; }
p { margin: 4px 0 16px; }
.primary { color: white; background: var(--accent); }
details { margin-top: 18px; }
summary { cursor: pointer; color: var(--accent); }
.back { display: none; }
@media(max-width:1279px) {
  .workspace { grid-template-columns: 32% minmax(0,1fr); }
  .queue { grid-row: span 2; }
  .progress { grid-column: 2; }
}
@media(max-width:899px) {
  .workspace { grid-template-columns: minmax(0,1fr); }
  .progress { grid-column: 1; }
  .entries { max-height: none; }
  .showing .queue, .desk-orders:not(.showing) :is(.evidence,.progress) { display: none; }
  .back { display: block; margin-bottom: 12px; }
  input, select { font-size: 16px; }
}
</style>

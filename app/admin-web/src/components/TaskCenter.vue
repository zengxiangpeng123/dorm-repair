<script setup>
import { computed, nextTick, reactive, ref, watch } from 'vue'
import { adminApi } from '../api/orders'
import { describeError } from '../api/request'
import OrderEvidence from './OrderEvidence.vue'
import StatusPill from './StatusPill.vue'

const props = defineProps({
  risks: Array, reviews: Array, exceptions: Array, orders: Array, kinds: Object,
  loading: Boolean, error: String, riskError: String, busy: Boolean,
  submit: { type: Function, required: true }
})
const emit = defineEmits(['keep', 'refresh'])
const group = ref('')
const search = ref('')
const kind = ref('ALL')
const selected = ref('')
const detailOpen = ref(false)
const evidence = ref(null)
const list = ref(null)
const order = ref(null)
const fetchError = ref('')
const pending = ref(false)
const drafts = reactive(new Map())
const groups = computed(() => [
  { id: 'risk', name: 'AI 风险复核', rows: props.risks },
  { id: 'review', name: '返修审查', rows: props.reviews },
  { id: 'exception', name: '例外事项', rows: props.exceptions }
])
const current = computed(() => groups.value.find(g => g.id === group.value) ||
  groups.value.find(g => g.rows.length) || groups.value[0])
const isRisk = computed(() => current.value.id === 'risk')
const isReview = computed(() => current.value.id === 'review')
const number = row => row.orderNo || row.no
const keyOf = row => [current.value.id, number(row), row.id].join('/')
const byNumber = computed(() => new Map(props.orders.map(o => [o.no, o])))
const summary = row => byNumber.value.get(number(row))
const rows = computed(() => current.value.rows.filter(row => {
  if (current.value.id === 'exception' && kind.value !== 'ALL' && kind.value !== row.kind) return false
  const ticket = summary(row)
  return [number(row), row.location, row.reason, row.basis, row.detail, ticket?.desc, ticket?.location]
    .join(' ').toLowerCase().includes(search.value.trim().toLowerCase())
}))
const item = computed(() => rows.value.find(row => keyOf(row) === selected.value) || rows.value[0])
const activeKey = computed(() => item.value ? keyOf(item.value) : '')
const draft = computed(() => drafts.get(activeKey.value))
const cancel = computed(() => item.value?.kind === 'CANCEL_REQUEST')
const readOnly = computed(() => !isRisk.value && !isReview.value && !cancel.value)
const problem = computed(() => props.error || (isRisk.value && props.riskError))
const locked = computed(() => props.busy || props.loading || pending.value || !!problem.value || !order.value)
const minimum = computed(() => isRisk.value ? 1 : 2)
const disabled = computed(() => locked.value || draft.value.reason.trim().length < minimum.value)
watch(activeKey, key => {
  if (!key) {
    detailOpen.value = false
    return
  }
  if (!drafts.has(key)) drafts.set(key, { reason: '', decision: '', error: '' })
}, { immediate: true, flush: 'sync' })

// 每次刷新换用新对象。切换队列时丢弃上一单的迟到响应。
const retry = ref(0)
watch([item, retry], async ([row], _, onCleanup) => {
  order.value = null
  fetchError.value = ''
  pending.value = false
  if (!row) return
  let stale = false
  onCleanup(() => { stale = true })
  pending.value = true
  try {
    const detail = await adminApi.detail(number(row))
    if (stale) return
    if (detail.no !== number(row)) throw new Error('工单不匹配，请刷新后重试')
    order.value = detail
  } catch (e) {
    if (!stale) fetchError.value = describeError(e)
  } finally {
    if (!stale) pending.value = false
  }
}, { immediate: true })

function switchGroup (id) {
  group.value = id
  selected.value = ''
  search.value = ''
  kind.value = 'ALL'
  detailOpen.value = false
}

async function select (row) {
  selected.value = keyOf(row)
  detailOpen.value = true
  await nextTick()
  evidence.value?.focus({ preventScroll: true })
  if (evidence.value?.getBoundingClientRect().top < 70) evidence.value.scrollIntoView()
}

async function back () {
  detailOpen.value = false
  await nextTick()
  list.value?.querySelector('[aria-pressed=true]')?.focus()
}

async function decide (decision) {
  if (disabled.value || readOnly.value) return
  const key = activeKey.value
  const text = draft.value
  const no = number(item.value)
  text.error = ''
  try {
    await props.submit(current.value.id, item.value, decision, text.reason.trim())
    text.reason = text.decision = ''
    if (activeKey.value !== key) drafts.delete(key)
  } catch (e) {
    text.error = no + ' · ' + describeError(e)
    if (activeKey.value !== key) conflict.value = text.error + '。原意见未提交：' + text.reason
  }
}
const conflict = ref('')
</script>

<template>
  <div class="center" :class="{ showing: detailOpen }">
    <div class="types" aria-label="待办类型">
      <section v-for="g in groups" :key="g.id" :aria-label="g.name">
        <button :aria-pressed="current.id === g.id" :disabled="busy" @click="switchGroup(g.id)">
          {{ g.name }} <b>{{ g.rows.length }}</b>
        </button>
      </section>
    </div>
    <p v-if="riskError || error" role="alert">{{ error || riskError }} <button @click="emit('refresh')">重新加载</button></p>
    <p v-if="conflict" role="alert">{{ conflict }} <button @click="conflict = ''">关闭</button></p>
    <div class="workspace" :aria-busy="loading">
      <section ref="list" class="box queue" aria-label="待办队列">
        <h2>工单队列 · {{ rows.length }}</h2>
        <input v-model="search" type="search" aria-label="搜索待办" placeholder="单号、地点或描述" :disabled="busy" />
        <select v-if="current.id === 'exception'" v-model="kind" aria-label="例外类型" :disabled="busy">
          <option value="ALL">全部例外</option>
          <option v-for="(label, code) in kinds" :key="code" :value="code">{{ label }}</option>
        </select>
        <button v-for="row in rows" :key="keyOf(row)" class="entry" :aria-pressed="row === item" :disabled="busy" @click="select(row)">
          <small>{{ row.kindLabel || current.name }} · {{ (row.requestedAt || summary(row)?.statusAt)?.slice(5, 16) || '时间未知' }}</small>
          <b>{{ summary(row)?.desc || row.reason || row.basis || row.detail }}</b>
          <small>{{ row.location || summary(row)?.location }} · {{ summary(row)?.workerName || row.workerName || row.workerId || '待派' }}</small>
          <small>{{ number(row) }}</small>
        </button>
        <p v-if="!rows.length" role="status">{{ loading ? '加载中…' : problem ? '队列暂不可用' : search || kind !== 'ALL' ? '无匹配事项' : '当前无待处理事项' }}</p>
      </section>
      <template v-if="item">
        <section ref="evidence" tabindex="-1" class="box evidence" aria-label="工单证据">
          <button class="back" @click="back">‹ 返回队列</button>
          <div class="title"><h2>{{ order?.category || item.kindLabel || current.name }} · 工单详情</h2><StatusPill v-if="order" :status="order.status" /></div>
          <small>{{ number(item) }}</small>
          <p v-if="pending" role="status">正在读取工单…</p>
          <p v-else-if="fetchError" role="alert">{{ fetchError }} <button @click="retry++">重试</button></p>
          <OrderEvidence v-else-if="order" :key="activeKey" :order="order" :item="item" :is-risk="isRisk">
            <template v-if="isRisk">
              <h3>模型建议 · {{ item.currentLevel || '未定级' }} → {{ item.proposedLevel }}</h3>
              <p>{{ item.category }} · {{ item.basis }}</p>
            </template>
            <template v-else-if="isReview">
              <h3>{{ item.attemptNo > 1 ? '再次申请' : '首次申请' }} · 历史返修 {{ item.reworkCount }} 次</h3>
              <p>{{ item.reason }}</p>
            </template>
            <template v-else><h3>例外说明</h3><p>{{ item.detail }}</p></template>
          </OrderEvidence>
        </section>
        <section class="box decision" aria-label="人工决定">
          <h2>{{ isRisk ? '风险复核' : isReview ? '返修审查' : cancel ? '撤销审批' : '处理说明' }}</h2>
          <small>{{ number(item) }}</small>
          <p v-if="readOnly">此例外仅供核对，不改变工单状态。</p>
          <template v-else>
            <p v-if="isRisk">确认后紧急程度调整为「{{ item.proposedLevel }}」。驳回将保留原定级。</p>
            <div v-else class="buttons">
              <button v-if="isReview" :aria-pressed="draft.decision === 'REJECT'" :disabled="locked" @click="draft.decision = 'REJECT'">驳回申请</button>
              <button v-else :disabled="locked" @click="draft.decision = ''; emit('keep', item)">先不动</button>
              <button :aria-pressed="draft.decision === 'APPROVE'" :disabled="locked" @click="draft.decision = 'APPROVE'">{{ cancel ? '批准撤销' : '确认返修' }}</button>
            </div>
            <template v-if="isRisk || draft.decision">
              <p v-if="cancel">批准后工单将取消，决定会写入事件记录。</p>
              <p v-else-if="isReview">{{ draft.decision === 'APPROVE' ? '批准后原单进入返修中，生成新的返修子单。' : '驳回后不生成子单，原单继续验收或归档。' }}</p>
              <label>{{ isRisk ? '复核意见' : cancel ? '管理员决定原因' : '审查意见' }}
                <textarea v-model="draft.reason" rows="4" required :maxlength="isRisk ? 300 : undefined" :disabled="busy" :placeholder="'请输入理由，至少 ' + minimum + ' 个字'" />
              </label>
              <p v-if="draft.error" role="alert">{{ draft.error }}</p>
              <div v-if="isRisk" class="buttons">
                <button :disabled="disabled" @click="decide('REJECT')">驳回建议</button>
                <button class="primary" :disabled="disabled" @click="decide('APPROVE')">确认升险</button>
              </div>
              <div v-else class="buttons">
                <button :disabled="busy" @click="draft.decision = ''">取消</button>
                <button class="primary" :disabled="disabled" @click="decide(draft.decision)">{{ cancel ? '确认撤销' : '提交审查' }}</button>
              </div>
            </template>
            <p v-if="busy" role="status">正在提交，请稍候…</p>
            <p v-else-if="locked && !pending">信息不完整，请刷新工单后再处理。</p>
          </template>
        </section>
      </template>
    </div>
  </div>
</template>

<style scoped>
.center { font-size: var(--body-size); line-height: 1.6; overflow-wrap: anywhere; }
.types, .title, .buttons { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
.types { margin-bottom: 16px; }
.types b { margin-left: 6px; }
.workspace { display: grid; grid-template-columns: 23% minmax(0, 1fr) 30%; gap: 18px; align-items: start; }
.box { scroll-margin-top: 84px; padding: 20px; min-width: 0; border-radius: 16px; border: 1px solid var(--line); background: white; box-shadow: var(--sh-sm); }
.title { justify-content: space-between; }
h2, h3 { margin: 0; font-size: 17px; }
h3, label, summary { display: block; margin: 16px 0 4px; font-size: 14px; font-weight: 650; }
p { margin: 8px 0; white-space: pre-wrap; color: var(--ink-2); }
small, dt { display: block; color: var(--ink-2); font-size: 13px; }
button, input, textarea, select { border: 1px solid var(--control-line); border-radius: 10px; font: inherit; font-weight: 400; min-height: var(--touch); padding: 8px 12px; background: white; color: inherit; }
input, textarea, select, .entry { display: block; margin-top: 10px; width: 100%; resize: vertical; }
button { cursor: pointer; font-weight: 600; }
button:disabled { opacity: .57; cursor: not-allowed; }
button:not(:disabled):hover, [aria-pressed=true] { background: #ecf3ff; border-color: var(--accent); color: #133e88; }
.buttons { margin-top: 16px; }
.buttons button { flex: 1; }
.primary, .primary:not(:disabled):hover { background: var(--accent); color: white; }
.entry { text-align: left; border-radius: 12px; padding: 12px; }
.entry b { display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden; margin-block: 5px; }
[role=alert] { color: var(--danger); }
.back { display: none; }
@media (max-width: 1279px) {
  .workspace { grid-template-columns: minmax(220px, 30%) minmax(0, 1fr); }
  .queue { grid-row: span 2; }
  .decision { grid-column: 2; }
}
@media (max-width: 899px) {
  .workspace { grid-template-columns: minmax(0, 1fr); }
  .decision { grid-column: 1; }
  .showing .queue, .center:not(.showing) :is(.evidence,.decision) { display: none; }
  .back { display: block; margin-bottom: 14px; }
  .box { padding: 16px; }
  input, select, textarea { font-size: 16px; }
}
</style>

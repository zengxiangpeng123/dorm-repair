<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import BottomNav from '../../components/BottomNav.vue'
import StatusPill from '../../components/StatusPill.vue'
import LevelPill from '../../components/LevelPill.vue'
import ProtectedImage from '../../components/ProtectedImage.vue'
import { studentApi } from '../../api/orders'
import { describeError } from '../../api/request'
import { EVENT, shortWindow, shortLeft, steps } from '../../constants/status'
import { timersOf, toneOf } from '../../constants/timers'

const route = useRoute()
const router = useRouter()
const no = route.params.no || route.query.no
const o = ref(null)
const meta = ref(null)
const events = ref([])
const loading = ref(true)
const err = ref('')
const ok = ref('')
const busy = ref('')
const nowTick = ref(Date.now())
const sheet = ref(null) // 'accept' | 'reject' | 'cancel' | 'cancelRequest'

const form = ref({ signerName: '', reason: '' })
let timer = null

const tm = computed(() => timersOf(o.value, meta.value, nowTick.value))
const vModal = { mounted: el => el.showModal() }
const progressText = computed(() => {
  const item = o.value
  if (item.reworkReview?.status === 'PENDING') return '返修申请等待管理员审查'
  return ({
    PENDING: '报修已提交，等待派工',
    ASSIGNED: (item.workerName || '维修师傅') + ' 已接到派工',
    REPAIRING: '师傅已到门，正在维修',
    PARTS: '等待配件到货',
    VERIFYING: '维修已完成，请核对完工记录',
    DONE: '验收完成，等待归档',
    CLOSED: '已归档，可查看历史记录',
    REWORKING: '返修处理中',
    CANCELLED: '报修已撤销'
  })[item.status] || item.statusLabel
})
const stepList = computed(() => (o.value ? steps(o.value) : []))
const canCancel = computed(() => o.value && (o.value.status === 'PENDING' || (o.value.status === 'ASSIGNED' && !o.value.arriveAt)))
const afterPhotos = computed(() => (o.value?.photosAfter || []).length)
const mismatch = computed(
  () => o.value && ['VERIFYING', 'DONE', 'CLOSED'].includes(o.value.status) && afterPhotos.value === 0
)

async function load () {
  try {
    const [d, m] = await Promise.all([studentApi.detail(no), studentApi.meta()])
    o.value = d
    meta.value = m
    events.value = d.events || []
    err.value = ''
  } catch (e) {
    err.value = describeError(e)
  } finally {
    loading.value = false
  }
}

async function fire (path, body, tag) {
  busy.value = tag
  err.value = ''
  try {
    const r = await path(o.value.no, { ...body, version: o.value.version })
    sheet.value = null
    form.value = { signerName: '', reason: '' }
    await load()
    if (tag === 'cancelRequest') {
      ok.value = '撤销申请已提交，等待管理员审查。'
    }
  } catch (e) {
    err.value = describeError(e)
    // 409 说明别人动过这张单，顺手刷一下，别让学生看着旧状态反复点
    if (e.status === 409) {
      sheet.value = null
      await load()
      err.value ||= '工单状态已更新，请核对后再操作。'
    }
  } finally {
    busy.value = ''
  }
}

function openSheet (kind) {
  form.value = { signerName: o.value.studentName || '', reason: '' }
  sheet.value = kind
}

function confirmSheet () {
  if (sheet.value === 'accept') {
    if (!form.value.signerName.trim()) return
    fire(studentApi.accept, { signerName: form.value.signerName.trim() }, 'accept')
  } else if (sheet.value === 'reject') {
    if (form.value.reason.trim().length < 2) return
    fire(studentApi.reworkRequest, { reason: form.value.reason.trim() }, 'reject')
  } else if (sheet.value === 'cancel') {
    fire(studentApi.cancel, { reason: form.value.reason.trim() || '不需要修了' }, 'cancel')
  } else if (sheet.value === 'cancelRequest') {
    if (form.value.reason.trim().length < 2) return
    fire(studentApi.cancelRequest, { reason: form.value.reason.trim() }, 'cancelRequest')
  }
}

function fmtAt (s) {
  return s ? String(s).slice(5, 16) : ''
}

onMounted(() => {
  load()
  timer = setInterval(() => { nowTick.value = Date.now() }, 1000)
})
onUnmounted(() => clearInterval(timer))
</script>

<template>
  <header class="top">
    <button class="back" aria-label="我的报修" @click="router.push('/student/list')">←</button>
    <div><h1>工单详情</h1><small class="muted">{{ no }}</small></div>
  </header>
  <div v-if="loading" class="empty" role="status">加载中…</div>
  <div v-else-if="!o" class="empty" role="alert">{{ err || '找不到这张单' }} <button class="dbtn" @click="load">重试</button></div>
  <div v-else class="body has-dock">
    <section class="card">
      <div class="subject"><h2>{{ o.desc }}</h2><StatusPill :status="o.status" /></div>
      <p class="muted">{{ o.building }} · {{ o.floor }}F · {{ o.room }} 室　{{ o.category }}</p>
      <div class="row"><LevelPill :level="o.level" />{{ shortWindow(o.window) || '全天' }}</div>
      <p class="progress">{{ progressText }}</p>
      <div v-if="o.reworkReview && o.reworkReview.status !== 'PENDING'" class="note" :data-tone="o.reworkReview.status === 'REJECTED' ? 'bad' : 'ok'">
        {{ o.reworkReview.status === 'APPROVED' ? '返修已批准，请到报修列表查看返修单' : '返修申请已驳回' }}
        <span v-if="o.reworkReview.decisionReason"> · {{ o.reworkReview.decisionReason }}</span>
      </div>
      <div class="steps">
        <div v-for="(s, i) in stepList" :key="i" :data-s="s.state">{{ s.label }}</div>
      </div>
    </section>
    <section v-if="afterPhotos || mismatch" class="card">
      <div class="card-hd"><h3>{{ o.workerName || '维修师傅' }} · 完工记录</h3><span class="hint">{{ afterPhotos }} 张</span></div>
      <div v-if="mismatch" class="note" data-tone="bad">当前工单缺少完工照片，请联系后勤核对。</div>
      <div v-else class="photos">
        <ProtectedImage v-for="(url,i) in o.photosAfter" :key="url" zoom :src="url" :alt="'完工照片 ' + (i + 1)" />
      </div>
      <p v-if="o.finishAt" class="muted">{{ o.finishAt }} 完工</p>
    </section>

    <!-- 返修关系：新单指向原单，原单上记次数 -->
    <div v-if="o.reworkOf" class="card rework-strip">
      <span class="tag">返修单 · 第 {{ o.reworkIndex }} 次</span>
      <div class="tx">
        <b>这张是返修单</b>
        <span class="tiny muted">原单 <span class="num">{{ o.reworkOf }}</span> 挂在「返修中」，位置、照片和历史都继承过来；紧急度往上提了一档（已经最紧急就停在紧急）。</span>
      </div>
      <button class="dbtn sm" @click="router.push({ path: '/student/detail', query: { no: o.reworkOf } })">看原单</button>
    </div>
    <div v-else-if="o.reworkCount > 0" class="card rework-strip">
      <span class="tag">已返修 {{ o.reworkCount }} 次</span>
      <div class="tx">
        <b>这单有过返修</b>
        <span class="tiny muted">每次返修申请经管理员审查通过后，才生成一张 -R 的新单在原位置重排队；同一单返修到 2 次会进管理端「反复返修」清单。</span>
      </div>
    </div>

    <!-- 两颗计时器：起点不一样，不要合成一颗 -->
    <div v-if="tm.t1" class="card">
      <div class="card-hd"><h3>自动验收倒计时</h3><span class="hint">T1</span></div>
      <div class="timerbox" :data-tone="toneOf(tm.t1.leftMs, tm.t1.total)">
        <div>
          <div class="lb">{{ tm.t1.label }}</div>
          <div class="sub">起点：师傅完工 {{ tm.t1.from }}</div>
        </div>
        <div class="val num">{{ shortLeft(tm.t1.leftMs) }}</div>
      </div>
      <div class="note" data-tone="info" style="margin-top: 9px">
        满 {{ meta?.verifyHours ?? 168 }} 小时没回应，系统自己确认完成，记成"系统自动"，不算人工。
      </div>
    </div>

    <div v-if="tm.t2" class="card">
      <div class="card-hd"><h3>归档倒计时</h3><span class="hint">T2</span></div>
      <div class="timerbox" :data-tone="toneOf(tm.t2.leftMs, tm.t2.total)">
        <div>
          <div class="lb">{{ tm.t2.label }}</div>
          <div class="sub">起点：学生签字 {{ tm.t2.from }}</div>
        </div>
        <div class="val num">{{ shortLeft(tm.t2.leftMs) }}</div>
      </div>
      <div class="note" style="margin-top: 9px">
        满 {{ meta?.archiveDays ?? 7 }} 天转只读。归档之后管理端才回看，不回改在办的单。
      </div>
    </div>

    <div class="card">
      <div class="card-hd"><h3>处理记录</h3><span class="hint">共 {{ events.length }} 步</span></div>
      <div class="tl">
        <div
          v-for="(e, i) in events" :key="e.seq || i" class="ev"
          :data-s="i === events.length - 1 ? 'now' : 'done'"
        >
          <div class="t num">{{ fmtAt(e.at) }}</div>
          <div class="d">
            {{ EVENT[e.event] || e.event }}
            <span v-if="e.manual === 0" class="pill plain tiny" data-st="ASSIGNED">系统自动</span>
          </div>
          <div class="tiny muted">{{ e.actorName }}{{ e.note ? ' · ' + e.note : '' }}</div>
        </div>
      </div>
    </div>

    <div class="card">
      <div class="card-hd"><h3>维修人员与时间</h3></div>
      <div class="kv"><span class="k">师傅</span><span class="v">{{ o.workerName || '还没派到' }}</span></div>
      <div class="kv"><span class="k">派工</span><span class="v num">{{ o.assignedAt || '—' }}</span></div>
      <div class="kv"><span class="k">到门</span><span class="v num">{{ o.arriveAt || '—' }}</span></div>
      <div class="kv"><span class="k">完工</span><span class="v num">{{ o.finishAt || '—' }}</span></div>
      <div v-if="o.signAt" class="kv"><span class="k">签字</span><span class="v num">{{ o.signAt }}</span></div>
    </div>

    <section class="card">
      <div class="card-hd"><h3>现场照片</h3><span class="hint">{{ o.photosBefore?.length || 0 }} 张</span></div>
      <div v-if="o.photosBefore?.length" class="photos">
        <ProtectedImage v-for="(url,i) in o.photosBefore" :key="url" zoom :src="url" :alt="'现场照片 ' + (i + 1)" />
      </div>
      <small v-else class="muted">暂无现场照片</small>
    </section>

    <div v-if="o.partsName" class="card">
      <div class="card-hd"><h3>缺的配件</h3><span class="hint">{{ o.partsEta || '' }}</span></div>
      <div class="money">
        <div><div class="n">{{ o.partsName }}</div><div class="k">配件</div></div>
        <div>
          <div class="n num" :class="{ hot: Number(o.partsAmount) > (meta?.budgetLine ?? 200) }">¥{{ o.partsAmount }}</div>
          <div class="k">金额</div>
        </div>
        <div><div class="n num">¥{{ meta?.budgetLine ?? 200 }}</div><div class="k">预算线</div></div>
      </div>
      <div v-if="Number(o.partsAmount) > (meta?.budgetLine ?? 200)" class="note" data-tone="warn" style="margin-top: 9px">
        超过预算线，这笔采购会进管理端「超预算采购」清单等审批。
      </div>
    </div>

    <div class="card">
      <div class="card-hd"><h3>故障定级</h3><span class="hint">只读</span></div>
      <div class="kv"><span class="k">故障类型</span><span class="v">{{ o.category }}</span></div>
      <div class="kv"><span class="k">紧急程度</span><span class="v">{{ o.level }}（{{ o.levelSource === 'FALLBACK' ? 'AI 不可用，走的兜底规则' : o.levelSource === 'MANUAL' ? '人工指定' : 'AI 判定' }}）</span></div>
      <div class="kv"><span class="k">判定依据</span><span class="v">{{ o.aiBasis }}</span></div>
      <div class="note" style="margin-top: 9px">定级依据随工单保存，便于后续核对。</div>
    </div>



    <p v-if="ok" class="ok">{{ ok }}</p>
    <p v-if="err" class="err">{{ err }}</p>

    <div v-if="o.cancelRequestAt || o.status === 'REPAIRING'" class="note" data-tone="warn">
      师傅已到门，撤销需由管理员审批。
    </div>
  </div>

  <!-- 动作条：按状态给唯一该做的事 -->
  <div v-if="o" class="dock">
    <template v-if="canCancel">
      <button class="dbtn ghost" @click="openSheet('cancel')">撤销报修</button>
      <button class="dbtn primary" @click="router.push('/student/list')">回到列表</button>
    </template>
    <template v-else-if="o.status === 'REPAIRING'">
      <button class="dbtn" :disabled="busy === 'cancelRequest'" @click="openSheet('cancelRequest')">
        {{ busy === 'cancelRequest' ? '提交中…' : '申请撤销' }}
      </button>
    </template>
    <template v-else-if="o.status === 'VERIFYING'">
      <div v-if="o.reworkReview?.status === 'PENDING'" class="readonly">已提交返修申请，等待管理员审查</div>
      <template v-else>
        <button class="dbtn ghost" @click="openSheet('reject')">申请返修</button>
        <button class="dbtn primary" @click="openSheet('accept')">确认修好并签字</button>
      </template>
    </template>
    <template v-else>
      <div class="readonly">{{ o.statusLabel }}{{ o.status === 'DONE' ? ' · 还在归档倒计时里' : o.status === 'CLOSED' ? ' · 已归档只读' : '' }}</div>
    </template>
  </div>

  <!-- 弹层：签字 / 打回 / 撤销 -->
  <dialog v-if="sheet" v-modal class="mask" aria-labelledby="decision" @cancel.prevent="!busy && (sheet = null)" @click.self="!busy && (sheet = null)">
    <div class="sheet">
      <div class="sheet-hd">
        <b id="decision">{{ sheet === 'accept' ? '确认修好并签字' : sheet === 'reject' ? '申请返修' : sheet === 'cancel' ? '撤销报修' : '申请撤销' }}</b>
        <button :disabled="!!busy" @click="sheet = null">取消</button>
      </div>

      <div class="context"><b>{{ o.desc }}</b><small>{{ o.building }} · {{ o.room }} 室　{{ o.no }}</small></div>
      <template v-if="sheet === 'accept'">
        <label for="decision-value" class="lb">签字人</label>
        <input id="decision-value" v-model="form.signerName" class="in" placeholder="签谁的名字" />
        <p class="note" data-tone="info" style="margin-top: 9px">
          签完这单就完成，开始算 {{ meta?.archiveDays ?? 7 }} 天归档倒计时。签完不能再改。
        </p>
      </template>

      <template v-else-if="sheet === 'reject'">
        <label for="decision-value" class="lb">返修原因（至少 2 个字）</label>
        <textarea id="decision-value" v-model="form.reason" rows="3" class="in ta" placeholder="举个例子：还在滴水，地上还是湿的" />
        <p class="note" data-tone="warn" style="margin-top: 9px">
          提交后先由管理员审查；确认属于维修质量问题才会生成返修单并重新排队，学生误报会被驳回。
        </p>
      </template>

      <template v-else-if="sheet === 'cancel'">
        <div class="lb">撤销原因（选填）</div>
        <div class="chips">
          <button
            v-for="r in (meta?.cancelReasons || ['不需要修了', '重复报修', '自己已经修好', '信息填错'])"
            :key="r" class="chip" :aria-pressed="form.reason === r" :class="{ on: form.reason === r }" @click="form.reason = r"
          >{{ r }}</button>
        </div>
        <p class="note" style="margin-top: 9px">师傅还没上门，撤了就是撤了，不计入任何考核。</p>
      </template>

      <template v-else>
        <label for="decision-value" class="lb">情况说明（至少 2 个字）</label>
        <textarea id="decision-value" v-model="form.reason" rows="3" class="in ta" placeholder="师傅已经进楼了，说明一下为什么想撤" />
        <p class="note" data-tone="warn" style="margin-top: 9px">
          这条申请不改工单状态，提交后由管理员审查。管理员批准后工单才会取消；是否给已上门的师傅补工钱也由管理员决定。
        </p>
      </template>

      <button
        class="submit"
        :disabled="!!busy || (sheet === 'accept' && !form.signerName.trim()) || ((sheet === 'reject' || sheet === 'cancelRequest') && form.reason.trim().length < 2)"
        @click="confirmSheet"
      >{{ busy ? '提交中…' : '确定' }}</button>
      <p v-if="err" class="err">{{ err }}</p>
    </div>
  </dialog>

  <BottomNav role="student" />
</template>

<style scoped>
.top > div { margin-left: 0; }
.subject { display: flex; align-items: start; gap: 12px; justify-content: space-between; }
h2 { font-size: 19px; line-height: 1.5; margin: 0; }
.card p, .row { font-size: 14px; margin: 8px 0; }
.card .progress { margin-block: 14px; background: #e6f1ec; color: #135a51; padding: 13px; border-radius: 10px; }
.steps { display: flex; gap: 4px; margin-top: 14px; }
.steps div { flex: 1; padding-top: 6px; font-size: 12px; text-align: center; border-top: 3px solid var(--line); color: var(--ink-2); }
.steps [data-s="now"] { border-color: var(--orange); font-weight: 650; }
.steps [data-s="done"] { border-color: var(--accent); }
.photos { display: grid; grid-template-columns: repeat(auto-fit,minmax(min(100%,130px),1fr)); gap: 8px; }
.photos .protected-image { height: 152px; border-radius: 12px; }
.photos .protected-image:only-child { height: 188px; }
.readonly, .ok { flex: 1; padding: 12px; border-radius: 10px; background: #e7f1ed; text-align: center; font-size: 14px; color: #135a51; }
</style>

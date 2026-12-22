<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import BottomNav from '../../components/BottomNav.vue'
import TaskPhoto from '../../components/TaskPhoto.vue'
import StatusPill from '../../components/StatusPill.vue'
import LevelPill from '../../components/LevelPill.vue'
import ProtectedImage from '../../components/ProtectedImage.vue'
import { taskActions } from '../../constants/taskActions'
import { workerApi } from '../../api/orders'
import { fileApi } from '../../api/files'
import { userOf } from '../../api/session'
import { describeError } from '../../api/request'
import { EVENT, shortWindow } from '../../constants/status'

const route = useRoute()
const router = useRouter()
const no = route.params.no
const o = ref(null)
const meta = ref(null)
const loading = ref(true)
const err = ref('')
const busy = ref('')
const sheet = ref(null) // 'finish' | 'parts' | 'noshow'

const photoCount = ref(0)
const photoFiles = ref([])
const uploading = ref(false)
const failedPhotos = ref([])
const fileInput = ref(null)
const galleryInput = ref(null)
const noteTags = ref([])
const note = ref('')
const parts = ref({ name: '', amount: '', eta: '' })
const noShowReason = ref('')

const vModal = { mounted: el => el.showModal() }
function closeSheet () {
  if (!busy.value && !uploading.value) sheet.value = null
}
const me = userOf()
const actions = computed(() => taskActions(o.value, me?.id))
const canArrive = computed(() => actions.value.arrive)
const canFinish = computed(() => actions.value.finish)
const budgetLine = computed(() => meta.value?.budgetLine ?? 200)
const overBudget = computed(() => Number(parts.value.amount || 0) > budgetLine.value)

const tags = computed(() => meta.value?.finishTags || [])
const reasons = computed(() => meta.value?.noShowReasons || [])

// 事件 note 里已经带了「申请撤销：」前缀，界面别再说两遍
const cancelWhy = computed(() => {
  const raw = String(o.value?.cancelRequest?.reason || '')
  return raw.split('申请撤销').pop().replace(/^[：:]\s*/, '')
})

async function load () {
  try {
    const m = meta.value || await workerApi.meta()
    meta.value = m
    let target = no || o.value?.no
    if (!target) {
      // 没带单号就自己挑一张：在修的优先，其次已派工，再次等配件
      const t = await workerApi.workerTodo()
      const list = (t.buildings || []).flatMap((b) => b.orders || [])
      const rank = { REPAIRING: 0, ASSIGNED: 1, PARTS: 2, PENDING: 3 }
      list.sort((a, b) => (rank[a.status] ?? 9) - (rank[b.status] ?? 9))
      target = list[0]?.no
    }
    if (!target) { err.value = '本楼暂时没有要处理的单'; return }
    o.value = await workerApi.detail(target)
    parts.value.eta = tomorrow()
  } catch (e) {
    err.value = describeError(e)
  } finally {
    loading.value = false
  }
}

function tomorrow () {
  const d = new Date(Date.now() + 86400000)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

async function fire (path, body, tag) {
  if (busy.value || !(tag === 'arrive' || tag === 'noshow' ? canArrive.value : canFinish.value)) return
  busy.value = tag
  err.value = ''
  try {
    const updated = await path(o.value.no, { ...body, version: o.value.version })
    sheet.value = null
    // 从「开工」进入时路由没有单号，刷新仍须锁定刚操作的工单。
    if (updated?.no === o.value.no) o.value = updated
    await load()
  } catch (e) {
    err.value = describeError(e)
    if (e.status === 409) {
      sheet.value = null
      await load()
    }
  } finally {
    busy.value = ''
  }
}

function openSheet (k) {
  err.value = ''
  if (k === 'finish') { failedPhotos.value = []; photoCount.value = 0; photoFiles.value = []; noteTags.value = []; note.value = '' }
  if (k === 'parts') { parts.value = { name: '', amount: '', eta: tomorrow() } }
  if (k === 'noshow') noShowReason.value = reasons.value[0]?.code || ''
  sheet.value = k
}

function pickFinishPhotos (input) {
  if (photoCount.value >= 3 || uploading.value) return
  input?.click()
}

async function finishPhotosPicked (event) {
  const files = Array.from(event.target.files || []).slice(0, 3 - photoCount.value)
  event.target.value = ''
  await uploadFinishPhotos(files)
}

async function uploadFinishPhotos (files) {
  if (!files.length || uploading.value) return
  uploading.value = true
  err.value = ''
  try {
    for (const file of files.slice(0, 3 - photoCount.value)) {
      failedPhotos.value = failedPhotos.value.filter((failure) => failure.file !== file)
      try {
        const uploaded = await fileApi.upload(file, 'AFTER')
        photoFiles.value.push({ id: uploaded.id, url: uploaded.url, name: file.name })
        photoCount.value = photoFiles.value.length
      } catch (e) {
        failedPhotos.value.push({ file, message: describeError(e) })
      }
    }
  } finally {
    uploading.value = false
  }
}

function removeFinishPhoto (i) {
  photoFiles.value.splice(i, 1)
  photoCount.value = photoFiles.value.length
}

function submitFinish () {
  if (!photoCount.value || uploading.value) return
  const text = [...noteTags.value, note.value.trim()].filter(Boolean).join('、') || '完工提交'
  fire(workerApi.finish, {
    photosAfter: photoFiles.value.map((p) => p.url),
    photoIdsAfter: photoFiles.value.map((p) => p.id),
    note: text
  }, 'finish')
}

function submitParts () {
  if (!parts.value.name.trim() || !(Number(parts.value.amount) > 0)) return
  fire(workerApi.needParts, {
    partsName: parts.value.name.trim(),
    partsAmount: Number(parts.value.amount),
    partsEta: parts.value.eta,
    note: `缺件：${parts.value.name.trim()}`
  }, 'parts')
}

onMounted(load)
</script>

<template>
  <header class="top">
    <button class="back" aria-label="工作台" @click="router.push('/worker')">←</button>
    <h1>任务详情</h1>
    <small v-if="o" class="muted">{{ o.no }}</small>
  </header>
  <div v-if="loading" role="status" class="empty">正在读取任务…</div>
  <div v-else-if="!o" class="empty">{{ err || '暂无任务' }} <button @click="router.push('/worker')">回工作台</button></div>
  <div v-else class="body has-dock">
    <p v-if="err && !sheet" role="alert" class="err">{{ err }}</p>
    <div v-if="o.riskReviewPending" class="note" data-tone="warn" role="status">
      <b>安全风险待核实</b> · 管理员正在复核这张工单的风险，按现场安全规范操作。
    </div>
    <!-- 学生申请撤销：先别动手，等管理员定 -->
    <div v-if="o.cancelRequest" class="note" data-tone="warn" style="margin-bottom: 10px">
      <b>学生申请撤销</b>　{{ o.cancelRequest.at }} 提的，原因：{{ cancelWhy }}。
      请等待管理员处理。
    </div>

    <section class="hero">
      <TaskPhoto :order="o" />
      <div class="cover">
        <div class="row"><StatusPill :status="o.status" /><LevelPill :level="o.level" /></div>
        <h2>{{ o.building }} · {{ o.room }} 室</h2>
        <div>{{ o.floor }}F · {{ o.category }} · {{ shortWindow(o.window) || '全天' }}</div>
      </div>
    </section>
    <div v-if="o.arriveAt" class="arrival">已到门　{{ o.arriveAt }}</div>
    <section class="card">
      <div class="card-hd"><h3>学生备注</h3><span class="hint">{{ o.studentName }}</span></div>
      <p class="desc">{{ o.desc }}</p>
      <div class="kv"><span class="k">工单编号</span><span class="v">{{ o.no }}<template v-if="o.reworkOf"> · 返修 R{{ o.reworkIndex }}</template></span></div>
      <div class="kv"><span class="k">上门时间</span><span class="v">{{ shortWindow(o.window) || '全天' }}</span></div>
      <details v-if="o.aiBasis"><summary>查看定级依据</summary>{{ o.aiBasis }}</details>
    </section>
    <section v-if="canArrive" class="card">
      <div class="card-hd"><h3>到门确认</h3><span class="hint">本人打卡</span></div>
      <p>确认到门只记录当前工单。需要同时登记多单时，请在本楼清单逐单勾选。</p>

    </section>
    <section v-else-if="canFinish" class="card">
      <div class="card-hd"><h3>维修处理</h3></div>
      <p>完工时请上传照片。缺件时请登记配件名称和金额，超过 {{ budgetLine }} 元将进入超预算清单。</p>

    </section>

    <div v-else-if="o.status === 'PARTS'" class="card">
      <div class="card-hd"><h3>等配件</h3><span class="hint">{{ o.partsEta || '' }}</span></div>
      <div class="money">
        <div><div class="n">{{ o.partsName }}</div><div class="k">配件</div></div>
        <div><div class="n num" :class="{ hot: Number(o.partsAmount) > budgetLine }">¥{{ o.partsAmount }}</div><div class="k">金额</div></div>
        <div><div class="n num">¥{{ budgetLine }}</div><div class="k">预算线</div></div>
      </div>
      <div class="note" style="margin-top: 9px">配件到货后系统把这单放回队列，定级不降。管理员确认到货后，你可以在工作台查看最新任务。</div>
    </div>

    <div v-else class="card">
      <div class="note" :data-tone="o.status === 'VERIFYING' ? 'info' : ''">
        {{ o.status === 'VERIFYING' ? '已经完工，等学生验收。验收通过或超时自动验收后这单结束。' : `这单现在是「${o.statusLabel}」，不需要你动手。` }}
      </div>
    </div>

    <section class="card">
      <div class="card-hd"><h3>现场与完工照片</h3><span class="hint">现场 {{ o.photosBefore?.length || 0 }} · 完工 {{ o.photosAfter?.length || 0 }}</span></div>
      <div class="thumbs">
        <ProtectedImage v-for="(url,i) in o.photosBefore" :key="url" zoom :src="url" :alt="'现场照片 ' + (i + 1)" />
        <ProtectedImage v-for="(url,i) in o.photosAfter" :key="url" zoom :src="url" :alt="'完工照片 ' + (i + 1)" />
      </div>
      <small v-if="!o.photosAfter?.length" class="muted">提交完工时须上传完工照。</small>
    </section>

    <div class="card">
      <div class="card-hd"><h3>处理记录</h3><span class="hint">最近 {{ Math.min(6, (o.events || []).length) }} 步</span></div>
      <div class="tl">
        <div
          v-for="(e, i) in (o.events || []).slice(-6)" :key="e.seq || i" class="ev"
          :data-s="i === (o.events || []).slice(-6).length - 1 ? 'now' : 'done'"
        >
          <div class="t num">{{ String(e.at).slice(5, 16) }}</div>
          <div class="d">{{ EVENT[e.event] || e.event }}<span v-if="e.manual === 0" class="tiny muted"> · 系统自动</span></div>
        </div>
      </div>
    </div>

  </div>
  <div v-if="o" class="dock">
    <template v-if="canArrive">
      <button class="dbtn" :disabled="!!busy" @click="openSheet('noshow')">人没见到</button>
      <button class="dbtn primary" :disabled="!!busy" @click="fire(workerApi.arrive, { note: '到门打卡' }, 'arrive')">
        {{ busy === 'arrive' ? '打卡中…' : '门开着，进楼修' }}
      </button>
    </template>
    <template v-else-if="canFinish">
      <button class="dbtn" @click="openSheet('parts')">缺配件，先登记</button>
      <button class="dbtn primary" @click="openSheet('finish')">修好了，上传完工照</button>
    </template>
    <button v-else class="dbtn" @click="router.push('/worker')">回工作台</button>
  </div>

  <!-- 完工 -->
  <dialog v-modal v-if="sheet === 'finish'" class="mask" aria-labelledby="action-title" @click.self="closeSheet" @cancel.prevent="closeSheet">
    <div class="sheet">
      <div class="sheet-hd"><b id="action-title">完工提交</b><button :disabled="!!busy || uploading" @click="closeSheet">取消</button></div>
      <div class="context"><b>{{ o.building }} · {{ o.room }} 室　{{ o.category }}</b><small>{{ o.no }} · {{ o.desc }}</small></div>
      <input ref="fileInput" type="file" accept="image/jpeg,image/png,image/webp" capture="environment" multiple hidden @change="finishPhotosPicked" />
      <input ref="galleryInput" type="file" accept="image/jpeg,image/png,image/webp" multiple hidden @change="finishPhotosPicked" />
      <div class="photo-actions">
        <button type="button" :disabled="uploading || !!busy || photoCount >= 3" @click="pickFinishPhotos(fileInput)">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M3 7h4l2-3h6l2 3h4v13H3z"/><circle cx="12" cy="13" r="4"/></svg>
          拍完工照</button>
        <button type="button" :disabled="uploading || !!busy || photoCount >= 3" @click="pickFinishPhotos(galleryInput)">
          <svg viewBox="0 0 24 24" aria-hidden="true"><rect x="3" y="4" width="18" height="16" rx="3"/><circle cx="9" cy="10" r="2"/><path d="m4 18 5-4 3 2 4-5 5 5"/></svg>
          从相册选择
        </button>
      </div>
      <p class="tiny muted" role="status">{{ uploading ? '照片上传中…' : `完工照必填，已上传 ${photoCount} / 3 张` }}</p>
      <div v-if="photoCount" class="thumbs">
        <div v-for="(p, i) in photoFiles" :key="p.id" class="thumb" data-tone="ok">
          <ProtectedImage :src="p.url" :alt="p.name" />
          <button type="button" :aria-label="'移除 ' + p.name" :disabled="!!busy" @click="removeFinishPhoto(i)">移除</button>
        </div>
      </div>
      <div class="lb" style="margin-top: 12px">维修项目（可多选）</div>
      <div class="chips" style="margin-top: 6px">
        <button
          v-for="t in tags" :key="t" class="chip" :aria-pressed="noteTags.includes(t)" :class="{ on: noteTags.includes(t) }"
          @click="noteTags.includes(t) ? noteTags.splice(noteTags.indexOf(t), 1) : noteTags.push(t)"
        >{{ t }}</button>
      </div>
      <div class="lb" style="margin-top: 12px">维修说明（选填）</div>
      <input aria-label="维修说明" v-model="note" class="in" placeholder="举个例子：阀芯老化，换完不漏了" />
      <div v-for="failure in failedPhotos" :key="failure.file" class="note" role="alert">
        {{ failure.file.name }} · {{ failure.message }}
        <button type="button" :disabled="uploading || photoCount >= 3" @click="uploadFinishPhotos([failure.file])">重试上传</button>
      </div>
      <button class="submit" :disabled="!photoCount || uploading || !!busy" @click="submitFinish">
        {{ busy === 'finish' ? '提交中…' : '提交完工' }}
      </button>
      <p v-if="err" class="err" role="alert">{{ err }}</p>
    </div>
  </dialog>

  <!-- 登记缺件 -->
  <dialog v-modal v-if="sheet === 'parts'" class="mask" aria-labelledby="action-title" @click.self="closeSheet" @cancel.prevent="closeSheet">
    <div class="sheet">
      <div class="sheet-hd"><b id="action-title">缺什么配件</b><button :disabled="!!busy || uploading" @click="closeSheet">取消</button></div>
      <div class="context"><b>{{ o.building }} · {{ o.room }} 室　{{ o.category }}</b><small>{{ o.no }} · {{ o.desc }}</small></div>
      <div class="lb">配件名称</div>
      <input aria-label="配件名称" v-model="parts.name" class="in" placeholder="举个例子：角阀" />
      <div class="lb" style="margin-top: 10px">金额（元）</div>
      <input aria-label="金额（元）" v-model="parts.amount" class="in num" inputmode="decimal" placeholder="38" />
      <div class="lb" style="margin-top: 10px">预计到货日期</div>
      <input aria-label="预计到货日期" v-model="parts.eta" type="date" class="in num" />
      <div class="note" :data-tone="overBudget ? 'warn' : 'info'" style="margin-top: 10px">
        {{ overBudget
          ? `超过预算线 ${budgetLine} 元，这笔会进管理端「超预算采购」清单等审批，别自己先垫钱买。`
          : `在 ${budgetLine} 元预算线内，登记完直接进采购。` }}
      </div>
      <button class="submit" :disabled="!parts.name.trim() || !(Number(parts.amount) > 0) || !!busy" @click="submitParts">
        {{ busy === 'parts' ? '提交中…' : '登记缺件' }}
      </button>
      <p v-if="err" class="err" role="alert">{{ err }}</p>
    </div>
  </dialog>

  <!-- 到访未遇 -->
  <dialog v-modal v-if="sheet === 'noshow'" class="mask" aria-labelledby="action-title" @click.self="closeSheet" @cancel.prevent="closeSheet">
    <div class="sheet">
      <div class="sheet-hd"><b id="action-title">人没见到</b><button :disabled="!!busy || uploading" @click="closeSheet">取消</button></div>
      <div class="context"><b>{{ o.building }} · {{ o.room }} 室　{{ o.category }}</b><small>{{ o.no }} · {{ o.desc }}</small></div>
      <div class="chips">
        <button
          v-for="r in reasons" :key="r.code" class="chip" :aria-pressed="noShowReason === r.code" :class="{ on: noShowReason === r.code }"
          @click="noShowReason = r.code"
        >{{ r.label }}</button>
      </div>
      <p class="note" data-tone="warn" style="margin-top: 10px">
        提交后会记录本次到访，工单将回到队列重新安排。
      </p>
      <button class="submit" :disabled="!noShowReason || !!busy" @click="fire(workerApi.noShow, { reason: noShowReason }, 'noshow')">
        {{ busy === 'noshow' ? '提交中…' : '确认人没见到' }}
      </button>
      <p v-if="err" class="err" role="alert">{{ err }}</p>
    </div>
  </dialog>

  <BottomNav role="worker" />
</template>

<style scoped>
.hero { position: relative; isolation: isolate; display: grid; align-items: end; min-height: 198px; border-radius: 20px; overflow: hidden; background: var(--navy); color: white; margin: 0 0 14px; }
.hero .task-photo { position: absolute; inset: 0; width: 100%; height: 100%; z-index: -1; border-radius: 0; }
.cover { padding: 42px 18px 18px; background: linear-gradient(transparent, #0a203dc9 45%, #091f39f5); font-size: 14px; }
.cover h2 { font-size: 26px; margin: 10px 0 5px; }
.arrival { color: #105c4c; font-size: 14px; font-weight: 650; padding: 14px; border-radius: 12px; background: #e2efe8; margin-bottom: 14px; }
.body > .note { margin-bottom: 12px; }
.card p, details { font-size: 14px; line-height: 1.6; color: var(--ink-2); margin: 6px 0 14px; }
.card p.desc { color: var(--ink); font-size: 16px; }
details { margin-bottom: 0; }
summary { padding: 12px 0; font-weight: 600; color: var(--navy); cursor: pointer; }
.body .dbtn { width: 100%; }
.dock .primary { flex: 1.4; }
.dock .dbtn { padding-inline: 5px; font-size: 14px; }
.thumbs .protected-image { border-radius: 10px; margin-bottom: 8px; }
.sheet .chips { margin-top: 12px; }
</style>

<script setup>
import { computed, nextTick, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import BottomNav from '../../components/BottomNav.vue'
import StatusPill from '../../components/StatusPill.vue'
import LevelPill from '../../components/LevelPill.vue'
import ProtectedImage from '../../components/ProtectedImage.vue'
import { studentApi } from '../../api/orders'
import { fileApi } from '../../api/files'
import { userOf } from '../../api/session'
import { describeError } from '../../api/request'
import { shortWindow } from '../../constants/status'

import overview from '../../assets/dorm_bathroom.jpg'
import closeup from '../../assets/repair_leak.jpg'
import finished from '../../assets/repair_completion.jpg'

const examplesOfPhotos = [[overview, '全景', '拍清故障位置'], [closeup, '近景', '拍清故障细节'], [finished, '侧面', '补充其他角度']]
const phases = ['地点', '故障', '照片', '确认']
const titles = ['报修地点', '故障情况', '现场照片', '确认报修信息']
const step = ref(0)
const title = ref(null)
const receipt = ref(null)
const router = useRouter()
const route = useRoute()
const examples = new Map([
  ['给排水', '例如：洗手池下的水管一直滴水，地面已经积水'],
  ['门锁', '例如：宿舍门锁转不动，从屋内无法反锁'],
  ['家具', '例如：书桌右侧的抽屉滑轨脱落，无法推回'],
  ['电器', '例如：空调可以开机，但只能吹出热风']
])
const me = userOf()
const meta = ref(null)
const photos = ref([])
const uploading = ref(false)
const failedPhoto = ref(null)
const photoError = ref('')
const fileInput = ref(null)
const galleryInput = ref(null)
const desc = ref('')
const window = ref('')
const busy = ref(false)
const err = ref('')
const done = ref(null)

const windows = computed(() => meta.value?.windows || [])
const floor = computed(() => {
  const room = String(me.room ?? '').trim()
  const floorPrefix = room.match(/^(\d+)\d{2}(?:[a-z])?$/i)?.[1] ?? room.match(/^\d/)?.[0]
  return Number(me.floor ?? floorPrefix)
})
const buildingName = computed(() => meta.value?.buildings?.find((building) => building.id === me.building)?.name || me.building)
const missingLocation = computed(() => !me.building || !Number.isInteger(floor.value) || floor.value < 1)

const canSubmit = computed(() => photos.value.length > 0 && desc.value.trim().length >= 4 && !busy.value && !done.value && !uploading.value && !missingLocation.value)

const canAdvance = computed(() => [
  !!meta.value && !missingLocation.value,
  desc.value.trim().length >= 4,
  photos.value.length > 0 && !uploading.value
][step.value])

async function go (index) {
  if (busy.value || uploading.value) return
  if (index < 0) return router.push('/student')
  step.value = index
  err.value = ''
  await nextTick()
  globalThis.scrollTo(0, 0)
  title.value?.focus({ preventScroll: true })
}

onMounted(loadMeta)
async function loadMeta () {
  err.value = ''
  try {
    meta.value = await studentApi.meta()
    window.value = windows.value[0] || ''
  } catch (e) {
    err.value = e.message
  }
}

function pickPhoto (input) {
  if (photos.value.length >= 3 || uploading.value || busy.value) return
  input?.click()
}

function picked (event) {
  const file = event.target.files?.[0]
  event.target.value = ''
  if (file) uploadPhoto(file)
}

async function uploadPhoto (file) {
  if (uploading.value || busy.value || photos.value.length >= 3) return
  uploading.value = true
  failedPhoto.value = null
  photoError.value = ''
  try {
    const uploaded = await fileApi.upload(file, 'BEFORE')
    photos.value.push({ id: uploaded.id, url: uploaded.url, name: file.name })
  } catch (e) {
    failedPhoto.value = file
    photoError.value = describeError(e)
  } finally {
    uploading.value = false
  }
}

function remove (i) {
  photos.value.splice(i, 1)
}

async function submit () {
  if (!canSubmit.value) return
  busy.value = true
  err.value = ''
  try {
    const created = await studentApi.submit({
      building: me.building,
      floor: floor.value,
      room: me.room,
      desc: desc.value.trim(),
      window: window.value,
      photosBefore: photos.value.map((p) => p.url),
      photoIdsBefore: photos.value.map((p) => p.id)
    })
    done.value = created
    await nextTick()
    receipt.value?.showModal()
  } catch (e) {
    err.value = describeError(e)
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <header class="top">
    <button class="back" aria-label="返回" :disabled="busy || uploading" @click="go(step - 1)">←</button>
    <h1>新建报修</h1>
  </header>
  <main class="body has-dock">
    <div class="progress" aria-live="polite"><b>{{ step + 1 }} / 4　{{ phases[step] }}</b><span>{{ step === 3 ? '核对后提交' : '约 1 分钟' }}</span></div>
    <progress :value="step + 1" max="4" aria-label="报修进度" />
    <h2 ref="title" tabindex="-1">{{ titles[step] }}</h2>

    <template v-if="step === 0">
      <div class="address">
        <svg width="36" height="36" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" aria-hidden="true"><path d="M12 22S4 14 4 10a8 8 0 1 1 16 0c0 4-8 12-8 12Z"/><circle cx="12" cy="10" r="3"/></svg>
        <div><b>{{ buildingName }} · {{ me.room }} 室</b><small>{{ me.name }} · 来自住宿信息</small></div>
      </div>
      <p v-if="missingLocation" class="err" role="alert">楼栋或房间信息不完整，请联系宿管核对。</p>
      <h3>方便上门的时间 <small>选填</small></h3>
      <div class="windows">
        <button v-for="w in windows" :key="w" :aria-pressed="window === w" @click="window = window === w ? '' : w">{{ shortWindow(w) }}</button>
      </div>
      <p class="muted">再次点选可取消，未选择时按全天处理。</p>
    </template>
    <template v-else-if="step === 1">
      <div class="progress"><label for="fault-description">故障描述</label><span>{{ desc.trim().length }} / 200 字</span></div>
      <textarea id="fault-description" v-model="desc" aria-describedby="desc-rule" :aria-invalid="!!desc && desc.trim().length < 4"
        rows="7" maxlength="200" :placeholder="examples.get(route.query.hint) || '举个例子：洗手台下面一直滴水，水桶快接满了'" />
      <p id="desc-rule" :class="{ err: desc && desc.trim().length < 4 }">请写明位置和现象，至少 4 个字。</p>
      <p class="note" data-tone="info">系统会根据描述判断故障类型和紧急程度，提交后可查看依据。</p>
    </template>
    <section v-else-if="step === 2" class="card">
      <div class="progress"><b>拍摄示例</b><span>{{ photos.length }} / 3 张</span></div>
      <div class="examples">
        <div v-for="[src, name, help] in examplesOfPhotos" :key="name"><img :src="src" alt="" /><b>{{ name }}</b><small>{{ help }}</small></div>
      </div>
      <input ref="fileInput" type="file" accept="image/jpeg,image/png,image/webp" capture="environment" hidden @change="picked" />
      <input ref="galleryInput" type="file" accept="image/jpeg,image/png,image/webp" hidden @change="picked" />
      <div class="photo-actions">
        <button type="button" :disabled="uploading || busy || photos.length >= 3" @click="pickPhoto(fileInput)">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M3 7h4l2-3h6l2 3h4v13H3z"/><circle cx="12" cy="13" r="4"/></svg>
          拍照</button>
        <button type="button" :disabled="uploading || busy || photos.length >= 3" @click="pickPhoto(galleryInput)">
          <svg viewBox="0 0 24 24" aria-hidden="true"><rect x="3" y="4" width="18" height="16" rx="3"/><circle cx="9" cy="10" r="2"/><path d="m4 18 5-4 3 2 4-5 5 5"/></svg>
          从相册选择
        </button>
      </div>
      <p class="tiny muted" role="status">{{ uploading ? '照片上传中…' : '至少 1 张，支持 JPEG、PNG、WebP，每张不超过 8 MB。' }}</p>
      <div v-if="photoError" role="alert" class="err">
        {{ failedPhoto?.name }} · {{ photoError }}
        <button v-if="failedPhoto" type="button" :disabled="uploading || busy" @click="uploadPhoto(failedPhoto)">重试上传</button>
      </div>
      <div v-if="photos.length" class="thumbs">
        <div v-for="(p, i) in photos" :key="p.id" class="thumb" data-tone="ok">
          <ProtectedImage :src="p.url" :alt="p.name" />
          <button type="button" :aria-label="`移除 ${p.name}`" :disabled="busy" @click="remove(i)">移除</button>
        </div>
      </div>
    </section>
    <section v-else class="card summary">
      <div class="kv"><span class="k">报修地点</span><b>{{ buildingName }} · {{ me.room }} 室</b></div>
      <div class="kv"><span class="k">上门时间</span><span>{{ shortWindow(window) || '全天' }}</span></div>
      <div class="kv"><span class="k">故障描述</span><span>{{ desc.trim() }}</span></div>
      <div class="kv"><span class="k">现场照片</span><span>已上传 {{ photos.length }} 张</span></div>
      <div class="thumbs"><ProtectedImage v-for="p in photos" :key="p.id" zoom :src="p.url" :alt="p.name" /></div>
    </section>
    <p v-if="step === 2" class="note" data-tone="warn">请在安全的位置拍摄，避开人脸和个人信息。</p>
    <p v-if="err" class="err" role="alert">{{ err }} <button v-if="!meta" @click="loadMeta">重试</button></p>
  </main>
  <div class="dock">
    <button v-if="step" class="dbtn" :disabled="busy || uploading" @click="go(step - 1)">上一步</button>
    <button v-if="step < 3" class="dbtn primary" :disabled="!canAdvance" @click="go(step + 1)">下一步</button>
    <button v-else class="dbtn primary submit" :disabled="!canSubmit" @click="submit">{{ busy ? '提交中…' : '提交报修' }}</button>
  </div>
  <BottomNav role="student" />
  <dialog v-if="done" ref="receipt" class="mask" aria-label="报修已提交" @cancel.prevent="router.push('/student')" @click.self="router.push('/student')">
    <div class="sheet">
      <div class="sheet-hd"><b>报修已提交</b><button @click="router.push('/student')">知道了</button></div>
      <div class="ok-no num">{{ done.no }}</div>
      <div class="row" style="margin: 6px 0 12px">
        <StatusPill :status="done.status" />
        <LevelPill :level="done.level" />
        <span class="pill plain">{{ done.category }}</span>
      </div>
      <div class="kv"><span class="k">维修师傅</span><span class="v">{{ done.workerName || '等待派工' }}</span></div>
      <div class="kv"><span class="k">时段</span><span class="v">{{ shortWindow(done.window) || '全天' }}</span></div>
      <div class="kv" v-if="done.aiBasis"><span class="k">判定依据</span><span class="v">{{ done.aiBasis }}</span></div>
      <button class="submit" style="margin-top: 14px" @click="router.push(`/student/detail/${done.no}`)">看这单进度</button>
    </div>
  </dialog>
</template>

<style scoped>
.progress, .address { display: flex; align-items: center; justify-content: space-between; gap: 12px; font-size: 14px; }
.progress b, .address svg { color: var(--accent); }
.progress span, small, p { font-size: 13px; color: var(--ink-2); }
progress { width: 100%; height: 5px; border-radius: 4px; overflow: hidden; border: 0; accent-color: var(--accent); }
progress::-webkit-progress-bar { background: #eae9e3; }
progress::-webkit-progress-value { background: var(--accent); }
h2 { font-size: 26px; margin: 24px 0; outline: none; }
h3 { font-size: 16px; margin: 26px 0 12px; }
.address { justify-content: start; padding: 20px; border-radius: 16px; background: #fffefa; }
.address b { font-size: 18px; }
small { display: block; margin-top: 5px; }
h3 small { display: inline; margin-left: 6px; font-weight: normal; }
.windows, .examples { display: grid; grid-template-columns: repeat(2,minmax(0,1fr)); gap: 8px; }
.windows button, textarea { background: #fffefa; color: var(--ink); border: 1px solid #d9dbd5; border-radius: 10px; min-height: 50px; }
.windows button[aria-pressed=true] { color: var(--accent); background: #e5f0ed; border-color: var(--accent); font-weight: 650; }
textarea { width: 100%; padding: 14px; font: inherit; line-height: 1.65; margin-top: 10px; resize: vertical; }
.examples { grid-template-columns: repeat(3,minmax(0,1fr)); margin: 16px 0; font-size: 14px; }
.examples img { display: block; width: 100%; aspect-ratio: 1; object-fit: cover; border-radius: 10px; margin-bottom: 6px; }
.examples small { font-size: 12px; }
.summary .thumbs { margin-top: 18px; }
.summary .protected-image { border-radius: 10px; }
.ok-no { font-weight: bold; font-size: 19px; color: var(--accent); }
.err button { border: 0; color: var(--accent); background: transparent; }
</style>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import BottomNav from '../../components/BottomNav.vue'
import StatusPill from '../../components/StatusPill.vue'
import LevelPill from '../../components/LevelPill.vue'
import ProtectedImage from '../../components/ProtectedImage.vue'
import { studentApi } from '../../api/orders'
import { fileApi } from '../../api/files'
import { userOf } from '../../api/session'
import { describeError } from '../../api/request'
import { shortWindow } from '../../constants/status'

const router = useRouter()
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

const canSubmit = computed(() => photos.value.length > 0 && desc.value.trim().length >= 4 && !busy.value && !uploading.value && !missingLocation.value)

onMounted(async () => {
  try {
    meta.value = await studentApi.meta()
    window.value = windows.value[0] || ''
  } catch (e) {
    err.value = e.message
  }
})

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
  } catch (e) {
    err.value = describeError(e)
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <header class="top">
    <button class="back" @click="router.back()">‹ 返回</button>
    <b>报修</b>
    <span class="tiny muted">{{ me.building }} {{ me.room }}</span>
  </header>

  <div class="body">
    <div class="card">
      <div class="card-hd"><h3>报修位置</h3><span class="hint">来自你的账号</span></div>
      <div class="kv"><span class="k">宿舍</span><span class="v">{{ buildingName }} {{ me.room }} 室</span></div>
      <p v-if="missingLocation" class="err" role="alert">账号未配置有效的楼栋或房间，请联系宿管确认。</p>
    </div>

    <div class="card">
      <div class="card-hd"><h3><label for="fault-description">故障描述</label></h3><span class="hint">{{ desc.trim().length }} 字</span></div>
      <textarea
        id="fault-description"
        v-model="desc"
        :disabled="busy" rows="4" maxlength="200" class="ta"
        placeholder="举个例子：洗手台下面一直滴水，水桶快接满了"
      />
      <div class="note" data-tone="info" style="margin-top: 9px">
        紧急程度不用你选。系统看描述自动判故障类型和紧急程度，判不准就往急里判，判完把依据写在这张单上，你可以查。
      </div>
    </div>

    <div class="card">
      <div class="card-hd"><h3>故障照片</h3><span class="hint">{{ photos.length }} / 3 张</span></div>
      <input ref="fileInput" type="file" accept="image/jpeg,image/png,image/webp" capture="environment" hidden @change="picked" />
      <input ref="galleryInput" type="file" accept="image/jpeg,image/png,image/webp" hidden @change="picked" />
      <div class="photo-actions">
        <button type="button" :disabled="uploading || busy || photos.length >= 3" @click="pickPhoto(fileInput)">拍照</button>
        <button type="button" :disabled="uploading || busy || photos.length >= 3" @click="pickPhoto(galleryInput)">从相册选择</button>
      </div>
      <p class="tiny muted" role="status">{{ uploading ? '照片上传中…' : '至少 1 张，支持 JPEG、PNG、WebP，每张不超过 8 MB。' }}</p>
      <div v-if="photoError" role="alert" class="err">
        {{ failedPhoto?.name }} · {{ photoError }}
        <button v-if="failedPhoto" type="button" :disabled="uploading || busy" @click="uploadPhoto(failedPhoto)">重试上传</button>
      </div>
      <div v-if="photos.length" class="thumbs">
        <div v-for="(p, i) in photos" :key="p.id" class="thumb" data-tone="ok">
          <ProtectedImage :src="p.url" :alt="p.name" style="width:100%;height:100%;object-fit:cover;border-radius:inherit" />
          <button type="button" :aria-label="`移除 ${p.name}`" :disabled="busy" @click="remove(i)">移除</button>
        </div>
      </div>
    </div>

    <div class="card">
      <div class="card-hd"><h3>方便上门的时间</h3><span class="hint">选填</span></div>
      <div class="seg">
        <button
          v-for="w in windows" :key="w"
          :class="{ on: window === w }"
          @click="window = window === w ? '' : w"
        >
          {{ shortWindow(w) }}
        </button>
      </div>
    </div>

    <p v-if="err" class="err" role="alert">{{ err }}</p>
    <button class="submit" :disabled="!canSubmit" @click="submit">
      {{ busy ? '提交中…' : '提交报修' }}
    </button>
    <p class="tiny muted center">提交后可以在「我的报修」查看派工与维修进度。</p>
  </div>

  <BottomNav role="student" />

  <!-- 报好了：把系统的判断原样摊给学生看 -->
  <div v-if="done" class="mask" @click.self="router.push('/student')">
    <div class="sheet">
      <div class="sheet-hd">
        <b>报好了</b>
        <button @click="router.push('/student')">知道了</button>
      </div>
      <div class="ok-no num">{{ done.no }}</div>
      <div class="row" style="margin: 6px 0 12px">
        <StatusPill :status="done.status" />
        <LevelPill :level="done.level" />
        <span class="pill plain">{{ done.category }}</span>
      </div>
      <div class="kv"><span class="k">谁上门</span><span class="v">{{ done.workerName || '等待派工' }}</span></div>
      <div class="kv"><span class="k">时段</span><span class="v">{{ shortWindow(done.window) || '全天' }}</span></div>
      <div class="kv" v-if="done.aiBasis"><span class="k">系统怎么判</span><span class="v">{{ done.aiBasis }}</span></div>
      <button class="submit" style="margin-top: 14px" @click="router.push(`/student/detail/${done.no}`)">看这单进度</button>
    </div>
  </div>
</template>

<style scoped>
.top {
  display: flex; align-items: center; justify-content: space-between;
  padding: 12px 16px 10px; font-size: 15px;
}
.back { border: 0; background: transparent; color: var(--ink-2); font-size: 14px; padding: 0; }
.ta {
  width: 100%; border: 1px solid var(--line); border-radius: 11px; padding: 11px 12px;
  font-size: 13.5px; line-height: 1.6; font-family: inherit; resize: none; color: var(--ink);
  background: #fafbfd;
}
.ta:focus { outline: 0; border-color: var(--navy); background: #fff; box-shadow: 0 0 0 3px rgba(18, 41, 75, .08); }
.submit {
  width: 100%; margin-top: 12px; height: 48px; border: 0; border-radius: 13px;
  background: var(--navy); color: #fff; font-size: 15px; font-weight: 650;
}
.submit:disabled { background: #c7d0dd; }
.err { color: var(--danger); font-size: 13px; margin: 8px 0 0; }
.center { text-align: center; margin: 9px 0 0; }
.mask {
  position: fixed; inset: 0; background: rgba(11, 21, 36, .42);
  display: flex; align-items: flex-end; justify-content: center; z-index: 50;
}
.sheet {
  max-height: calc(100dvh - env(safe-area-inset-top, 0px));
  overflow-y: auto;
  overscroll-behavior: contain;
  width: 100%; max-width: 430px; background: #fff; border-radius: 18px 18px 0 0;
  padding: 16px 16px calc(20px + env(safe-area-inset-bottom, 0px));
}
.sheet-hd { display: flex; align-items: center; justify-content: space-between; margin-bottom: 10px; }
.sheet-hd b { font-size: 16px; }
.sheet-hd button { border: 0; background: transparent; color: var(--ink-3); font-size: 13px; }
.ok-no { font-size: 20px; font-weight: 700; letter-spacing: .02em; }
.photo-actions {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px;
}
.photo-actions button {
  min-height: 44px;
  padding: 8px;
  border: 1px solid #cdd9e8;
  border-radius: 10px;
  background: #f4f7fb;
  color: #153653;
  font-weight: 650;
}
.photo-actions button:disabled { opacity: .55; }
</style>

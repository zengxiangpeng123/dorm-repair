<script setup>
import { computed, ref } from 'vue'
import { EVENT } from '../constants/status'
import ProtectedImage from './ProtectedImage.vue'

const props = defineProps({ order: { type: Object, required: true }, item: Object, isRisk: Boolean })
const availablePhotos = urls => (urls || []).filter(url => !url.startsWith('demo://'))
const photos = computed(() => [
  { title: '现场照片', urls: availablePhotos(props.order.photosBefore ?? props.item?.photosBefore) },
  { title: '完工照片', urls: availablePhotos(props.order.photosAfter ?? props.item?.photosAfter) }
])

const viewer = ref(null)
const image = ref(null)
function previewPhoto (url, title) {
  image.value = { url, title }
  viewer.value.showModal()
}
</script>

<template>
  <dialog ref="viewer" aria-label="查看工单照片" @close="image = null" @click.self="viewer.close()">
    <button autofocus @click="viewer.close()">关闭</button>
    <ProtectedImage v-if="image" :src="image.url" :alt="image.title" />
  </dialog>
  <dl>
    <div><dt>报修地点</dt><dd>{{ order.location }}</dd></div>
    <div><dt>报修人</dt><dd>{{ order.studentName }}</dd></div>
    <div><dt>故障类别</dt><dd>{{ order.category || '未定类' }}</dd></div>
    <div><dt>紧急程度</dt><dd>{{ order.level || '未定级' }}</dd></div>
    <div><dt>报修时间</dt><dd>{{ order.createdAt }}</dd></div>
    <div><dt>维修师傅</dt><dd>{{ order.workerName || '待派工' }}</dd></div>
  </dl>
  <h3>故障描述</h3><p>{{ order.desc }}</p>
  <slot />
  <p v-if="order.reworkOf">关联原单 · {{ order.reworkOf }}</p>
  <details v-if="order.aiBasis || order.levelSource" :open="isRisk">
    <summary>定级依据 · {{ order.levelSource || '来源未记录' }}</summary>
    <p>{{ order.aiBasis || '暂无定级说明' }}</p>
  </details>
  <div class="photo-groups">
    <div v-for="set in photos" :key="set.title">
      <h3>{{ set.title }}</h3>
      <div v-if="set.urls.length" class="images">
        <button v-for="(url, index) in set.urls" :key="url" @click="previewPhoto(url, set.title + (index + 1))">
          <ProtectedImage :src="url" :alt="set.title + (index + 1)" />
        </button>
      </div>
      <small v-else>暂无{{ set.title }}</small>
    </div>
  </div>
  <h3>办理记录</h3>
  <ol>
    <li v-for="(event, i) in order.events" :key="i">
      <b>{{ EVENT[event.event] || event.event }}</b>
      <small>{{ event.at }} · {{ event.actorName || event.actorType }}</small>
      <p>{{ event.note }}</p>
    </li>
  </ol>
</template>

<style scoped>
h3, summary { margin: 16px 0 5px; font-size: 14px; font-weight: 650; }
summary { cursor: pointer; color: var(--accent); }
p { margin: 8px 0; white-space: pre-wrap; color: var(--ink-2); }
small, dt { display: block; color: var(--ink-2); font-size: 13px; }
dl { background: #f4f7fa; border-radius: 13px; padding: 14px; display: grid; grid-template-columns: repeat(2,minmax(0,1fr)); gap: 10px; }
dd { margin: 1px 0 0; }
button { cursor: pointer; min-height: 44px; font-weight: 600; background: white; color: var(--ink); border: 1px solid var(--line); border-radius: 10px; padding: 8px 14px; }
li { margin: 12px 0; }
.photo-groups { display: grid; grid-template-columns: repeat(2,minmax(0,1fr)); gap: 12px; }
.images { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(140px, 100%), 1fr)); gap: 10px; }
.images button { height: 155px; padding: 0; border: none; cursor: zoom-in; background: var(--bg); border-radius: 12px; --photo-fit: contain; }
dialog { width: min(840px, 94vw); height: 85dvh; border-radius: 16px; border: 0; padding: 64px 16px 16px; --photo-fit: contain; }
dialog button { position: absolute; right: 12px; top: 10px; }
dialog::backdrop { background: #0b1e33ac; }
ol { padding-left: 18px; border-left: 1px solid var(--line); }
li::marker { color: var(--accent); }
</style>

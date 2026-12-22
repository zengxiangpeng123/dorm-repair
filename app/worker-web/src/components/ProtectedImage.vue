<script setup>
import { ref, watch } from 'vue'
import { fileApi } from '../api/files'

const props = defineProps({
  zoom: Boolean,
  src: { type: String, required: true },
  alt: { type: String, default: '照片' }
})
const viewer = ref(null)
const url = ref('')
const state = ref('')

watch(() => props.src, async (src, _, onCleanup) => {
  let stale = false
  let blobUrl
  onCleanup(() => {
    stale = true
    if (blobUrl) URL.revokeObjectURL(blobUrl)
  })
  url.value = ''
  if (!src || src.startsWith('demo://')) {
    state.value = '暂无图片'
    return
  }
  state.value = '加载中'
  try {
    const blob = await fileApi.blob(src.split('/').pop())
    if (stale) return
    blobUrl = URL.createObjectURL(blob)
    url.value = blobUrl
  } catch {
    if (!stale) state.value = '加载失败'
  }
}, { immediate: true })
</script>

<template>
  <span class="protected-image">
    <template v-if="url && zoom">
      <button class="expand-photo" type="button" :aria-label="'放大' + alt" @click="viewer.showModal()">
        <img :src="url" :alt="alt" @error="url = ''; state = '加载失败'" />
      </button>
      <dialog ref="viewer" :aria-label="alt" @click.self="viewer.close()">
        <button autofocus type="button" @click="viewer.close()">关闭</button>
        <img :src="url" :alt="alt" />
      </dialog>
    </template>
    <img v-else-if="url" :key="url" :src="url" :alt="alt" @error="url = ''; state = '加载失败'" />
    <span v-else class="protected-image-fallback" role="img" :aria-label="alt + '，' + state">
      <svg width="18" height="18" aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7">
        <rect x="3" y="4" width="18" height="16" rx="3"/><circle cx="9" cy="10" r="2"/><path d="m4 18 5-4 3 2 4-5 5 5"/>
      </svg>
      {{ state }}
    </span>
  </span>
</template>

<style scoped>
.protected-image { display: block; width: 100%; height: 100%; overflow: hidden; border-radius: inherit; }
.protected-image img { display: block; width: 100%; height: 100%; object-fit: var(--photo-fit, cover); }
.protected-image-fallback {
  display: flex; flex-direction: column; align-items: center; justify-content: center;
  width: 100%; height: 100%; gap: 4px; background: var(--bg); color: var(--ink-2); font-size: var(--caption-size);
}
.expand-photo { display: block; width: 100%; height: 100%; padding: 0; border: 0; background: transparent; cursor: zoom-in; }
dialog { width: min(920px, 96vw); height: 90dvh; border: none; border-radius: 18px; background: #102034; padding: 54px 12px 12px; }
dialog::backdrop { background: #081526b8; }
dialog button { position: absolute; top: 6px; right: 10px; height: 44px; padding: 0 16px; color: white; background: none; border: none; }
.protected-image dialog img { object-fit: contain; }
</style>

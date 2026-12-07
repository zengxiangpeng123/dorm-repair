<script setup>
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { fileApi } from '../api/files'

const props = defineProps({
  src: { type: String, required: true },
  alt: { type: String, default: '照片' }
})
const url = ref('')
let objectUrl = ''

async function load () {
  if (objectUrl) URL.revokeObjectURL(objectUrl)
  objectUrl = ''
  url.value = ''
  if (!props.src || props.src.startsWith('demo://')) return
  try {
    const blob = await fileApi.blob(props.src.split('/').pop())
    objectUrl = URL.createObjectURL(blob)
    url.value = objectUrl
  } catch {
    url.value = ''
  }
}

onMounted(load)
watch(() => props.src, load)
onBeforeUnmount(() => { if (objectUrl) URL.revokeObjectURL(objectUrl) })
</script>

<template>
  <span class="protected-image">
    <img v-if="url" :src="url" :alt="alt" />
    <span v-else class="protected-image-fallback"><span aria-hidden="true">📷</span><span>{{ alt }}</span></span>
  </span>
</template>

<style scoped>
.protected-image { display: block; width: 100%; height: 100%; overflow: hidden; border-radius: inherit; }
.protected-image img { display: block; width: 100%; height: 100%; object-fit: cover; }
.protected-image-fallback {
  display: flex;
  width: 100%;
  height: 100%;
  align-items: center;
  justify-content: center;
  gap: 4px;
  color: #68768a;
  font-size: 12px;
}
</style>

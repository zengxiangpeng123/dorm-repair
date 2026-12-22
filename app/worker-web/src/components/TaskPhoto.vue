<script setup>
import { computed } from 'vue'
import ProtectedImage from './ProtectedImage.vue'
import water from '../assets/category_water.jpg'
import appliance from '../assets/category_appliance.jpg'
import furniture from '../assets/category_furniture.jpg'
import door from '../assets/category_door.jpg'

const props = defineProps({ order: { type: Object, required: true } })
const photo = computed(() => props.order.photosBefore?.find(src => src && !src.startsWith('demo://')))
const illustration = computed(() => {
  const { category, desc } = props.order
  if (category === '门窗家具' && /门|锁/.test(desc)) return door
  return { 给排水: water, 电器: appliance, 电气: appliance, 门窗家具: furniture }[category]
})
</script>

<template>
  <span class="task-photo">
    <ProtectedImage v-if="photo" :src="photo" alt="现场照片" />
    <img v-else-if="illustration" :src="illustration" alt="分类示意图" />
    <svg v-else viewBox="0 0 24 24" width="28" height="28" aria-hidden="true"><path d="M21 6a6 6 0 0 1-8 8L6 21a2 2 0 0 1-3-3l7-7a6 6 0 0 1 8-8l-4 4 3 3z" /></svg>
  </span>
</template>

<style scoped>
.task-photo { display: grid; place-items: center; width: 56px; height: 56px; border-radius: 12px; overflow: hidden; background: #e5e8ed; }
img { display: block; width: 100%; height: 100%; min-height: 0; object-fit: cover; }
svg { fill: none; stroke: var(--navy); stroke-width: 1.6; }
</style>

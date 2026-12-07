import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  base: `${process.env.VITE_APP_PREFIX || ''}/worker/`,
  plugins: [vue()],
  server: {
    strictPort: true,
    port: Number(process.env.WORKER_WEB_PORT || 5174),
    proxy: { '/api': { target: process.env.DORM_API_PROXY || 'http://127.0.0.1:8082', changeOrigin: true } }
  },
  build: { outDir: 'dist', chunkSizeWarningLimit: 1200 }
})

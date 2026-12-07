import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  base: `${process.env.VITE_APP_PREFIX || ''}/admin/`,
  plugins: [vue()],
  server: {
    strictPort: true,
    port: Number(process.env.ADMIN_WEB_PORT || 5175),
    proxy: { '/api': { target: process.env.DORM_API_PROXY || 'http://127.0.0.1:8082', changeOrigin: true } }
  },
  build: { outDir: 'dist', chunkSizeWarningLimit: 1200 }
})

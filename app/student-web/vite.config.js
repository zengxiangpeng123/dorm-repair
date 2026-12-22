import { fileURLToPath } from 'node:url'
import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  base: `${process.env.VITE_APP_PREFIX || ''}/student/`,
  plugins: [vue()],
  resolve: { alias: { '@dorm/ui': fileURLToPath(new URL('../web/packages/ui/tokens.css', import.meta.url)) } },
  server: {
    fs: { allow: ['..'] },
    strictPort: true,
    port: Number(process.env.STUDENT_WEB_PORT || 5173),
    proxy: { '/api': { target: process.env.DORM_API_PROXY || 'http://127.0.0.1:8082', changeOrigin: true } }
  },
  build: { outDir: 'dist', chunkSizeWarningLimit: 1200 }
})

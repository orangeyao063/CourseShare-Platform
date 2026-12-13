import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

// 使用相对路径，方便将 build 后的 dist 直接放到任意静态目录/子路径下。
export default defineConfig({
  base: './',
  plugins: [vue()],
  server: {
    port: 5173,
    open: true,
    // 开发期把 /api 代理到本地 Spring Boot，前端始终同源请求，避免 CORS。
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true
      }
    }
  },
  // 预览 dist 时同样代理，方便本地验收构建产物。
  preview: {
    port: 4173,
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true
      }
    }
  }
})

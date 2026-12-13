import { defineConfig } from 'vite'
import uni from '@dcloudio/vite-plugin-uni'

// 开发期把 /api 与 /uploads 都代理到本地 Spring Boot（http://localhost:8080），
// 这样 H5 用相对路径 /api、/uploads 也不会触发 CORS。生产环境由 Nginx 反代（见 courseshare-backend/nginx.conf）。
export default defineConfig({
  plugins: [uni()],
  server: {
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true
      },
      // 兼容库里早期资料存的 /uploads/** 旧地址，dev 下也能直接打开
      '/uploads': {
        target: 'http://localhost:8080',
        changeOrigin: true
      }
    }
  }
})

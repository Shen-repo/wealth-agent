import vue from '@vitejs/plugin-vue'
import { defineConfig } from 'vitest/config'

// 本地启用 Agent 鉴权时，由代理注入令牌，避免令牌进入浏览器产物
const agentToken = process.env.AGENT_AUTH_TOKEN

// https://vite.dev/config/
export default defineConfig({
  plugins: [vue()],
  server: {
    port: 5173,
    proxy: {
      // 将 /api 代理到后端 Spring Boot 服务
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true,
        headers: agentToken ? { Authorization: `Bearer ${agentToken}` } : {},
      },
    },
  },
  test: {
    environment: 'jsdom',
    include: ['src/**/*.spec.ts'],
  },
})

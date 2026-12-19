import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

/**
 * 开发与预览统一用 Vite 代理把 /api 发给后端（默认 http://127.0.0.1:8002）。
 * 可用 VITE_PROXY_TARGET 指向隔离端口。host 钉死 IPv4，避免 smoke 连到 IPv6。
 */
const proxyTarget = process.env.VITE_PROXY_TARGET ?? 'http://127.0.0.1:8002'
const proxy = {
  '/api': {
    target: proxyTarget,
    changeOrigin: true,
  },
}

export default defineConfig({
  plugins: [vue()],
  server: {
    host: '127.0.0.1',
    port: 5174,
    strictPort: true,
    proxy,
  },
  preview: {
    host: '127.0.0.1',
    port: 4174,
    strictPort: true,
    proxy,
  },
})

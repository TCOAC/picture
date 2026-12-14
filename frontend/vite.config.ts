/**
 * Picture 前端的 Vite 构建与开发服务器配置。
 * 职责：
 * 1. 开发服务器监听 127.0.0.1，并把 /api 请求（含 WebSocket 协作连接）代理到 Spring Boot 后端 http://127.0.0.1:8123；
 * 2. 注册 Vue、JSX、Vue DevTools 插件；
 * 3. 提供 @（指向 src）与 @api（指向 src/api）两个路径别名。
 */
import { fileURLToPath, URL } from 'node:url'

import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import vueJsx from '@vitejs/plugin-vue-jsx'
import vueDevTools from 'vite-plugin-vue-devtools'

// https://vite.dev/config/
export default defineConfig({
  // 开发服务器：/api 及其下的 WebSocket（ws: true）统一转发到后端 8123 端口，前端因此可同源调用接口
  server: { host: '127.0.0.1', proxy: { '/api': { target: 'http://127.0.0.1:8123', changeOrigin: true, ws: true } } },
  // 插件：Vue 单文件组件解析、JSX 支持、Vue 开发者工具面板
  plugins: [
    vue(),
    vueJsx(),
    vueDevTools(),
  ],
  // 路径别名：@ 指向 src 目录，@api 指向 src/api 目录
  resolve: {
    alias: {
      '@api': fileURLToPath(new URL('./src/api', import.meta.url)),
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
})

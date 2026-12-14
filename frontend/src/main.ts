/**
 * 前端应用入口。
 * 创建 Vue 应用，依次装配 Ant Design Vue（全局组件与重置样式）、Pinia 状态仓库、Vue Router，
 * 并引入 @/access 以注册全局路由守卫（登录与权限校验），最后挂载到 index.html 的 #app。
 */
import App from './App.vue'
import router from './router'
import Antd from 'ant-design-vue'
import 'ant-design-vue/dist/reset.css'
import { createApp } from 'vue'
import { createPinia } from 'pinia'
// 引入后会执行 access/index.ts 中的 router.beforeEach 全局守卫
import '@/access'
import './style.css'

const app = createApp(App)
// 全局注册 Ant Design Vue 组件
app.use(Antd)
// 注册 Pinia，供登录用户等全局状态使用
app.use(createPinia())
// 注册路由（守卫在 @/access 中已挂载）
app.use(router)

// 挂载到 #app 节点
app.mount('#app')


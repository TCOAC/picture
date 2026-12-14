/**
 * 全局 Axios 实例，所有接口请求的公共出口。
 * 职责：
 * 1. 统一 baseURL（VITE_API_ORIGIN 或当前页面源）、超时与携带 Cookie；
 * 2. 请求拦截器把本地保存的令牌写入 satoken 与 Authorization 请求头；
 * 3. 响应拦截器识别未登录错误码 40100，清理后跳转登录页并带上 redirect 参数。
 */
import axios from 'axios'
import { message } from 'ant-design-vue'

// 创建 Axios 实例
const myAxios = axios.create({
  // 默认与页面同源，开发环境由 Vite 代理到后端 8123 端口
  baseURL: import.meta.env.VITE_API_ORIGIN || window.location.origin,
  timeout: 60000,
  withCredentials: true,
})

// 全局请求拦截器
myAxios.interceptors.request.use(
  function (config) {
    // 从 localStorage 读取登录令牌（登录成功时由 store 或登录页写入）
    const token = window.localStorage.getItem('picture_auth_token')
    if (token) {
      // 同时以 satoken 与 Bearer 两种形式携带，兼容后端鉴权
      config.headers = config.headers || {}
      config.headers.satoken = token
      config.headers.Authorization = `Bearer ${token}`
    }
    return config
  },
  function (error) {
    // Do something with request error
    return Promise.reject(error)
  },
)

// 全局响应拦截器
myAxios.interceptors.response.use(
  function (response) {
    const { data } = response
    // 未登录
    if (data.code === 40100) {
      // 不是获取用户信息的请求，并且用户目前不是已经在用户登录页面，则跳转到登录页面
      // 跳转时带上 redirect 参数，登录成功后由登录页带回原页面
      if (
        !response.config.url?.includes('user/get/login') &&
        !window.location.pathname.includes('/user/login')
      ) {
        message.warning('请先登录')
        window.location.href = `/user/login?redirect=${encodeURIComponent(window.location.pathname + window.location.search)}`
      }
    }
    return response
  },
  function (error) {
    // Any status codes that falls outside the range of 2xx cause this function to trigger
    // Do something with response error
    return Promise.reject(error)
  },
)

export default myAxios

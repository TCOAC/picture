/**
 * 登录用户全局状态（Pinia）。
 * 暴露 loginUser（当前登录用户）、fetchLoginUser（从后端拉取登录态）、setLoginUser（更新并持久化令牌）。
 * 依赖接口：GET /api/user/get/login。
 */
import { defineStore } from 'pinia'
import { ref } from 'vue'
import { getLoginUserUsingGet } from '@api/userController'
import ACCESS_ENUM from '@/access/accessEnum.ts'

export const useLoginUserStore = defineStore('loginUser', () => {
  // 默认值表示未登录
  const loginUser = ref<API.LoginUserVO>({
    userName: '未登录',
  })

  /**
   * 拉取当前登录用户信息（路由守卫首次进入时也会调用）。
   * 成功时写入 loginUser；接口返回非 0 或请求异常（如未登录、401）时，
   * 显式把 userRole 置为 notLogin，避免残留上一次的登录态。
   */
  async function fetchLoginUser() {
    try {
      const res = await getLoginUserUsingGet()
      if (res.data.code === 0) loginUser.value = res.data.data!
      else loginUser.value = { userRole: ACCESS_ENUM.NOT_LOGIN }
    } catch {
      // 未登录：显式标记为 notLogin
      loginUser.value = { userRole: ACCESS_ENUM.NOT_LOGIN }
    }
  }


  /**
   * 更新全局登录用户；若携带 token，则同时写入 localStorage，
   * 后续请求由 request.ts 的拦截器读取该令牌附加到请求头。
   */
  function setLoginUser(newLoginUser: any) {
    loginUser.value = newLoginUser
    if (newLoginUser?.token) window.localStorage.setItem('picture_auth_token', newLoginUser.token)
  }

  return { loginUser, setLoginUser, fetchLoginUser }
})

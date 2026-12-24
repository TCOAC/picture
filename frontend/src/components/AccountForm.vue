<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import {
  userLoginUsingPost as userLogin,
  userRegisterUsingPost as userRegister,
} from '@/api/userController'
import { useLoginUserStore } from '@/store/loginUser'
const props = defineProps<{ register?: boolean }>()
const store = useLoginUserStore()
const router = useRouter()
const route = useRoute()
const busy = ref(false)
const error = ref('')
const generated = ref(false)
const local = ['localhost', '127.0.0.1', '[::1]'].includes(location.hostname)
const fields = reactive({ userAccount: '', userPassword: '', checkPassword: '' })
const destination = computed(() => {
  const path = route.query.redirect
  if (typeof path !== 'string' || !/^\/(?![\/\\])/.test(path)) return '/'
  const resolved = router.resolve(path)
  return resolved.matched.length && !resolved.path.startsWith('/user/') ? resolved.fullPath : '/'
})
function prepareDemo() {
  const random = (length: number) =>
    Array.from(crypto.getRandomValues(new Uint8Array(length)), (x) =>
      x.toString(16).padStart(2, '0'),
    ).join('')
  fields.userAccount = 'demo' + random(4)
  fields.userPassword = fields.checkPassword = random(10)
  generated.value = true
  error.value = ''
}
watch(
  () => route.query.demo,
  (demo) => {
    if (local && props.register && demo === '1') prepareDemo()
  },
  { immediate: true },
)
async function submit() {
  if (busy.value) return
  error.value = ''
  const userAccount = fields.userAccount.trim()
  const userPassword = fields.userPassword
  if (!userAccount || userPassword.length < 8) {
    error.value = '请输入账号和至少 8 位密码'
    return
  }
  if (props.register && userPassword !== fields.checkPassword) {
    error.value = '两次输入的密码不一致'
    return
  }
  busy.value = true
  let created = false
  try {
    if (props.register) {
      const result = await userRegister({
        userAccount,
        userPassword,
        checkPassword: fields.checkPassword,
      })
      if (result.data.code !== 0) throw new Error(result.data.message || '注册失败')
      created = true
    }
    const { data } = await userLogin({ userAccount, userPassword })
    if (data.code !== 0 || !data.data) throw new Error(data.message || '请检查账号或密码')
    const token = (data.data as { token?: string }).token
    if (token) window.localStorage.setItem('picture_auth_token', token)
    else window.localStorage.removeItem('picture_auth_token')
    store.setLoginUser(data.data)
    message.success(created ? '注册成功，已登录' : '登录成功')
    await router.replace(destination.value)
  } catch (e) {
    error.value = created
      ? '账号已创建，请使用刚才的账号密码登录'
      : e instanceof Error
        ? e.message
        : '服务连接失败，请稍后重试'
  } finally {
    busy.value = false
  }
}
</script>
<template>
  <div class="account-page">
    <div class="account-panel">
      <div class="account-badge">PICTURE</div>
      <h2>云图库 - {{ register ? '用户注册' : '用户登录' }}</h2>
      <p>管理个人素材，邀请团队成员一起编辑。</p>
      <form @submit.prevent="submit">
        <label
          >账号<a-input
            v-model:value="fields.userAccount"
            autocomplete="username"
            placeholder="请输入账号"
            size="large"
        /></label>
        <label
          >密码<a-input-password
            v-model:value="fields.userPassword"
            :autocomplete="register ? 'new-password' : 'current-password'"
            placeholder="请输入密码"
            size="large"
        /></label>
        <label v-if="register"
          >确认密码<a-input-password
            v-model:value="fields.checkPassword"
            autocomplete="new-password"
            placeholder="请确认密码"
            size="large"
        /></label>
        <a-alert
          v-if="generated"
          type="info"
          message="注册前请保存账号，点击眼睛查看密码。体验账号为普通账号，可重复登录。"
        />
        <a-alert v-if="error" type="error" :message="error" role="alert" />
        <a-button type="primary" block size="large" :loading="busy" html-type="submit">{{
          register ? '注册并登录' : '登录'
        }}</a-button>
        <a-button v-if="register && local" :disabled="busy" block size="large" @click="prepareDemo"
          >自动填写体验账号</a-button
        >
      </form>
      <div class="account-links">
        <RouterLink to="/">返回首页</RouterLink>
        <RouterLink
          :to="{ path: register ? '/user/login' : '/user/register', query: route.query }"
          >{{ register ? '去登录' : '去注册' }}</RouterLink
        >
      </div>
    </div>
  </div>
</template>
<style scoped>
.account-page {
  display: grid;
  place-items: center;
  min-height: calc(100vh - 205px);
  padding: 28px 12px;
  background: radial-gradient(ellipse at 50% 35%, #e7eaff, transparent 70%);
}
.account-panel {
  width: min(410px, 100%);
  padding: 32px;
  background: white;
  border: 1px solid #e8eaf4;
  border-radius: 20px;
  box-shadow: 0 15px 50px #2833740d;
}
.account-panel h2 {
  font-size: 23px;
  margin: 10px 0;
  color: #182449;
}
.account-panel p {
  color: #65718c;
  margin-bottom: 24px;
}
.account-badge {
  font-weight: 700;
  font-size: 12px;
  letter-spacing: 2px;
  color: #575bd6;
}
.account-panel form {
  display: grid;
  gap: 16px;
}
.account-panel label {
  display: grid;
  gap: 6px;
  font-size: 14px;
  color: #394260;
}
.account-links {
  margin-top: 18px;
  display: flex;
  justify-content: space-between;
}
.account-links a {
  color: #395aba;
}
@media (max-width: 540px) {
  .account-page {
    padding: 12px 0;
  }
  .account-panel {
    padding: 20px;
  }
}
</style>

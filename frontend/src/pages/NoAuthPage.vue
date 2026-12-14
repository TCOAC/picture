<script setup lang="ts">
/**
 * 无权限提示页，路由 /noAuth（meta.hideInMenu，不出现在导航菜单中）。
 * 全局路由守卫在已登录但权限不足时跳转至此；纯静态页面，不请求接口。
 */
</script>

<template>
  <div style="text-align: center; padding-top: 100px">
    <h2>你没有权限</h2>
    <p>请联系管理员开通相关权限</p>
  </div>
</template>

<style scoped></style>

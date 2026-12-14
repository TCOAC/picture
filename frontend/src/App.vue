<script setup lang="ts">
/**
 * 根组件。
 * 只负责把整个应用包进 BasicLayout（页头 + 内容区 + 页脚），
 * 具体页面由 BasicLayout 内的 <router-view> 按路由渲染。
 */
import BasicLayout from '@/layouts/BasicLayout.vue'
</script>

<template>
  <!-- 应用根容器，布局统一交给 BasicLayout -->
  <div id="app">
    <BasicLayout />
  </div>
</template>

<style>
#app {
}
</style>

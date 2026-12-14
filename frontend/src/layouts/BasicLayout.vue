<template>
  <div id="basicLayout">
    <a-layout style="min-height: 100vh">
      <a-layout-header class="header"><GlobalHeader /></a-layout-header>
      <a-layout-content class="content"><router-view /></a-layout-content>
      <a-layout-footer class="footer">Picture ©2026</a-layout-footer>
    </a-layout>
  </div>
</template>

<script setup lang="ts">
/**
 * 基础布局：顶部 GlobalHeader、中间白色内容卡片（router-view）、底部版权栏。
 * 所有业务页面都渲染在这里；布局本身不发起任何接口请求。
 */
import GlobalHeader from '@/components/GlobalHeader.vue'
</script>

<style scoped>
#basicLayout {
  background: #f5f6f7;
}

#basicLayout .header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-inline: 20px;
  margin-bottom: 16px;
  color: unset;
  background: white;
}

#basicLayout .content {
  /* 内容变成居中的白色卡片 */
  width: 1200px;
  margin: 0 auto 28px;
  padding: 20px;
  background: white;
  border-radius: 8px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
  min-height: calc(100vh - 180px);
}

#basicLayout .footer {
  background: #efefef;
  padding: 16px;
  position: fixed;
  bottom: 0;
  left: 0;
  right: 0;
  text-align: center;
}
</style>

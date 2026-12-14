<script setup lang="ts">
/**
 * 主页，路由 /，直接复用公共图库页面。
 * 这里只负责挂载 GalleryPage；列表、筛选与颜色检索等请求都在 GalleryPage 内发起。
 */
import GalleryPage from '@/pages/GalleryPage.vue'</script><template><GalleryPage /></template>

<script setup lang="ts">
/**
 * 分享页，路由 /share/:code，凭分享时生成的一次性分享码访问（链接 7 天有效）。
 * 挂载时调用 GET /api/picture/share/get?code=... 拉取图片，失效或撤销则展示 404 结果页。
 * 图片本身通过 /api/media/...?code= 带码读取，「查看详情」跳转 /picture/:id?code=...
 */
// 依赖、状态与初始化：解析路由分享码，请求分享详情并记录错误提示
import { onMounted,ref } from 'vue';import {useRoute} from 'vue-router';import {api,media,type Picture} from '@/api/gallery';const route=useRoute(),picture=ref<Picture>(),error=ref('');onMounted(async()=>{try{picture.value=await api<Picture>(`/picture/share/get?code=${route.params.code}`,undefined,'GET')}catch(e){error.value=(e as Error).message}})
</script><template><div v-if="picture" class="share-page"><img :src="media(picture,false,route.params.code as string)" :alt="picture.name"/><h1>{{picture.name}}</h1><p>{{picture.introduction}}</p><RouterLink :to="`/picture/${picture.id}?code=${route.params.code}`">查看详情</RouterLink></div><a-result v-else-if="error" status="404" title="分享链接已失效" :sub-title="error"/></template>

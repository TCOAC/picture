<script setup lang="ts">
import { ref, computed, watch } from 'vue'
import { useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import { useLoginUserStore } from '@/store/loginUser'
import { api, type Picture, type Space } from '@/api/gallery'
import { variants, sampleUrl, type Sample } from '@/samples'
const props = defineProps<{ sample: Sample; initial?: string }>()
const emit = defineEmits<{ close: [] }>()
const router = useRouter()
const store = useLoginUserStore()
const saving = ref(false)
const isHouse = computed(() => props.sample.file === 'original.png')
const file = ref(props.sample.file)
watch(
  () => props.sample,
  () => {
    file.value =
      isHouse.value && variants.some((v) => v.file === props.initial)
        ? props.initial!
        : props.sample.file
  },
  { immediate: true },
)
const info = ref('')
async function save() {
  if (saving.value) return
  if (!store.loginUser.id) {
    await router.push({
      path: '/user/login',
      query: { redirect: '/?sample=' + props.sample.file + '&variant=' + file.value },
    })
    return
  }
  saving.value = true
  try {
    const result = await fetch(sampleUrl(file.value))
    if (!result.ok) throw new Error('读取示例失败，请刷新重试')
    const blob = await result.blob()
    if (!blob.type.startsWith('image/')) throw new Error('无法读取示例图片')
    const spaces = await api<Space[]>('/space/mine', undefined, 'GET')
    const space =
      spaces.find(
        (s) => Number(s.spaceType) === 0 && String(s.userId) === String(store.loginUser.id),
      ) ??
      (await api<Space>('/space/add', { spaceName: '我的灵感库', spaceType: 0, spaceLevel: 0 }))
    const body = new FormData()
    body.append('file', blob, file.value)
    body.append('spaceId', String(space.id))
    body.append('name', props.sample.name)
    body.append('category', props.sample.category)
    body.append(
      'introduction',
      props.sample.sourceUrl
        ? props.sample.source + ' · ' + props.sample.sourceUrl
        : '本地示例作品',
    )
    body.append('tags', JSON.stringify(props.sample.tags))
    const picture = await api<Picture>('/picture/upload', body)
    message.success('已保存到私人空间')
    await router.push('/picture/' + picture.id)
  } catch (e) {
    message.error((e as Error).message)
  } finally {
    saving.value = false
  }
}
</script>
<template>
  <a-modal
    open
    :title="sample.name"
    width="820px"
    :closable="!saving"
    :keyboard="!saving"
    :mask-closable="!saving"
    @cancel="emit('close')"
  >
    <div class="media-box">
      <img
        :src="sampleUrl(file)"
        :alt="sample.name"
        @load="
          info =
            ($event.target as HTMLImageElement).naturalWidth +
            ' × ' +
            ($event.target as HTMLImageElement).naturalHeight
        "
      />
    </div>
    <div class="meta">
      <span>{{ sample.category }} · {{ info }}</span>
      <a v-if="sample.sourceUrl" :href="sample.sourceUrl" target="_blank" rel="noopener noreferrer"
        >{{ sample.source }} ↗</a
      >
      <a-radio-group v-if="isHouse" v-model:value="file" :disabled="saving" button-style="solid">
        <a-radio-button v-for="v in variants" :key="v.file" :value="v.file">{{
          v.label
        }}</a-radio-button>
      </a-radio-group>
    </div>
    <p v-if="isHouse">切换查看已生成的效果，不会调用模型。保存后可编辑当前版本。</p>
    <template #footer>
      <p>首次保存会自动创建私人空间，图片仅自己可见。</p>
      <a-space wrap
        ><a :href="sampleUrl(file)" download>下载图片</a>
        <a-button type="primary" :loading="saving" @click="save">{{
          store.loginUser.id ? '保存到私人空间并编辑' : '登录后保存与编辑'
        }}</a-button></a-space
      >
    </template>
  </a-modal>
</template>
<style scoped>
.media-box {
  border-radius: 12px;
  background: #111425;
  display: grid;
  place-items: center;
  overflow: hidden;
}
.media-box img {
  width: 100%;
  height: min(50vh, 480px);
  object-fit: contain;
}
.meta {
  display: flex;
  gap: 12px;
  align-items: center;
  flex-wrap: wrap;
  justify-content: space-between;
  margin-top: 12px;
}
p {
  margin: 10px 0;
  color: #69708b;
  font-size: 13px;
}
</style>

<script setup lang="ts">
import { ref, reactive, onMounted, onBeforeUnmount } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import { api, type Picture, type Space } from '@/api/gallery'
import { useLoginUserStore } from '@/store/loginUser'
import ImageCropper from '@/components/ImageCropper.vue'
import PictureTaxonomy from '@/components/PictureTaxonomy.vue'
const route = useRoute(),
  router = useRouter(),
  store = useLoginUserStore()
const replacing = route.query.id ? String(route.query.id) : undefined
const loaded = ref(!replacing)
const form = reactive({
  name: '',
  introduction: '',
  category: '',
  tags: '',
  spaceId: route.query.spaceId ? String(route.query.spaceId) : (undefined as string | undefined),
  url: '',
})
const source = ref('keyword')
const keyword = reactive({ provider: 'openverse', searchText: '', count: 10, namePrefix: '' })
const file = ref<File>(),
  preview = ref(''),
  busy = ref(false),
  error = ref(''),
  cropOpen = ref(false),
  original = ref<File>(),
  tab = ref(!replacing && route.query.batch === '1' && store.loginUser.userRole === 'admin' ? 'batch' : 'file'),
  spaces = ref<Space[]>([]),
  batch = ref(''),
  batchResults = ref<{ url: string; success: boolean; message?: string }[]>([])
onMounted(async () => {
  try {
    spaces.value = await api<Space[]>('/space/mine', undefined, 'GET')
    if (replacing) {
      const old = await api<Picture>('/picture/get/vo', { id: replacing }, 'GET')
      Object.assign(form, {
        name: old.name,
        introduction: old.introduction || '',
        category: old.category || '',
        tags: old.tags.join(','),
        spaceId: old.spaceId ? String(old.spaceId) : undefined,
      })
      loaded.value = true
    }
  } catch (e) {
    error.value = (e as Error).message
  }
})
onBeforeUnmount(() => {
  if (preview.value) URL.revokeObjectURL(preview.value)
})
function choose(value?: File, cropped = false) {
  if (!value) return
  if (value.size > 2 * 1024 * 1024) {
    message.error('图片不能超过 2MB')
    return
  }
  if (!cropped) original.value = value
  file.value = value
  if (preview.value) URL.revokeObjectURL(preview.value)
  preview.value = URL.createObjectURL(value)
  if (!form.name) form.name = value.name.replace(/\.[^.]+$/, '')
}
async function submit(expand = false) {
  if (!loaded.value || busy.value) return
  busy.value = true
  error.value = ''
  try {
    const meta = {
      spaceId: form.spaceId,
      name: form.name || undefined,
      introduction: form.introduction,
      category: form.category,
      tags: JSON.stringify(
        form.tags
          .split(/[,，]/)
          .map((x) => x.trim())
          .filter(Boolean),
      ),
    }
    if (tab.value === 'batch') {
      batchResults.value = []
      if (source.value === 'keyword' && !keyword.searchText.trim()) throw new Error('请输入关键词')
      const links = batch.value
        .split(/\r?\n/)
        .map((x) => x.trim())
        .filter(Boolean)
      const params =
        source.value === 'keyword'
          ? keyword
          : source.value === 'page'
            ? { url: batch.value.trim() }
            : { urls: links }
      batchResults.value = await api('/picture/import/batch', { ...meta, ...params })
      const done = batchResults.value.filter((item) => item.success).length
      message.info(`成功导入 ${done} 张，失败 ${batchResults.value.length - done} 张`)
      return
    }
    let p: Picture
    if (tab.value === 'url')
      p = await api('/picture/import/url', { id: replacing, url: form.url.trim(), ...meta })
    else {
      if (!file.value) throw new Error('请先选择图片')
      const data = new FormData()
      data.append('file', file.value)
      if (replacing) data.append('id', replacing)
      if (form.spaceId) data.append('spaceId', form.spaceId)
      data.append('name', form.name)
      data.append('introduction', form.introduction)
      data.append('category', form.category)
      data.append(
        'tags',
        JSON.stringify(
          form.tags
            .split(/[,，]/)
            .map((x) => x.trim())
            .filter(Boolean),
        ),
      )
      p = await api('/picture/upload', data)
    }
    message.success('上传成功')
    await router.push({ path: `/picture/${p.id}`, query: expand ? { expand: '1' } : {} })
  } catch (e) {
    error.value = (e as Error).message
  } finally {
    busy.value = false
  }
}
</script>
<template>
  <div class="page-heading">
    <span class="eyebrow">CREATE / UPLOAD</span>
    <h1>{{ replacing ? '替换图片' : '把灵感存进云端' }}</h1>
    <p class="muted">支持 JPG、PNG、WebP，每张不超过 2MB / 2500 万像素。</p>
  </div>
  <div class="upload-layout">
    <section class="panel">
      <a-tabs v-model:active-key="tab"
        ><a-tab-pane key="file" tab="本地上传"
          ><label
            class="drop-zone"
            @dragover.prevent
            @drop.prevent="choose($event.dataTransfer?.files[0])"
            ><img v-if="preview" :src="preview" alt="上传预览" /><template v-else
              ><span class="upload-mark">＋</span>
              <h3>点击选择或拖拽图片到这里</h3>
              <p>创作的下一站，从一张图片开始</p></template
            ><input
              type="file"
              accept="image/png,image/jpeg,image/webp"
              aria-label="选择图片"
              @change="
                choose(($event.target as HTMLInputElement).files?.[0])
              " /></label>
            <a-space v-if="preview" style="margin-top:12px">
              <a-button @click="cropOpen = true">裁剪图片</a-button>
              <a-button v-if="file !== original" @click="choose(original)">恢复原图</a-button>
            </a-space>
            <ImageCropper v-if="preview" v-model:open="cropOpen" :source="preview" @cropped="choose($event, true)" />
          </a-tab-pane
        ><a-tab-pane key="url" tab="链接导入"
          ><a-input v-model:value="form.url" placeholder="https://example.com/image.jpg" />
          <p class="muted">请使用可直接访问的公网图片链接。</p></a-tab-pane
        ><a-tab-pane
          v-if="!replacing && store.loginUser.userRole === 'admin'"
          key="batch"
          tab="批量采集"
          ><a-radio-group v-model:value="source" @change="batchResults = []">
            <a-radio-button value="keyword">关键词</a-radio-button>
            <a-radio-button value="page">网页</a-radio-button>
            <a-radio-button value="links">图片链接</a-radio-button>
          </a-radio-group>
          <p class="muted">仅导入有权使用的图片。关键词将发送到所选服务。Openverse 仅检索 CC0 和公共领域标记素材。</p>
          <a-form v-if="source === 'keyword'" layout="vertical">
            <a-form-item label="素材来源">
              <a-radio-group v-model:value="keyword.provider">
                <a-radio-button value="openverse">Openverse</a-radio-button>
                <a-radio-button value="bing">Bing</a-radio-button>
              </a-radio-group>
            </a-form-item>
            <a-form-item label="搜索关键词"
              ><a-input
                v-model:value="keyword.searchText"
                :maxlength="80"
                placeholder="例如，海边日落"
            /></a-form-item>
            <a-form-item label="采集数量（最多 30 张）"
              ><a-input-number v-model:value="keyword.count" :min="1" :max="30" :precision="0"
            /></a-form-item>
            <a-form-item label="名称前缀"
              ><a-input
                v-model:value="keyword.namePrefix"
                :maxlength="120"
                placeholder="默认使用关键词，自动追加序号"
            /></a-form-item>
          </a-form>
          <a-input
            v-else-if="source === 'page'"
            v-model:value="batch"
            placeholder="输入网页 URL，提取最多 10 张图片"
          />
          <a-textarea
            v-else
            v-model:value="batch"
            :rows="9"
            placeholder="每行一个图片链接（最多 10 张）"
          /><a-list v-if="batchResults.length" :data-source="batchResults"
            ><template #renderItem="{ item }"
              ><a-list-item
                >{{ item.success ? '✓ 成功' : '× ' + item.message }} — {{ item.url }}</a-list-item
              ></template
            ></a-list
          ></a-tab-pane
        ></a-tabs
      >
    </section>
    <section class="panel">
      <a-form :model="form" layout="vertical" @finish="submit()"
        ><a-form-item label="保存位置"
          ><a-select
            :disabled="!!replacing"
            v-model:value="form.spaceId"
            placeholder="公共图库"
            allow-clear
            :options="
              spaces.filter(s => s.role !== 'viewer').map((s) => ({ label: s.spaceName, value: String(s.id) }))
            " /></a-form-item
        ><template v-if="tab !== 'batch'"
          ><a-form-item label="图片名称"
            ><a-input v-model:value="form.name" :maxlength="128" /></a-form-item
          ><a-form-item label="简介"
            ><a-textarea
              v-model:value="form.introduction"
              :maxlength="800"
              :rows="3" /></a-form-item
          ><PictureTaxonomy v-model:category="form.category" v-model:tags="form.tags" /></template
        ><a-alert v-if="error" type="error" :message="error" show-icon class="mb" /><a-button
          type="primary"
          html-type="submit"
          :disabled="!loaded"
          block
          size="large"
          :loading="busy"
          >{{ tab === 'batch' ? '开始采集' : '上传并保存' }}</a-button
        >
        <a-button v-if="tab !== 'batch'" block style="margin-top:10px" :disabled="!loaded || busy" @click="submit(true)">上传后进入 AI 扩图</a-button>
        <p class="muted">公共图库的作品由管理员审核后展示。</p></a-form
      >
    </section>
  </div>
</template>

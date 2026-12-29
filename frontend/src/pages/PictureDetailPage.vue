<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import { api, media, size, status, type Picture } from '@/api/gallery'
import { useLoginUserStore } from '@/store/loginUser'
import ExactColor from '@/components/ExactColor.vue'
import ImageCropper from '@/components/ImageCropper.vue'
import PictureTaxonomy from '@/components/PictureTaxonomy.vue'
const route = useRoute(),
  router = useRouter(),
  store = useLoginUserStore()
const picture = ref<Picture>(),
  busy = ref(false),
  editing = ref(false),
  sharing = ref(false),
  aiOpen = ref(false),
  outpaintOpen = ref(false),
  cropOpen = ref(false),
  aiPrompt = ref(''),
  outpaintPrompt = ref(''),
  outpaintScale = ref(1.5),
  shareUrl = ref(''),
  collab = ref<WebSocket>(),
  connected = ref(false),
  lock = ref(false),
  rotation = ref(0),
  flip = ref(false),
  note = ref(''),
  spaceRole = ref(''),
  spaceType = ref(0),
  heartbeat = ref<number>()
const canEdit = computed(
  () =>
    picture.value &&
    (picture.value.spaceId
      ? ['admin', 'editor'].includes(spaceRole.value)
      : store.loginUser.userRole === 'admin' ||
        String(picture.value.userId) === String(store.loginUser.id)),
)
const form = ref({ name: '', introduction: '', category: '', tags: '' })
async function load() {
  try {
    const code = route.query.code
    picture.value = await api<Picture>(
      `/picture/get/vo?id=${route.params.id}${code ? `&code=${encodeURIComponent(String(code))}` : ''}`,
      undefined,
      'GET',
    )
    form.value = {
      name: picture.value.name,
      introduction: picture.value.introduction || '',
      category: picture.value.category || '',
      tags: picture.value.tags.join(','),
    }
    spaceRole.value = ''
    spaceType.value = 0
    if (picture.value.spaceId)
      try {
        const info = await api<{ role: string; space: { spaceType: number } }>(
          `/space/get/vo?id=${picture.value.spaceId}`,
          undefined,
          'GET',
        )
        spaceRole.value = info.role
        spaceType.value = info.space.spaceType
      } catch {
        spaceRole.value = 'viewer'
      }
  } catch (e) {
    message.error((e as Error).message)
  }
}
async function save() {
  if (!picture.value) return
  busy.value = true
  try {
    await api('/picture/edit', {
      id: picture.value.id,
      ...form.value,
      tags: form.value.tags
        .split(/[,，]/)
        .map((x) => x.trim())
        .filter(Boolean),
    })
    message.success('已保存，公共图片将重新进入审核')
    editing.value = false
    await load()
  } catch (e) {
    message.error((e as Error).message)
  } finally {
    busy.value = false
  }
}
async function share() {
  if (!picture.value) return
  busy.value = true
  try {
    const code = await api<string>('/picture/share', { id: picture.value.id })
    shareUrl.value = `${location.origin}/share/${code}`
    sharing.value = true
  } catch (e) {
    message.error((e as Error).message)
  } finally {
    busy.value = false
  }
}
async function revoke() {
  try {
    await api('/picture/share/revoke', { id: picture.value!.id })
    shareUrl.value = ''
    sharing.value = false
    message.success('分享链接已撤销')
  } catch (e) {
    message.error((e as Error).message)
  }
}
async function copy() {
  try {
    await navigator.clipboard.writeText(shareUrl.value)
    message.success('已复制分享链接')
  } catch {
    message.info(shareUrl.value)
  }
}
async function remove() {
  if (!picture.value || !window.confirm('删除这张图片？')) return
  try {
    await api('/picture/delete', { id: picture.value.id })
    message.success('图片已删除')
    await router.push('/my')
  } catch (e) {
    message.error((e as Error).message)
  }
}
function download() {
  if (picture.value)
    window.location.href = media(
      picture.value,
      false,
      (route.query.code as string) || undefined,
      true,
    )
}
const zoom = ref(1)
const mayTransform = computed(() => canEdit.value && (!collab.value || lock.value))

function resetTransform() {
  rotation.value = 0
  flip.value = false
  zoom.value = 1
}
function disconnect() {
  const socket = collab.value
  collab.value = undefined
  if (heartbeat.value) window.clearInterval(heartbeat.value)
  if (socket?.readyState === WebSocket.OPEN) socket.send(JSON.stringify({ type: 'release' }))
  socket?.close()
  connected.value = lock.value = false
  note.value = ''
  resetTransform()
}
function requestControl() {
  if (collab.value?.readyState !== WebSocket.OPEN || busy.value) return
  collab.value.send(JSON.stringify({ type: lock.value ? 'release' : 'lock' }))
}
function connect() {
  if (collab.value) return disconnect()
  if (!picture.value?.spaceId) return
  const protocol = location.protocol === 'https:' ? 'wss:' : 'ws:'
  const socket = new WebSocket(
    `${protocol}//${location.host}/api/ws/picture?pictureId=${picture.value.id}`,
  )
  collab.value = socket
  socket.onopen = () => {
    if (collab.value !== socket) return socket.close()
    connected.value = true
    socket.send(JSON.stringify({ type: 'lock' }))
    heartbeat.value = window.setInterval(() => {
      if (lock.value && socket.readyState === WebSocket.OPEN) socket.send(JSON.stringify({ type: 'heartbeat' }))
    }, 10000)
  }
  socket.onclose = () => {
    if (collab.value === socket) {
      disconnect()
      note.value = '协作连接已关闭'
    }
  }
  socket.onmessage = ({ data }) => {
    if (collab.value !== socket) return
    const event = JSON.parse(data)
    if (event.type === 'release') {
      lock.value = false
      note.value = '编辑权已释放，可点击「接手编辑」继续'
      resetTransform()
      return
    }
    lock.value = event.type !== 'busy' && event.self === true
    note.value = lock.value
      ? '已进入编辑，其他成员可以同步预览'
      : '另一位成员正在编辑，当前为同步预览'
    if (event.type === 'transform') {
      rotation.value = event.rotation
      flip.value = event.flip
      zoom.value = event.zoom ?? 1
    }
    if (event.type === 'refresh') {
      resetTransform()
      void load()
    }
  }
}
function transform(turn = 0, delta = 0, mirror = false) {
  if (!mayTransform.value) return
  rotation.value = (rotation.value + turn + 360) % 360
  zoom.value = Math.min(3, Math.max(0.25, zoom.value + delta))
  if (mirror) flip.value = !flip.value
  collab.value?.send(
    JSON.stringify({
      type: 'transform',
      rotation: rotation.value,
      flip: flip.value,
      zoom: zoom.value,
    }),
  )
}
async function saveTransform() {
  if (!picture.value || !mayTransform.value) return
  busy.value = true
  try {
    picture.value = await api<Picture>('/picture/transform', {
      id: picture.value.id,
      rotation: rotation.value,
      flip: flip.value,
      zoom: zoom.value,
    })
    resetTransform()
    message.success('图片编辑已保存')
    if (collab.value?.readyState === WebSocket.OPEN)
      collab.value.send(JSON.stringify({ type: 'refresh' }))
  } catch (e) {
    message.error((e as Error).message)
  } finally {
    busy.value = false
  }
}
async function aiEdit() {
  if (!picture.value || busy.value || !mayTransform.value) return
  busy.value = true
  try {
    picture.value = await api<Picture>('/picture/ai/edit', {
      id: picture.value.id,
      prompt: aiPrompt.value,
    })
    message.success('AI 编辑完成')
    aiOpen.value = false
    aiPrompt.value = ''
    await cropped(picture.value)
  } catch (e) {
    message.error((e as Error).message)
  } finally {
    busy.value = false
  }
}
interface OutpaintTask {
  taskId: string
  status: string
  message?: string
  preview?: string
}
const preview = ref('')
const previewSource = ref('')
let generation = 0
function clearPreview() {
  generation++
  if (preview.value) URL.revokeObjectURL(preview.value)
  preview.value = ''
}
watch(outpaintOpen, (open) => {
  if (!open) clearPreview()
})
onBeforeUnmount(clearPreview)
async function outpaint() {
  if (!picture.value || busy.value || !mayTransform.value) return
  busy.value = true
  const run = ++generation
  const original = picture.value
  try {
    if (preview.value) {
      const latest = await api<Picture>('/picture/get/vo', { id: original.id }, 'GET')
      if (latest.url !== previewSource.value) {
        clearPreview()
        await load()
        throw new Error('原图已更新，请重新生成')
      }
      const body = new FormData()
      body.append('file', await (await fetch(preview.value)).blob(), 'expanded.png')
      body.append('id', String(latest.id))
      body.append('name', latest.name)
      body.append('introduction', latest.introduction || '')
      body.append('category', latest.category || '')
      body.append('tags', JSON.stringify(latest.tags))
      if (generation !== run) return
      await cropped(await api<Picture>('/picture/upload', body))
      outpaintOpen.value = false
      message.success('已应用扩图结果')
      return
    }
    previewSource.value = original.url
    let state = await api<OutpaintTask>('/picture/ai/outpaint/task', {
      id: original.id,
      scale: outpaintScale.value,
      prompt: outpaintPrompt.value,
      preview: true,
    })
    for (let i = 0; i < 150 && ['PENDING', 'RUNNING'].includes(state.status); i++) {
      await new Promise((resolve) => setTimeout(resolve, 1000))
      if (generation !== run) return
      state = await api<OutpaintTask>('/picture/ai/outpaint/task', { taskId: state.taskId }, 'GET')
    }
    if (generation !== run) return
    if (!state.preview) throw new Error(state.message || '扩图未完成，原图保持不变')
    const bytes = Uint8Array.from(atob(state.preview), (c) => c.charCodeAt(0))
    const blob = new Blob([bytes], { type: bytes[0] === 255 ? 'image/jpeg' : 'image/png' })
    const bitmap = await createImageBitmap(blob)
    bitmap.close()
    if (generation === run) preview.value = URL.createObjectURL(blob)
  } catch (e) {
    message.error((e as Error).message)
  } finally {
    busy.value = false
  }
}
async function cropped(updated: Picture) {
  picture.value = updated
  await load()
  if (collab.value?.readyState === WebSocket.OPEN)
    collab.value.send(JSON.stringify({ type: 'refresh' }))
}
watch(
  () => route.params.id,
  () => {
    disconnect()
    outpaintOpen.value = false
    clearPreview()
    void load().then(() => {
      if (route.query.expand === '1' && canEdit.value) {
        outpaintOpen.value = true
        void router.replace({ query: { ...route.query, expand: undefined } })
      }
    })
  },
  { immediate: true },
)
onMounted(() => {
  if (route.params.code)
    api<Picture>(`/picture/share/get?code=${route.params.code}`, undefined, 'GET')
      .then((p) => {
        picture.value = p
      })
      .catch((e) => message.error((e as Error).message))
})
onBeforeUnmount(disconnect)
</script>
<template>
  <a-spin :spinning="busy"
    ><template v-if="picture">
      <div class="detail-top">
        <a-button type="text" @click="router.back()">← 返回图库</a-button
        ><a-space wrap
          ><a-button v-if="spaceType === 1 && canEdit" @click="connect">{{
            connected ? '退出协作' : '开启实时协作'
          }}</a-button
          ><a-button v-if="connected" :disabled="busy" @click="requestControl">
            {{ lock ? '交出编辑权' : '接手编辑' }}
          </a-button
          ><a-button @click="download">下载原图</a-button
          ><a-button v-if="mayTransform" @click="editing = true">编辑信息</a-button>
          <RouterLink
            v-if="mayTransform"
            :to="{ path: '/upload', query: { id: String(picture.id) } }"
            ><a-button>替换图片</a-button></RouterLink
          ><a-button v-if="mayTransform" @click="aiOpen = true">AI 编辑</a-button
          ><a-button v-if="mayTransform" @click="outpaintOpen = true">AI 扩图</a-button
          ><a-button v-if="canEdit" @click="share">分享</a-button
          ><a-button v-if="mayTransform" danger @click="remove">删除</a-button></a-space
        >
      </div>
      <a-alert v-if="note" :message="note" :type="lock ? 'info' : 'warning'" show-icon />
      <div class="detail-layout">
        <div class="detail-preview">
          <img
            :src="media(picture, false, (route.query.code as string) || undefined)"
            :alt="picture.name"
            :style="{ transform: `rotate(${rotation}deg) scaleX(${flip ? -1 : 1}) scale(${zoom})` }"
          />
          <div v-if="mayTransform" class="edit-tools" style="flex-wrap: wrap; max-width: 96%">
            <ExactColor :key="String(picture.id)" :picture="picture" @saved="cropped" />
              <a-button @click="cropOpen = true">裁剪</a-button>
            <a-button @click="transform(-90)">左转</a-button>
            <a-button @click="transform(90)">右转</a-button>
            <a-button @click="transform(0, 0, true)">{{ flip ? '恢复翻转' : '水平翻转' }}</a-button>
            <a-button :disabled="zoom <= 0.25" @click="transform(0, -0.25)">缩小</a-button>
            <a-tag>{{ zoom * 100 }}%</a-tag>
            <a-button :disabled="zoom >= 3" @click="transform(0, 0.25)">放大</a-button>
            <a-button
              v-if="rotation || flip || zoom !== 1"
              type="primary"
              :loading="busy"
              @click="saveTransform"
              >保存变换</a-button
            >
          </div>
        </div>
        <aside class="detail-info">
          <span class="eyebrow">PICTURE / {{ picture.picFormat.toUpperCase() }}</span>
          <h1>{{ picture.name }}</h1>
          <p class="muted">{{ picture.introduction || '一张值得收藏的作品。' }}</p>
          <a-tag
            :color="
              picture.reviewStatus === 1 ? 'green' : picture.reviewStatus === 2 ? 'red' : 'gold'
            "
            >{{ status[picture.reviewStatus] }}</a-tag
          ><a-descriptions :column="1" class="metadata"
            ><a-descriptions-item label="创作者">{{
              picture.user?.userName || '创作者'
            }}</a-descriptions-item
            ><a-descriptions-item label="尺寸"
              >{{ picture.picWidth }} × {{ picture.picHeight }}</a-descriptions-item
            ><a-descriptions-item v-if="picture.picHeight" label="宽高比">{{ (picture.picWidth / picture.picHeight).toFixed(2) }} : 1</a-descriptions-item
            ><a-descriptions-item v-if="picture.picColor" label="主色调">
              <a-space wrap>
                <span :style="{ display: 'inline-block', width: '18px', height: '18px', border: '1px solid #ddd', borderRadius: '5px', verticalAlign: 'middle', backgroundColor: picture.picColor }"></span>
                {{ picture.picColor }}
                <RouterLink v-if="!picture.spaceId || spaceRole" :to="{ path: picture.spaceId ? '/space/' + picture.spaceId : '/', query: { color: picture.picColor } }">找同色图片</RouterLink>
              </a-space>
            </a-descriptions-item
            ><a-descriptions-item label="文件大小">{{ size(picture.picSize) }}</a-descriptions-item
            ><a-descriptions-item label="分类">{{
              picture.category || '未分类'
            }}</a-descriptions-item
            ><a-descriptions-item label="浏览 / 下载"
              >{{ picture.viewCount || 0 }} / {{ picture.downloadCount || 0 }}</a-descriptions-item
            ><a-descriptions-item label="标签"
              ><a-tag v-for="t in picture.tags" :key="t">{{ t }}</a-tag></a-descriptions-item
            ></a-descriptions
          ><RouterLink v-if="picture.spaceId" :to="`/space/${picture.spaceId}`"
            ><a-button block>打开所在空间</a-button></RouterLink
          ><a-button block class="similar-link" @click="router.push(`/similar/${picture.id}`)"
            >找相似图片</a-button
          >
        </aside>
      </div>
      <a-modal v-model:open="editing" title="编辑图片信息" @ok="save"
        ><a-form layout="vertical"
          ><a-form-item label="名称"
            ><a-input v-model:value="form.name" :maxlength="128" /></a-form-item
          ><a-form-item label="简介"
            ><a-textarea v-model:value="form.introduction" :maxlength="800" /></a-form-item
          ><PictureTaxonomy v-model:category="form.category" v-model:tags="form.tags" /></a-form
      ></a-modal>
      <a-modal v-model:open="sharing" title="分享图片"
        ><p>链接 7 天内有效。可随时撤销。</p>
        <a-qrcode v-if="shareUrl" :value="shareUrl" style="margin: 16px auto" /><a-input
          :value="shareUrl"
          readonly
        /><template #footer
          ><a-button danger @click="revoke">撤销链接</a-button
          ><a-button type="primary" @click="copy">复制链接</a-button></template
        ></a-modal
      >
      <a-modal v-model:open="aiOpen" title="AI 图片编辑" :confirm-loading="busy" @ok="aiEdit"
        ><p class="muted">描述你希望如何改变这张图片。编辑结果会替换当前图片。</p>
        <a-textarea
          v-model:value="aiPrompt"
          :maxlength="500"
          :rows="5"
          placeholder="例如：将天空变成金色日落，保持画面构图不变"
        />
        <p class="muted">
          图片和描述会发送给模型服务。编辑成功将替换原图。百炼要求原图宽高均为 512 至 4096 像素。
        </p></a-modal
      >
      <a-modal
        v-model:open="outpaintOpen"
        title="AI 扩图"
        :ok-text="preview ? '应用结果' : '开始扩图'"
        cancel-text="取消"
        :confirm-loading="busy"
        @ok="outpaint"
      >
        <div v-if="preview">
          <a-row :gutter="12">
            <a-col :span="12"
              >原图<img :src="media(picture)" style="width: 100%" alt="原图"
            /></a-col>
            <a-col :span="12"
              >扩图预览<img :src="preview" style="width: 100%" alt="生成结果"
            /></a-col>
          </a-row>
          <a-button :disabled="busy" @click="clearPreview">重新设置</a-button>
        </div>
        <a-form v-else layout="vertical">
          <p>生成预览会将图片发送给模型服务，可能计费。点击“应用结果”后才会替换原图。百炼要求原图宽高均为 512 至 4096 像素。</p>
          <a-form-item label="画布倍数">
            <a-select
              v-model:value="outpaintScale"
              :options="[
                { label: '1.25 倍', value: 1.25 },
                { label: '1.5 倍', value: 1.5 },
                { label: '2 倍', value: 2 },
              ]"
            />
          </a-form-item>
          <a-form-item label="补充描述（可选）">
            <a-textarea
              v-model:value="outpaintPrompt"
              :maxlength="500"
              :rows="3"
              placeholder="例如：向画面四周延伸同样的风景"
            />
          </a-form-item>
        </a-form>
        <p class="muted">图片与描述会发送到配置的模型服务。确认应用后才会替换原图。</p>
      </a-modal>
      <ImageCropper v-model:open="cropOpen" :picture="picture" @saved="cropped" /> </template
    ><a-empty v-else description="找不到这张图片"
  /></a-spin>
</template>

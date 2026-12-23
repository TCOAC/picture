<script setup lang="ts">
import { ref, watch } from 'vue'
import { message } from 'ant-design-vue'
import { api, media, type Picture } from '@/api/gallery'
import { recolor } from './recolor'

const props = defineProps<{ picture: Picture }>()
const emit = defineEmits<{ saved: [picture: Picture] }>()
const open = ref(false), busy = ref(false), canvas = ref<HTMLCanvasElement>()
const color = ref('#0055ff'), tolerance = ref(0), connected = ref(true), count = ref(0)
let original: ImageData | undefined
let offset = -1
let url = ''

watch(canvas, el => {
  if (el) void load()
  else original = undefined
})
async function load() {
  busy.value = true
  url = props.picture.url
  offset = -1
  count.value = 0
  try {
    const img = new Image()
    img.crossOrigin = 'use-credentials'
    img.src = media(props.picture)
    await img.decode()
    const el = canvas.value!
    el.width = img.naturalWidth
    el.height = img.naturalHeight
    const ctx = el.getContext('2d')!
    ctx.drawImage(img, 0, 0)
    original = ctx.getImageData(0, 0, el.width, el.height)
  } catch {
    message.error('读取原图失败')
    open.value = false
  } finally {
    busy.value = false
  }
}
function pick(event: MouseEvent) {
  if (!original || busy.value) return
  const rect = canvas.value!.getBoundingClientRect()
  const x = Math.floor((event.clientX - rect.left) * original.width / rect.width)
  const y = Math.floor((event.clientY - rect.top) * original.height / rect.height)
  offset = 4 * (y * original.width + x)
  preview()
}
function preview() {
  if (!original || offset < 0 || !canvas.value) return
  const { output, count: matched } = recolor(original.data, offset, color.value,
    tolerance.value, connected.value, original.width)
  count.value = matched
  const ctx = canvas.value.getContext('2d')!
  const frame = ctx.createImageData(original.width, original.height)
  frame.data.set(output)
  ctx.putImageData(frame, 0, 0)
}
watch([color, tolerance, connected], preview)
async function save() {
  if (!count.value || busy.value) return
  busy.value = true
  try {
    const blob = await new Promise<Blob | null>(resolve => canvas.value!.toBlob(resolve, 'image/png'))
    if (!blob || blob.size > 2097152) throw new Error('无损结果超过 2 MB，请先缩小原图')
    const pic = await api<Picture>('/picture/get/vo', { id: props.picture.id }, 'GET')
    if (pic.url !== url) throw new Error('原图已更新，请关闭窗口后重新打开')
    const form = new FormData()
    form.append('file', blob, 'color.png')
    form.append('id', String(pic.id))
    form.append('name', pic.name)
    form.append('introduction', pic.introduction || '')
    form.append('category', pic.category || '')
    form.append('tags', JSON.stringify(pic.tags || []))
    emit('saved', await api<Picture>('/picture/upload', form))
    open.value = false
    message.success('已保存改色结果')
  } catch (e) {
    message.error((e as Error).message)
  } finally { busy.value = false }
}
</script>

<template>
  <a-button @click="open = true">精确改色</a-button>
  <a-modal v-model:open="open" title="精确改色" ok-text="应用并替换原图" :width="680"
    :destroy-on-close="true" :confirm-loading="busy" :ok-button-props="{ disabled: !count }"
    :closable="!busy" :mask-closable="false" :keyboard="!busy" :cancel-button-props="{ disabled: busy }"
    @ok="save">
    <p>点击图片选择原色。容差为 0 时只替换完全相同的颜色，调大可覆盖相近色。预览在本机完成。</p>
    <canvas ref="canvas" style="display:block;max-width:100%;max-height:45vh;margin:auto;cursor:crosshair" @click="pick" />
    <a-space wrap>
      <label>目标颜色 <input v-model="color" type="color" /></label>
      <a-checkbox v-model:checked="connected">只改相连区域</a-checkbox>
      <span>匹配 {{ count }} 个像素</span>
    </a-space>
    <a-form-item :label="'容差 ' + tolerance">
      <a-slider v-model:value="tolerance" :min="0" :max="100" :disabled="busy" />
    </a-form-item>
  </a-modal>
</template>

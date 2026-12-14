<script setup lang="ts">
/**
 * 图片裁剪弹窗，由图片详情页以 v-model:open 打开。
 * 在预览图上用 Pointer 事件框选保留区域，再用 Canvas 按比例裁切并重新上传；
 * 保存时调用 POST /api/picture/upload（multipart，携带原图 id、名称、分类与标签），
 * 成功后通过 saved 事件把新图片交还详情页并关闭弹窗。
 */
import { computed, ref } from 'vue'
import { message } from 'ant-design-vue'
import { api, media, type Picture } from '@/api/gallery'

// 裁剪框：用相对图片宽高的比例（0–1）表示，与预览尺寸无关
interface Selection {
  x: number
  y: number
  width: number
  height: number
}

const props = defineProps<{ open: boolean; picture: Picture }>()
const emit = defineEmits<{
  'update:open': [value: boolean]
  saved: [picture: Picture]
}>()

// 选区、拖动起点、保存中状态；imageUrl 为原图的 /api/media 访问地址
const selection = ref<Selection>({ x: 0.1, y: 0.1, width: 0.8, height: 0.8 })
const start = ref<{ x: number; y: number }>()
const saving = ref(false)
const imageUrl = computed(() => media(props.picture))

/** 把指针位置换算成图片内 0–1 的相对坐标，并夹取到图片边界内。 */
function point(event: PointerEvent) {
  const rect = (event.currentTarget as HTMLElement).getBoundingClientRect()
  return {
    x: Math.max(0, Math.min(1, (event.clientX - rect.left) / rect.width)),
    y: Math.max(0, Math.min(1, (event.clientY - rect.top) / rect.height)),
  }
}

/** 按下开始框选：记录起点、捕获指针（移出图片后仍能收到事件），并清空旧选区。 */
function begin(event: PointerEvent) {
  start.value = point(event)
  ;(event.currentTarget as HTMLElement).setPointerCapture(event.pointerId)
  selection.value = { ...start.value, width: 0, height: 0 }
}

/** 拖动中实时更新选区：取起止点的左上角坐标与绝对宽高。 */
function move(event: PointerEvent) {
  if (!start.value) return
  const end = point(event)
  selection.value = {
    x: Math.min(start.value.x, end.x),
    y: Math.min(start.value.y, end.y),
    width: Math.abs(end.x - start.value.x),
    height: Math.abs(end.y - start.value.y),
  }
}

/** 松开或取消指针时结束框选。 */
function finish(event: PointerEvent) {
  move(event)
  start.value = undefined
}

/**
 * 校验选区后按比例裁切原图，转成 JPEG 重新上传到 /api/picture/upload。
 * 结果超过 2 MB 或浏览器不支持 Canvas 时提示错误，成功后触发 saved 并关闭弹窗。
 */
async function save() {
  if (selection.value.width < 0.02 || selection.value.height < 0.02) {
    message.error('请拖选一个裁剪区域')
    return
  }
  saving.value = true
  try {
    const image = new Image()
    image.src = imageUrl.value
    await image.decode()

    const canvas = document.createElement('canvas')
    canvas.width = Math.max(1, Math.round(image.naturalWidth * selection.value.width))
    canvas.height = Math.max(1, Math.round(image.naturalHeight * selection.value.height))
    const context = canvas.getContext('2d')
    if (!context) throw new Error('浏览器不支持图片裁剪')
    context.fillStyle = '#fff'
    context.fillRect(0, 0, canvas.width, canvas.height)
    context.drawImage(
      image,
      image.naturalWidth * selection.value.x,
      image.naturalHeight * selection.value.y,
      image.naturalWidth * selection.value.width,
      image.naturalHeight * selection.value.height,
      0,
      0,
      canvas.width,
      canvas.height,
    )

    const blob = await new Promise<Blob>((resolve, reject) => {
      canvas.toBlob((result) => result ? resolve(result) : reject(new Error('图片编码失败')), 'image/jpeg', 0.88)
    })
    if (blob.size > 2 * 1024 * 1024) throw new Error('裁剪结果超过 2 MB，请选择更小的区域')

    const body = new FormData()
    body.append('file', blob, `${props.picture.name}.jpg`)
    body.append('id', String(props.picture.id))
    body.append('name', props.picture.name)
    body.append('introduction', props.picture.introduction || '')
    body.append('category', props.picture.category || '')
    body.append('tags', JSON.stringify(props.picture.tags))
    const updated = await api<Picture>('/picture/upload', body)
    emit('saved', updated)
    emit('update:open', false)
    message.success('裁剪结果已保存')
  } catch (cause) {
    message.error((cause as Error).message)
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <a-modal
    :open="open"
    title="裁剪图片"
    width="840px"
    ok-text="保存裁剪"
    :confirm-loading="saving"
    @ok="save"
    @cancel="emit('update:open', false)"
  >
    <p class="muted">在图片上拖动鼠标或手指选择保留区域。</p>
    <div
      class="crop-surface"
      @pointerdown="begin"
      @pointermove="move"
      @pointerup="finish"
      @pointercancel="finish"
    >
      <img :src="imageUrl" :alt="picture.name" draggable="false" />
      <div
        class="crop-selection"
        :style="{
          left: `${selection.x * 100}%`,
          top: `${selection.y * 100}%`,
          width: `${selection.width * 100}%`,
          height: `${selection.height * 100}%`,
        }"
      />
    </div>
  </a-modal>
</template>

<style scoped>
.crop-surface { position: relative; width: 100%; overflow: hidden; cursor: crosshair; touch-action: none; user-select: none; }
.crop-surface img { display: block; width: 100%; height: auto; }
.crop-selection { position: absolute; border: 2px solid #fff; box-shadow: 0 0 0 9999px #17172c70, 0 0 0 1px #5553a0; pointer-events: none; }
</style>

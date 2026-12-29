<script setup lang="ts">
import { computed, ref, reactive, watch, onMounted } from 'vue'
import type { Dayjs } from 'dayjs'
import { useRoute, useRouter } from 'vue-router'
import { useLoginUserStore } from '@/store/loginUser'
import { message } from 'ant-design-vue'
import {
  api,
  media,
  size,
  status,
  searchByColor,
  type Picture,
  type Page,
  type Id,
  type Space,
} from '@/api/gallery'

import SamplePreview from '@/components/SamplePreview.vue'
import { samples, sampleUrl, type Sample } from '@/samples'
const route = useRoute()
const router = useRouter()
const selectedSample = ref<Sample>()
const visibleSamples = ref<Sample[]>([])
const categories = computed(() =>
  Array.from(new Set([...samples.map((s) => s.category), ...categoryOptions.value]))
    .filter(Boolean)
    .slice(0, 10),
)
function chooseCategory(category: string) {
  query.category = category
  applyFilters()
}
function filterSamples() {
  if (
    mode.value !== 'public' ||
    query.current !== 1 ||
    query.userId ||
    query.id ||
    query.introduction ||
    editRange.value ||
    query.minWidth ||
    query.minHeight ||
    query.picWidth ||
    query.picHeight ||
    query.picScale
  )
    return []
  const term = (query.searchText || '').trim().toLowerCase()
  return samples.filter(
    (item) =>
      (!query.category || query.category === item.category) &&
      (!query.picFormat || item.file.endsWith('.' + query.picFormat)) &&
      (!query.name || item.name.includes(query.name)) &&
      (!query.tag || item.tags.includes(query.tag)) &&
      (query.tags || []).every((tag) => item.tags.includes(tag)) &&
      [item.name, item.category, ...item.tags].join(' ').toLowerCase().includes(term),
  )
}
function closePreview() {
  selectedSample.value = undefined
  if (route.query.sample) {
    const { sample, variant, ...query } = route.query
    void router.replace({ path: route.path, query })
  }
}
const loginUserStore = useLoginUserStore()
const pictures = ref<Picture[]>([]),
  loading = ref(false),
  error = ref(''),
  total = ref(0),
  selected = ref<Id[]>([])
const editRange = ref<[Dayjs, Dayjs]>()
const advanced = ref(false)
const defaults = () => ({
  tags: [] as string[],
  name: '',
  introduction: '',
  userId: '',
  id: '',
  picWidth: undefined as number | undefined,
  picHeight: undefined as number | undefined,
  picScale: undefined as number | undefined,
  searchText: '',
  category: '',
  tag: '',
  current: 1,
  pageSize: 24,
  reviewStatus: undefined as number | undefined,
  minWidth: undefined as number | undefined,
  minHeight: undefined as number | undefined,
  picFormat: undefined as string | undefined,
  sortField: 'createTime',
  sortOrder: 'descend',
})
const query = reactive(defaults())
function applyFilters() {
  query.current = 1
  void load()
}

function resetFilters() {
  Object.assign(query, defaults())
  editRange.value = undefined
  void load()
}
const space = ref<Space>(),
  role = ref(''),
  color = ref('#6d76dc'),
  searchNote = ref(''),
  batchOpen = ref(false),
  batchCategory = ref(''),
  batchTags = ref(''),
  batchNameRule = ref('')
const categoryOptions = ref<string[]>([])
const tagOptions = ref<string[]>([])
const quickTags = computed(() => [...new Set([
  ...samples.slice(0, 5).map(s => s.tags[0]),
  ...tagOptions.value,
  ...samples.flatMap(s => s.tags),
])].filter((tag): tag is string => !!tag).slice(0, 10))
function toggleTag(tag: string) {
  query.tags = query.tags.includes(tag) ? query.tags.filter(t => t !== tag) : [...query.tags, tag]
  applyFilters()
}
function usage(used: string, max: string) {
  return Number(max) > 0 ? Math.min(100, Math.round(Number(used) / Number(max) * 1000) / 10) : 0
}
const mode = computed(() =>
  route.path.startsWith('/space/')
    ? 'space'
    : route.path.startsWith('/admin/')
      ? 'admin'
      : route.path === '/my'
        ? 'my'
        : 'public',
)
const canEdit = computed(
  () =>
    mode.value === 'my' ||
    mode.value === 'admin' ||
    (mode.value === 'space' && ['admin', 'editor'].includes(role.value)),
)
const title = computed(() =>
  mode.value === 'space'
    ? space.value?.spaceName || '空间图库'
    : mode.value === 'admin'
      ? '图片审核'
      : mode.value === 'my'
        ? '我的作品'
        : '让好图片，找到它的位置。',
)
let requestId = 0
async function load() {
  const currentRequest = ++requestId
  loading.value = true
  error.value = ''
  searchNote.value = ''
  selected.value = []
  try {
    if (mode.value === 'space') {
      const info = await api<{ space: Space; role: string }>(
        '/space/get/vo',
        { id: route.params.id },
        'GET',
      )
      if (currentRequest !== requestId) return
      space.value = info.space
      role.value = info.role
    }
    const path =
      mode.value === 'public'
        ? '/picture/list/page/vo'
        : mode.value === 'space'
          ? '/picture/space/list/page/vo'
          : `/picture/${mode.value === 'admin' ? 'admin' : mode.value}/list/page/vo`
    const matching = filterSamples()
    const page = await api<Page<Picture>>(path, {
      ...query,
      startEditTime: editRange.value?.[0]?.valueOf(),
      endEditTime: editRange.value?.[1]?.valueOf(),
      userId: query.userId.trim() || undefined,
      id: query.id.trim() || undefined,
      spaceId: mode.value === 'space' ? route.params.id : undefined,
    })
    if (currentRequest !== requestId) return
    visibleSamples.value = matching
    pictures.value = page.records
    total.value = Number(page.total)
  } catch (e) {
    if (currentRequest !== requestId) return
    error.value = (e as Error).message
  } finally {
    if (currentRequest === requestId) loading.value = false
  }
}
async function colorSearch() {
  const currentRequest = ++requestId
  error.value = ''
  loading.value = true
  try {
    const matches = await searchByColor(
      color.value,
      mode.value === 'space' ? String(route.params.id) : undefined,
    )
    if (currentRequest !== requestId) return
    visibleSamples.value = []
    pictures.value = matches
    total.value = pictures.value.length
    searchNote.value = '按颜色接近程度排序'
    selected.value = []
  } catch (e) {
    if (currentRequest === requestId) message.error((e as Error).message)
  } finally {
    if (currentRequest === requestId) loading.value = false
  }
}
async function review(p: Picture, reviewStatus: number) {
  const reviewMessage =
    reviewStatus === 2 ? window.prompt('驳回原因', '请补充图片信息') : '审核通过'
  if (reviewMessage === null) return
  try {
    await api('/picture/review', { id: p.id, reviewStatus, reviewMessage })
    message.success('已更新审核结果')
    await load()
  } catch (e) {
    message.error((e as Error).message)
  }
}
function toggle(id: Id, checked: boolean) {
  selected.value = checked ? [...selected.value, id] : selected.value.filter((x) => x !== id)
}
function openBatch() {
  batchCategory.value = batchTags.value = batchNameRule.value = ''
  batchOpen.value = true
}
async function batchSave() {
  const tags = batchTags.value
    .split(/[,，]/)
    .map((x) => x.trim())
    .filter(Boolean)
  if (!batchCategory.value.trim() && !tags.length && !batchNameRule.value.trim()) {
    message.warning('请填写分类、标签或名称规则')
    return
  }
  try {
    await api('/picture/batch/edit', {
      ids: selected.value,
      spaceId: mode.value === 'space' ? route.params.id : undefined,
      category: batchCategory.value.trim() || undefined,
      tags: tags.length ? tags : undefined,
      nameRule: batchNameRule.value.trim() || undefined,
    })
    batchOpen.value = false
    message.success('批量编辑成功')
    await load()
  } catch (e) {
    message.error((e as Error).message)
  }
}
onMounted(async () => {
  try {
    const suggestions = await api<{ categoryList: string[]; tagList: string[] }>(
      '/picture/tag_category',
      undefined,
      'GET',
    )
    categoryOptions.value = suggestions.categoryList ?? []
    tagOptions.value = suggestions.tagList ?? []
  } catch {
    // Free-text filtering remains available if suggestions cannot load.
  }
})
watch(
  () => route.fullPath,
  () => {
    selectedSample.value =
      mode.value === 'public' ? samples.find((x) => x.file === route.query.sample) : undefined
    visibleSamples.value = []
    space.value = undefined
    role.value = ''
    pictures.value = []
    total.value = 0
    batchOpen.value = false
    const shade = String(route.query.color || '')
    if ((mode.value === 'space' || mode.value === 'public') && /^#[\da-f]{6}$/i.test(shade)) {
      Object.assign(query, defaults())
      editRange.value = undefined
      color.value = shade
      const path = route.fullPath
      void load().then(() => {
        if (path === route.fullPath && !error.value && !loading.value) void colorSearch()
      })
    } else resetFilters()
  },
  { immediate: true },
)
</script>

<template>
  <section class="gallery-hero" :class="{ compact: mode !== 'public' }">
    <div>
      <span class="eyebrow"
        >CLOUD GALLERY / {{ mode === 'public' ? 'EXPLORE' : mode.toUpperCase() }}</span
      >
      <h1>{{ title }}</h1>
      <p>
        {{
          mode === 'public'
            ? '收藏灵感、管理素材，与团队一起创造。'
            : mode === 'space'
              ? `已用 ${size(space?.totalSize || 0)} / ${size(space?.maxSize || 0)} · ${space?.totalCount} / ${space?.maxCount} 张 · ${role}`
              : '从上传到分享，让每一份创作井然有序。'
        }}
      </p>
    </div>
    <div class="hero-actions">
      <RouterLink v-if="mode === 'public' && loginUserStore.loginUser.userRole === 'admin'" to="/upload?batch=1">
        <a-button size="large">批量采集</a-button>
      </RouterLink>
      <RouterLink v-if="space?.spaceType === 1" :to="{ path: '/space', query: { members: String(space.id) } }">
        <a-button>团队成员</a-button>
      </RouterLink>
      <RouterLink v-if="mode === 'public'" to="/space"
        ><a-button ghost size="large">我的空间</a-button></RouterLink
      >
      <RouterLink v-if="mode === 'space'" :to="`/analysis?spaceId=${route.params.id}`"
        ><a-button>空间分析</a-button></RouterLink
      ><RouterLink
        v-if="mode === 'public' || (loginUserStore.loginUser.id && (mode !== 'space' || canEdit))"
        :to="{
          path: '/upload',
          query: { spaceId: mode === 'space' ? String(route.params.id) : undefined },
        }"
        ><a-button type="primary" size="large">＋ 上传图片</a-button></RouterLink
      >
    </div>
  </section>
  <section v-if="mode === 'space' && space" class="space-usage panel">
    <div>存储容量 · {{ size(space.totalSize) }} / {{ size(space.maxSize) }}
      <a-progress :percent="usage(space.totalSize, space.maxSize)" />
    </div>
    <div>图片数量 · {{ space.totalCount }} / {{ space.maxCount }} 张
      <a-progress :percent="usage(space.totalCount, space.maxCount)" />
    </div>
  </section>
  <div class="filter-panel">
    <a-input-search
      v-model:value="query.searchText"
      placeholder="搜索名称或简介，发现更多灵感"
      enter-button="搜索"
      size="large"
      @search="applyFilters"
    />
    <div class="category-row" v-if="mode === 'public'">
      <button
        v-for="category in ['', ...categories]"
        :key="category"
        :aria-pressed="(query.category || '') === category"
        @click="chooseCategory(category)"
      >
        {{ category || '全部' }}
      </button>
      <a-button @click="advanced = !advanced">{{ advanced ? '收起筛选' : '高级筛选' }}</a-button>
      <a-button @click="resetFilters" type="text">重置</a-button>
    </div>
    <div v-if="mode === 'public' && quickTags.length" class="quick-tags">
      <span>标签</span>
      <button v-for="tag in quickTags" :key="tag" :aria-pressed="query.tags.includes(tag)" @click="toggleTag(tag)"># {{ tag }}</button>
      <a-button v-if="query.tags.length" size="small" type="link" @click="query.tags = []; applyFilters()">清除标签</a-button>
    </div>
    <div class="filter-row" v-if="mode !== 'public' || advanced">
      <a-auto-complete
        v-model:value="query.category"
        placeholder="分类"
        aria-label="分类"
        allow-clear
        :options="categoryOptions.map((value) => ({ value }))"
      /><a-auto-complete
        v-model:value="query.tag"
        placeholder="标签"
        aria-label="标签"
        allow-clear
        :options="tagOptions.map((value) => ({ value }))"
      />
      <a-select
        v-model:value="query.picFormat"
        placeholder="所有格式"
        allow-clear
        :options="['jpg', 'png', 'webp'].map((x) => ({ label: x.toUpperCase(), value: x }))"
      />
      <a-input-number
        v-model:value="query.minWidth"
        :min="1"
        placeholder="最小宽度"
        aria-label="最小宽度"
      /><a-input-number
        v-model:value="query.minHeight"
        :min="1"
        placeholder="最小高度"
        aria-label="最小高度"
      />
      <a-select
        v-if="mode === 'my' || mode === 'admin'"
        v-model:value="query.reviewStatus"
        placeholder="全部状态"
        allow-clear
        :options="status.map((x, i) => ({ label: x, value: i }))"
      />
      <a-select
        v-model:value="query.sortField"
        :options="[
          { label: '最近上传', value: 'createTime' },
          { label: '最近编辑', value: 'editTime' },
          { label: '文件大小', value: 'picSize' },
        ]"
      />
      <a-button v-if="mode !== 'public'" @click="advanced = !advanced">{{
        advanced ? '收起筛选' : '高级筛选'
      }}</a-button>
      <a-button v-if="mode !== 'public'" @click="resetFilters">重置</a-button>
      <a-button type="primary" @click="applyFilters">应用筛选</a-button>
      <label v-if="mode === 'public' || mode === 'space'" class="color-filter"
        ><input v-model="color" type="color" aria-label="检索颜色" /><a-button
          type="text"
          @click="colorSearch"
          >按颜色找图</a-button
        ></label
      >
    </div>
  </div>
  <section v-if="advanced" class="panel advanced-fields" @keyup.enter="applyFilters">
    <a-input v-model:value="query.name" allow-clear placeholder="图片名称" />
    <a-input v-model:value="query.introduction" allow-clear placeholder="简介" />
    <a-input v-model:value="query.id" allow-clear placeholder="图片 ID" />
    <a-input v-model:value="query.userId" allow-clear placeholder="上传者 ID" />
    <a-input-number
      v-model:value="query.picWidth"
      :min="1"
      :precision="0"
      placeholder="精确宽度 (px)"
    />
    <a-input-number
      v-model:value="query.picHeight"
      :min="1"
      :precision="0"
      placeholder="精确高度 (px)"
    />
    <a-input-number v-model:value="query.picScale" :min="0.001" placeholder="宽高比" />
    <a-select
      v-model:value="query.tags"
      mode="tags"
      allow-clear
      placeholder="同时包含这些标签"
      :options="tagOptions.map((value) => ({ value }))"
    />
    <a-range-picker
      v-model:value="editRange"
      show-time
      :placeholder="['编辑开始时间', '编辑结束时间']"
    />
  </section>
  <div class="section-title">
    <h2>
      {{ mode === 'public' ? '精选图库' : '图片列表' }}
      <small v-if="total || !visibleSamples.length">{{ total }} 张</small>
      <small v-else>本地示例 · {{ visibleSamples.length }} 张</small>
    </h2>
    <a-button v-if="canEdit" :disabled="selected.length === 0" @click="openBatch"
      >批量编辑 ({{ selected.length }})</a-button
    >
  </div>
  <p v-if="searchNote" class="muted">{{ searchNote }} · {{ color }} <a @click="route.query.color ? router.replace({ path: route.path }) : load()">恢复列表</a></p>
  <a-alert v-if="error" type="error" :message="error" show-icon
    ><template #action><a-button @click="load">重试</a-button></template></a-alert
  >
  <a-spin :spinning="loading"
    ><div v-if="pictures.length" class="picture-grid">
      <article v-for="p in pictures" :key="p.id" class="picture-card">
        <div class="card-image">
          <RouterLink :to="`/picture/${p.id}`"
            ><img :src="media(p, true)" :alt="p.name" loading="lazy" /></RouterLink
          ><a-checkbox
            v-if="canEdit"
            class="select-picture"
            :checked="selected.includes(p.id)"
            :aria-label="`选择 ${p.name}`"
            @change="toggle(p.id, ($event as any).target.checked)"
          /><span
            v-if="mode !== 'public'"
            class="status-badge"
            :class="`status-${p.reviewStatus}`"
            >{{ status[p.reviewStatus] }}</span
          >
        </div>
        <div class="card-info">
          <RouterLink :to="`/picture/${p.id}`"
            ><h3>{{ p.name }}</h3></RouterLink
          >
          <p>
            {{ p.user?.userName || '创作者' }} <span>{{ p.picWidth }} × {{ p.picHeight }}</span>
          </p>
          <div class="tags">
            <a-tag v-for="tag in p.tags?.slice(0, 3)" :key="tag">{{ tag }}</a-tag
            ><a-tag v-if="p.category" color="blue">{{ p.category }}</a-tag>
          </div>
          <p v-if="p.reviewStatus === 2" class="reject-reason">{{ p.reviewMessage }}</p>
          <a-space v-if="mode === 'admin'"
            ><a-button size="small" @click="review(p, 1)">通过</a-button
            ><a-button size="small" danger @click="review(p, 2)">驳回</a-button></a-space
          >
        </div>
      </article>
    </div>
    <a-empty
      v-else-if="!loading && !error && !visibleSamples.length"
      description="暂无图片，试试调整筛选或上传第一张作品"
  /></a-spin>
  <a-pagination
    v-if="total > query.pageSize && !searchNote"
    v-model:current="query.current"
    :total="total"
    :page-size="query.pageSize"
    :show-size-changer="false"
    class="pagination"
    @change="load()"
  />
  <section v-if="mode === 'public' && visibleSamples.length && !error" class="showcase">
    <div v-if="pictures.length" class="section-title"><h2>本地示例</h2></div>
    <div class="sample-grid">
      <button
        v-for="sample in visibleSamples"
        :key="sample.file"
        class="sample-card"
        @click="selectedSample = sample"
      >
        <img :src="sampleUrl(sample.file)" :alt="sample.name" />
        <span v-if="sample.file === 'original.png'" class="demo-label">AI 改色 · 扩图</span>
        <span class="sample-des"
          ><strong>{{ sample.name }}</strong
          ><span>{{ sample.category }}</span></span
        >
      </button>
    </div>
  </section>
  <SamplePreview
    v-if="selectedSample"
    :sample="selectedSample"
    :initial="String(route.query.variant || '')"
    @close="closePreview"
  />
  <a-modal v-model:open="batchOpen" title="批量编辑图片" @ok="batchSave"
    ><a-form layout="vertical"
      ><a-form-item label="分类"
        ><a-input v-model:value="batchCategory" :maxlength="64" /></a-form-item
      ><a-form-item label="标签（逗号分隔）"><a-input v-model:value="batchTags" /></a-form-item
      ><a-form-item label="名称规则"
        ><a-input
          v-model:value="batchNameRule"
          placeholder="图片{序号}"
          :maxlength="120" /></a-form-item></a-form
  ></a-modal>
</template>

<style scoped>
.gallery-hero:not(.compact) {
  background:
    linear-gradient(95deg, #101637f7, #171347a1 51%, #271e5580),
    url('/gallery-examples/PIA12348.jpg') center 52% / cover;
  min-height: 178px;
  padding: 32px 40px;
  align-items: center;
  margin: 0 0 18px;
  border-radius: 20px;
}
.gallery-hero:not(.compact) h1 {
  font-size: clamp(26px, 3.2vw, 38px);
  margin: 6px 0;
}
.space-usage { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 245px), 1fr)); gap: 24px; margin-bottom: 16px; }
.quick-tags { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin: 12px 0; color: #626883; font-size: 13px; }
.quick-tags button { padding: 4px 9px; border: 0; background: #f4f5fb; color: #565a78; border-radius: 6px; cursor: pointer; }
.quick-tags button:hover, .quick-tags button[aria-pressed=true] { background: #e4e6ff; color: #3436a1; }
.category-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-top: 14px;
}
.category-row button[aria-pressed] {
  font: inherit;
  padding: 6px 16px;
  cursor: pointer;
  border: none;
  border-radius: 30px;
  background: #f4f5fa;
  color: #494b69;
}
.category-row button[aria-pressed='true'] {
  background: #504ec0;
  color: white;
}
.category-row button[aria-pressed]:hover {
  box-shadow: 0 0 0 1px #797be3;
}
.category-row button[aria-pressed] + .ant-btn {
  margin-left: auto;
}
.filter-panel {
  padding: 16px;
}
.sample-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 18px;
}
.sample-card {
  position: relative;
  display: block;
  padding: 0;
  border: 1px solid #eaebf4;
  border-radius: 16px;
  overflow: hidden;
  background: white;
  color: #1c2540;
  cursor: pointer;
  box-shadow: 0 6px 20px #20284509;
  transition: transform 0.2s;
}
.sample-card:hover {
  transform: translateY(-4px);
  box-shadow: 0 10px 22px #20284519;
}
.sample-card img {
  width: 100%;
  aspect-ratio: 1.53;
  object-fit: cover;
  display: block;
}
.demo-label {
  position: absolute;
  top: 12px;
  left: 12px;
  font-size: 12px;
  letter-spacing: 0.5px;
  background: #141635bd;
  color: #fff;
  padding: 5px 10px;
  border-radius: 16px;
}
.sample-des {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 14px 16px;
  gap: 4px;
  font-size: 16px;
}
.sample-des span {
  color: #6d7586;
  font-size: 13px;
}
@media (max-width: 1000px) {
  .sample-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}
@media (max-width: 760px) {
  .sample-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 12px;
  }
  .sample-des {
    padding: 12px 8px;
    font-size: 14px;
  }
  .category-row {
    gap: 6px;
  }
  .category-row button[aria-pressed] {
    padding: 5px 11px;
  }
  .gallery-hero:not(.compact) {
    padding: 22px 18px;
    align-items: flex-start;
    flex-direction: column;
    gap: 18px;
  }
  .filter-panel {
    padding: 10px;
  }
  .sample-card img {
    aspect-ratio: 1.12;
  }
  .demo-label {
    top: 6px;
    left: 6px;
    font-size: 11px;
    padding: 3px 6px;
  }
}

.advanced-fields {
  display: grid;
  gap: 12px;
  margin-top: 14px;
  grid-template-columns: repeat(auto-fit, minmax(min(190px, 100%), 1fr));
}
.advanced-fields > * {
  width: 100%;
  min-width: 0;
}
.advanced-fields .ant-picker {
  grid-column: 1 / -1;
  max-width: 430px;
}
</style>

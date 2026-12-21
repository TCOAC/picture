<script setup lang="ts">
import { ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { api, size, type Space } from '@/api/gallery'

interface Metric {
  label: string | null
  count: number | string
  size?: number | string
}

interface Analysis {
  space?: Space
  summary: {
    pictureCount: number | string
    totalSize: number | string
    views: number | string
    downloads: number | string
  }
  categories: Metric[]
  formats: Metric[]
  tags: Metric[]
  sizes: Metric[]
  daily: Metric[]
  contributors: Metric[]
  analyzedPictures: number
  spaceRank?: Space[]
}

const route = useRoute()
function percent(value: number | string, total: number | string) {
  return Number(total) ? Math.min(100, Math.round((Number(value) * 1000) / Number(total)) / 10) : 0
}
const analysis = ref<Analysis>()
const error = ref('')
const loading = ref(false)
const dimension = ref('day')
const userId = ref('')
const periods = ref<{ period: string; count: string | number }[]>([])
const trendError = ref('')
let version = 0
let trendVersion = 0
async function trend() {
  const id = ++trendVersion
  const spaceId = route.query.spaceId
  periods.value = []
  trendError.value = ''
  try {
    const rows = await api<typeof periods.value>('/space/analyze/user', {
      ...(spaceId
        ? { spaceId }
        : route.query.scope === 'public'
          ? { queryPublic: true }
          : { queryAll: true }),
      timeDimension: dimension.value,
      userId: userId.value.trim() || undefined,
    })
    if (id === trendVersion) periods.value = rows
  } catch (cause) {
    if (id === trendVersion) trendError.value = (cause as Error).message
  }
}

async function load() {
  const id = ++version
  trendVersion++
  analysis.value = undefined
  userId.value = ''
  loading.value = true
  error.value = ''
  const rawId = route.query.spaceId
  const spaceId = Array.isArray(rawId) ? rawId[0] : rawId
  try {
    const result = await api<Analysis>(
      '/space/analyze',
      spaceId ? { spaceId } : { queryPublic: route.query.scope === 'public' },
      'GET',
    )
    if (id !== version) return
    analysis.value = result
    void trend()
  } catch (cause) {
    if (id !== version) return
    analysis.value = undefined
    error.value = (cause as Error).message
  } finally {
    if (id === version) loading.value = false
  }
}

watch(() => route.fullPath, load, { immediate: true })
</script>

<template>
  <div class="page-heading">
    <h1>
      {{ analysis?.space?.spaceName || (route.query.scope === 'public' ? '公共图库' : '全站') }}分析
    </h1>
    <a-space v-if="!route.query.spaceId">
      <RouterLink to="/admin/analysis">全站</RouterLink>
      <RouterLink to="/admin/analysis?scope=public">公共图库</RouterLink>
    </a-space>
    <p class="muted">查看图片、容量和团队使用情况。</p>
  </div>
  <a-alert v-if="error" type="error" :message="error" show-icon />
  <a-spin :spinning="loading">
    <div v-if="analysis" class="stat-grid">
      <section v-if="analysis.space" class="panel" style="grid-column: 1/-1">
        <h2>配额使用率</h2>
        图片 {{ analysis.space.totalCount }} / {{ analysis.space.maxCount }}
        <a-progress :percent="percent(analysis.space.totalCount, analysis.space.maxCount)" />
        存储 {{ size(analysis.space.totalSize) }} / {{ size(analysis.space.maxSize) }}
        <a-progress :percent="percent(analysis.space.totalSize, analysis.space.maxSize)" />
      </section>
      <article class="stat-card">
        <span>图片总数</span><strong>{{ analysis.summary.pictureCount }}</strong>
      </article>
      <article class="stat-card">
        <span>存储容量</span><strong>{{ size(analysis.summary.totalSize) }}</strong>
      </article>
      <article class="stat-card">
        <span>浏览总量</span><strong>{{ analysis.summary.views }}</strong>
      </article>
      <article class="stat-card">
        <span>下载总量</span><strong>{{ analysis.summary.downloads }}</strong>
      </article>

      <section class="panel">
        <h2>分类</h2>
        <a-list :data-source="analysis.categories">
          <template #renderItem="{ item }">
            <a-list-item
              ><div style="width: 100%">
                {{ item.label || '未分类' }} <a-tag>{{ item.count }} 张</a-tag>
                {{ size(item.size || 0) }}
                <a-progress
                  :percent="percent(item.count, analysis.summary.pictureCount)"
                  size="small"
                /></div
            ></a-list-item>
          </template>
        </a-list>
      </section>
      <section class="panel">
        <h2>标签</h2>
        <a-list :data-source="analysis.tags">
          <template #renderItem="{ item }"
            ><a-list-item
              >{{ item.label }} <a-tag>{{ item.count }} 张</a-tag></a-list-item
            ></template
          >
        </a-list>
      </section>
      <section class="panel">
        <h2>文件格式</h2>
        <a-list :data-source="analysis.formats">
          <template #renderItem="{ item }"
            ><a-list-item
              >{{ item.label?.toUpperCase() || '未知' }}
              <a-tag>{{ item.count }} 张</a-tag></a-list-item
            ></template
          >
        </a-list>
      </section>
      <section class="panel">
        <h2>文件体积</h2>
        <a-list :data-source="analysis.sizes">
          <template #renderItem="{ item }"
            ><a-list-item
              >{{ item.label }} <a-tag>{{ item.count }} 张</a-tag></a-list-item
            ></template
          >
        </a-list>
      </section>
      <section class="panel">
        <h2>上传趋势</h2>
        <a-space wrap>
          <a-radio-group v-model:value="dimension" @change="trend">
            <a-radio-button value="day">日</a-radio-button>
            <a-radio-button value="week">周</a-radio-button>
            <a-radio-button value="month">月</a-radio-button>
          </a-radio-group>
          <a-input-search
            v-model:value="userId"
            placeholder="用户 ID，留空查全部"
            allow-clear
            enter-button="查询"
            @search="trend"
          />
        </a-space>
        <a-alert v-if="trendError" type="error" :message="trendError" />
        <div v-else-if="periods.length" class="trend" aria-label="最近 30 个周期的上传量">
          <a-tooltip
            v-for="row in periods.slice(-30)"
            :key="row.period"
            :title="row.period + ' · ' + row.count + ' 张'"
          >
            <span
              :style="{
                height:
                  percent(row.count, Math.max(...periods.slice(-30).map((p) => Number(p.count)))) +
                  '%',
              }"
            ></span>
          </a-tooltip>
        </div>
        <a-table
          v-if="!trendError"
          size="small"
          row-key="period"
          :pagination="{ pageSize: 6 }"
          :data-source="periods.slice().reverse()"
          :columns="[
            { title: '周期', dataIndex: 'period' },
            { title: '上传张数', dataIndex: 'count' },
          ]"
        />
      </section>
      <section class="panel">
        <h2>上传者</h2>
        <a-list :data-source="analysis.contributors">
          <template #renderItem="{ item }"
            ><a-list-item
              >用户 {{ item.label }} <a-tag>{{ item.count }} 张</a-tag></a-list-item
            ></template
          >
        </a-list>
      </section>
      <section v-if="analysis.spaceRank" class="panel">
        <h2>空间容量排行</h2>
        <a-list :data-source="analysis.spaceRank">
          <template #renderItem="{ item }">
            <a-list-item
              ><RouterLink :to="`/space/${item.id}`">{{ item.spaceName }}</RouterLink>
              <a-tag>{{ size(item.totalSize) }}</a-tag></a-list-item
            >
          </template>
        </a-list>
      </section>
    </div>
  </a-spin>
</template>

<style scoped>
.trend {
  height: 130px;
  display: flex;
  align-items: end;
  gap: 4px;
  margin: 20px 0;
  border-bottom: 1px solid #ddd;
}
.trend span {
  background: #6466df;
  flex: 1;
  max-width: 42px;
  min-height: 2px;
  border-radius: 4px 4px 0 0;
}
</style>

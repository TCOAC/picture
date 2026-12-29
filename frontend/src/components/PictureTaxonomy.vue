<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { api } from '@/api/gallery'
import { samples } from '@/samples'

const category = defineModel<string>('category', { required: true })
const tags = defineModel<string>('tags', { required: true })
const categories = ref([...new Set(samples.map(s => s.category))])
const suggestions = ref([...new Set(samples.flatMap(s => s.tags))])
const selected = computed({
  get: () => tags.value.split(/[,，]/).map(t => t.trim()).filter(Boolean),
  set: (values: string[]) => {
    tags.value = [...new Set(values.map(t => t.trim()).filter(Boolean))].join(',')
  },
})
onMounted(async () => {
  try {
    const data = await api<{ categoryList: string[]; tagList: string[] }>('/picture/tag_category', undefined, 'GET')
    categories.value = [...new Set([...(data.categoryList ?? []), ...categories.value])]
    suggestions.value = [...new Set([...(data.tagList ?? []), ...suggestions.value])]
  } catch {
    // Free text remains available when the suggestions endpoint is offline.
  }
})
</script>

<template>
  <a-form-item label="分类">
    <a-auto-complete v-model:value="category" :options="categories.map(value => ({ value }))"
      placeholder="选择或填写分类" :filter-option="true" allow-clear />
  </a-form-item>
  <a-form-item label="标签">
    <a-select v-model:value="selected" mode="tags" :token-separators="[',', '，']"
      :options="suggestions.map(value => ({ value }))" placeholder="可多选，输入新标签后按回车" allow-clear />
  </a-form-item>
</template>

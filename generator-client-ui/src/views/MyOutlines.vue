<template>
  <MyEntityList
    title="大纲库（卷+情节点）"
    :fetcher="listMyOutlines"
    :columns="[
      { prop: 'title', label: '大纲标题', width: 220, tooltip: true },
      { prop: 'genre', label: '题材', width: 100 },
      { prop: 'totalChapters', label: '总章节', width: 80 },
      { prop: 'status', label: '状态', width: 80 },
    ]"
    :generatable="true"
    @view="onView"
    @generate="onGenerate"
  >
    <template #dialogs>
      <TemplateGenerateDialog
        v-if="genVisible"
        v-model="genVisible"
        kind="outline"
        :target-id="genTargetId"
        @success="onGenSuccess"
      />
    </template>
  </MyEntityList>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import MyEntityList from '@/components/MyEntityList.vue'
import TemplateGenerateDialog from '@/components/TemplateGenerateDialog.vue'
import { listMyOutlines } from '@/api/my-novel'
import { ElMessage } from 'element-plus'

const genVisible = ref(false)
const genTargetId = ref<number | null>(null)

function onView(row: any) {
  ElMessage.info(`查看大纲 ${row.title}`)
}
function onGenerate(row: any) {
  genTargetId.value = row.id
  genVisible.value = true
}
function onGenSuccess(payload: { content: string }) {
  ElMessage.success(`大纲生成完成（${payload.content.length} 字符）`)
}
</script>
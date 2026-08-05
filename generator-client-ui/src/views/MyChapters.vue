<template>
  <MyEntityList
    title="成品库 · 章节（SPI L1/L2/L3）"
    :fetcher="listMyChapters"
    :columns="[
      { prop: 'chapterNo', label: '章节号', width: 80 },
      { prop: 'title', label: '标题', width: 220, tooltip: true },
      { prop: 'wordCount', label: '字数', width: 80 },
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
        kind="chapter"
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
import { listMyChapters } from '@/api/my-novel'
import { ElMessage } from 'element-plus'

const genVisible = ref(false)
const genTargetId = ref<number | null>(null)

function onView(row: any) {
  ElMessage.info(`查看章节 ${row.chapterNo}: ${row.title}（正文详情待 P4 补）`)
}
function onGenerate(row: any) {
  genTargetId.value = row.id
  genVisible.value = true
}
function onGenSuccess(payload: { content: string }) {
  ElMessage.success(`正文生成完成（${payload.content.length} 字符）`)
}
</script>
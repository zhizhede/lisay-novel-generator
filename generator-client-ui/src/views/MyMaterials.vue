<template>
  <MyEntityList
    title="素材库（11 类目 + 标签）"
    :fetcher="listMyMaterials"
    :columns="[
      { prop: 'title', label: '素材名', width: 220, tooltip: true },
      { prop: 'type', label: '类型', width: 100 },
      { prop: 'summary', label: '简介', tooltip: true },
    ]"
    :generatable="true"
    @view="onView"
    @generate="onGenerate"
  >
    <template #dialogs>
      <TemplateGenerateDialog
        v-if="genVisible"
        v-model="genVisible"
        kind="material"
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
import { listMyMaterials } from '@/api/my-novel'
import { ElMessage } from 'element-plus'

const genVisible = ref(false)
const genTargetId = ref<number | null>(null)

function onView(row: any) {
  ElMessage.info(`查看素材 ${row.title}`)
}
function onGenerate(row: any) {
  genTargetId.value = row.id
  genVisible.value = true
}
function onGenSuccess(payload: { content: string }) {
  ElMessage.success(`素材生成完成（${payload.content.length} 字符）`)
}
</script>
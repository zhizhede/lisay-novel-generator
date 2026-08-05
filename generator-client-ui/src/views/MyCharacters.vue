<template>
  <MyEntityList
    title="角色档案（5 层结构）"
    :fetcher="listMyCharacters"
    :columns="[
      { prop: 'name', label: '角色名', width: 160, tooltip: true },
      { prop: 'archetype', label: '原型', width: 120 },
      { prop: 'blankPermission', label: '留白权限', width: 140 },
      { prop: 'coreType', label: '内核类型', width: 140, tooltip: true },
    ]"
    :generatable="true"
    @view="onView"
    @generate="onGenerate"
  >
    <template #dialogs>
      <TemplateGenerateDialog
        v-if="genVisible"
        v-model="genVisible"
        kind="character-profile"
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
import { listMyCharacters } from '@/api/my-novel'
import { ElMessage } from 'element-plus'

const genVisible = ref(false)
const genTargetId = ref<number | null>(null)

function onView(row: any) {
  ElMessage.info(`查看角色 ${row.name}（5 层 JSON 详情待 P4 补）`)
}
function onGenerate(row: any) {
  genTargetId.value = row.id
  genVisible.value = true
}
function onGenSuccess(payload: { content: string }) {
  ElMessage.success(`角色档案生成完成（${payload.content.length} 字符）`)
}
</script>
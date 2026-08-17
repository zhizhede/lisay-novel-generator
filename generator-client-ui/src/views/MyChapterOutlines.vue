<template>
  <LoginGuide v-if="!isLoggedIn" />
  <MyEntityList v-else
    title="细纲库（场景级 JSON）"
    :fetcher="listMyChapterOutlines"
    :columns="[
      { prop: 'chapterNo', label: '章节号', width: 80 },
      { prop: 'title', label: '标题', width: 220, tooltip: true },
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
        kind="chapter-outline"
        :target-id="genTargetId"
        @success="onGenSuccess"
      />
    </template>
  </MyEntityList>
</template>

<script setup lang="ts">
import { ref, computed } from 'vue'
import { useUserStore } from '@/stores/user'
import MyEntityList from '@/components/MyEntityList.vue'
import TemplateGenerateDialog from '@/components/TemplateGenerateDialog.vue'
import LoginGuide from '@/components/LoginGuide.vue'
import { listMyChapterOutlines } from '@/api/my-novel'
import { ElMessage } from 'element-plus'

const userStore = useUserStore()
// 5 库依赖个人历史数据，匿名展示登录引导
const isLoggedIn = computed(() => userStore.isLoggedIn())

const genVisible = ref(false)
const genTargetId = ref<number | null>(null)

function onView(row: any) {
  ElMessage.info(`查看细纲 章节 ${row.chapterNo}: ${row.title}`)
}
function onGenerate(row: any) {
  genTargetId.value = row.id
  genVisible.value = true
}
function onGenSuccess(payload: { content: string }) {
  ElMessage.success(`细纲生成完成（${payload.content.length} 字符）`)
}
</script>
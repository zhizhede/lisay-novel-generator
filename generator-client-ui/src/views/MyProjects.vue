<template>
  <MyEntityList
    title="项目库（我的项目）"
    :fetcher="listMyProjects"
    :columns="[
      { prop: 'title', label: '项目名', width: 200, tooltip: true },
      { prop: 'projectCode', label: 'Code', width: 160 },
      { prop: 'genre', label: '题材', width: 100 },
      { prop: 'status', label: '状态', width: 80 },
    ]"
    :generatable="true"
    @view="onView"
  />
</template>

<script setup lang="ts">
import MyEntityList from '@/components/MyEntityList.vue'
import { listMyProjects } from '@/api/my-novel'
import { ElMessage } from 'element-plus'

function onView(row: any) {
  ElMessage.info(`查看项目 ${row.title}（路由 / 详情页 待 P4 补）`)
}
</script>
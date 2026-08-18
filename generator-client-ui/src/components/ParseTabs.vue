<!--
  ParseTabs.vue

  三个解析页面（上传 / 进度 / 结果）共用的顶部 Tab 导航条。

  设计要点：
  - 三个 tab 互相独立、随时可点 —— 解决"误认为只有上传页需要展示"的问题
  - 进度 / 结果 tab：若 props.jobId 有值，跳转到带 :jobId 的详情页；否则跳转到
    不带 :jobId 的"任务选择器"页面（ParseProgress / ParseResult 内部渲染任务列表）
  - 上传 tab：始终跳 /client/parse/upload
  - 高亮当前 tab 由调用方传 active 决定（不依赖 route 解析，避免子路由误判）
-->
<script setup lang="ts">
import { useRouter } from 'vue-router'
import { UploadFilled, Loading, Document } from '@element-plus/icons-vue'

type ParseTab = 'upload' | 'progress' | 'result'

const props = defineProps<{
  /** 当前页面激活的 tab */
  active: ParseTab
  /** 当前页面的 jobId（进度/结果页带 :jobId 时传入；用 string 防 JS Number 丢精度） */
  jobId?: string | null
}>()

const router = useRouter()

function go(target: ParseTab) {
  if (target === 'upload') {
    router.push('/client/parse/upload')
    return
  }
  const base = target === 'progress' ? '/client/parse/progress' : '/client/parse/result'
  // 有 jobId → 跳详情；无 jobId → 跳任务选择器
  // 关键：直接字符串拼接，不转 Number（novel_parse_job 主键为自增 BIGINT，位数不固定，
  // 不能用雪花 ID 的 \d{10,20} 假设，否则小 ID 会被误判为"无 jobId"）
  router.push(props.jobId && /^\d{1,20}$/.test(String(props.jobId)) ? `${base}/${props.jobId}` : base)
}
</script>

<template>
  <div class="parse-tabs">
    <el-tabs :model-value="active" @tab-change="(name: string | number) => go(String(name) as ParseTab)">
      <el-tab-pane name="upload">
        <template #label>
          <span class="tab-label"><el-icon><UploadFilled /></el-icon> 上传</span>
        </template>
      </el-tab-pane>
      <el-tab-pane name="progress">
        <template #label>
          <span class="tab-label"><el-icon><Loading /></el-icon> 进度</span>
        </template>
      </el-tab-pane>
      <el-tab-pane name="result">
        <template #label>
          <span class="tab-label"><el-icon><Document /></el-icon> 结果</span>
        </template>
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<style scoped>
.parse-tabs {
  background: #fff;
  padding: 0 16px;
  border-radius: 6px;
  margin-bottom: 16px;
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.04);
}
.parse-tabs :deep(.el-tabs__header) { margin-bottom: 0; }
.parse-tabs :deep(.el-tabs__nav-wrap::after) { background-color: #e4e7ed; }
.tab-label {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
</style>

<template>
  <div class="page">
    <el-card>
      <template #header>
        <div class="header-row">
          <span class="title">成品库 · 章节管理（P4 SPI L1/L2/L3）</span>
          <el-button type="success" icon="el-icon-magic-stick" @click="openGenerateDialog" :disabled="!projectId">AI 生成正文</el-button>
        </div>
      </template>
      <el-row :gutter="12" style="margin-bottom: 12px;">
        <el-col :span="8">
          <el-select v-model="projectId" placeholder="按项目" clearable @change="reload" filterable>
            <el-option v-for="p in projects" :key="p.id" :label="p.title" :value="p.id" />
          </el-select>
        </el-col>
      </el-row>
      <el-table :data="chapters" stripe>
        <el-table-column prop="chapterNo" label="章节号" width="80" />
        <el-table-column prop="title" label="标题" />
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag v-if="row.status === 0">草稿</el-tag>
            <el-tag v-else-if="row.status === 1" type="warning">生成中</el-tag>
            <el-tag v-else-if="row.status === 2" type="success">已生成</el-tag>
            <el-tag v-else-if="row.status === 3">已校对</el-tag>
            <el-tag v-else-if="row.status === 4" type="success">已发布</el-tag>
            <el-tag v-else type="danger">生成失败</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="wordCount" label="字数" width="80" />
        <el-table-column prop="updateTime" label="更新时间" width="180" />
        <el-table-column label="操作" width="100" fixed="right">
          <template #default="{ row }">
            <el-button size="small" type="primary" @click="regenerate(row)" :disabled="!row.id">重生成</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <!-- AI 模板化生成弹窗（成品库专用） -->
    <TemplateGenerateDialog
      v-model="generateDialogVisible"
      kind="chapter"
      :target-id="regenerateChapterId ?? projectId"
      @success="onGenerateSuccess"
    />
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import request from '@/utils/request'
import TemplateGenerateDialog from '@/components/TemplateGenerateDialog.vue'

const projects = ref<any[]>([])
const chapters = ref<any[]>([])
const projectId = ref<number | null>(null)

// ──────────── AI 模板化生成 ────────────

const generateDialogVisible = ref(false)
const regenerateChapterId = ref<number | null>(null)

function openGenerateDialog() {
  if (!projectId.value) {
    ElMessage.warning('请先在上方选择项目')
    return
  }
  regenerateChapterId.value = null
  generateDialogVisible.value = true
}

function regenerate(row: any) {
  regenerateChapterId.value = row.id
  generateDialogVisible.value = true
}

function onGenerateSuccess(payload: { content: string }) {
  ElMessage.success(`正文生成完成（${payload.content.length} 字符）`)
  reload()
}

async function reload() {
  if (!projectId.value) { chapters.value = []; return }
  const res: any = await request.get('/api/admin/novel/chapters/list', { params: { projectId: projectId.value, current: 1, size: 100 } })
  chapters.value = res.data?.records || []
}

async function loadProjects() {
  const res: any = await request.get('/api/admin/novel/project/all')
  projects.value = res.data || []
}

onMounted(loadProjects)
</script>

<style scoped>
.page { padding: 12px; }
.header-row { display: flex; justify-content: space-between; align-items: center; }
.title { font-size: 16px; font-weight: 600; }
</style>
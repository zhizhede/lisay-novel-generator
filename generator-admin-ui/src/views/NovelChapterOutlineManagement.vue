<template>
  <div class="page">
    <el-card>
      <template #header>
        <div class="header-row">
          <span class="title">细纲库（场景级 JSON）</span>
          <div>
            <el-button type="success" icon="el-icon-magic-stick" @click="openGenerateDialog" :disabled="!projectId">AI 生成细纲</el-button>
            <el-button type="primary" @click="generateNext" :disabled="!projectId" icon="el-icon-magic-stick">生成下一章细纲</el-button>
          </div>
        </div>
      </template>
      <el-row :gutter="12" style="margin-bottom: 12px;">
        <el-col :span="8">
          <el-select v-model="projectId" placeholder="按项目" clearable @change="reload" filterable>
            <el-option v-for="p in projects" :key="p.id" :label="p.title" :value="p.id" />
          </el-select>
        </el-col>
      </el-row>
      <el-table :data="outlines" stripe>
        <el-table-column prop="chapterNo" label="章节号" width="80" />
        <el-table-column prop="title" label="章节标题" />
        <el-table-column prop="summary" label="简介" show-overflow-tooltip />
        <el-table-column prop="conflict" label="冲突" show-overflow-tooltip />
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag v-if="row.status === 1" type="success">已确认</el-tag>
            <el-tag v-else-if="row.status === 0">草稿</el-tag>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <!-- AI 模板化生成弹窗 -->
    <TemplateGenerateDialog
      v-model="generateDialogVisible"
      kind="chapter-outline"
      :target-id="projectId"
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
const outlines = ref<any[]>([])
const projectId = ref<number | null>(null)

// ──────────── AI 模板化生成 ────────────

const generateDialogVisible = ref(false)
function openGenerateDialog() {
  if (!projectId.value) {
    ElMessage.warning('请先在上方选择项目')
    return
  }
  generateDialogVisible.value = true
}
function onGenerateSuccess(payload: { content: string }) {
  ElMessage.success(`细纲生成完成（${payload.content.length} 字符）`)
  reload()
}

async function reload() {
  if (!projectId.value) { outlines.value = []; return }
  const res: any = await request.get('/api/admin/novel/chapter-outlines/list', { params: { projectId: projectId.value, current: 1, size: 100 } })
  outlines.value = res.data?.records || []
}

async function generateNext() {
  // 保留旧入口：直接调生成端点（同步阻塞）
  if (!projectId.value) return
  try {
    await request.post('/api/admin/novel/chapter-outlines/generate-next', { projectId: projectId.value })
    ElMessage.success('细纲生成请求已提交')
    reload()
  } catch (e: any) {
    ElMessage.error('生成失败：' + (e?.message ?? e))
  }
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
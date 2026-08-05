<template>
  <div class="page">
    <el-card>
      <template #header>
        <div class="header-row">
          <span class="title">大纲库（卷 + 情节点）</span>
          <el-button type="success" icon="el-icon-magic-stick" @click="openGenerateDialog" :disabled="!filter.projectId">AI 生成大纲</el-button>
        </div>
      </template>
      <el-row :gutter="12" style="margin-bottom: 12px;">
        <el-col :span="8">
          <el-select v-model="filter.projectId" placeholder="按项目" clearable @change="reload" filterable>
            <el-option v-for="p in projects" :key="p.id" :label="p.title" :value="p.id" />
          </el-select>
        </el-col>
      </el-row>
      <el-table :data="outlines" stripe>
        <el-table-column prop="id" label="ID" width="80" />
        <el-table-column prop="title" label="大纲标题" />
        <el-table-column prop="genre" label="题材" />
        <el-table-column prop="totalChapters" label="总章节" width="100" />
        <el-table-column prop="status" label="状态" width="80">
          <template #default="{ row }">
            <el-tag v-if="row.status === 1" type="success">已确认</el-tag>
            <el-tag v-else>草稿</el-tag>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <!-- AI 模板化生成弹窗 -->
    <TemplateGenerateDialog
      v-model="generateDialogVisible"
      kind="outline"
      :target-id="filter.projectId"
      @success="onGenerateSuccess"
    />
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import request from '@/utils/request'
import TemplateGenerateDialog from '@/components/TemplateGenerateDialog.vue'

const projects = ref<any[]>([])
const outlines = ref<any[]>([])
const filter = reactive({ projectId: null as number | null })

// ──────────── AI 模板化生成 ────────────

const generateDialogVisible = ref(false)
function openGenerateDialog() {
  if (!filter.projectId) {
    ElMessage.warning('请先在上方选择项目')
    return
  }
  generateDialogVisible.value = true
}
function onGenerateSuccess(payload: { content: string }) {
  ElMessage.success(`大纲生成完成（${payload.content.length} 字符），请到项目下查看`)
  reload()
}

async function reload() {
  if (!filter.projectId) { outlines.value = []; return }
  const res: any = await request.get('/api/admin/novel/outlines/list', { params: { projectId: filter.projectId, current: 1, size: 50 } })
  outlines.value = res.data?.records || []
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
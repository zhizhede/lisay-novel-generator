<template>
  <div class="page">
    <el-card>
      <template #header>
        <div class="header-row">
          <span class="title">素材库（P4 11 类目 + 标签）</span>
          <div>
            <el-button type="success" icon="el-icon-magic-stick" @click="openGenerateDialog" :disabled="!selectedProjectId">AI 生成素材</el-button>
            <el-button type="primary" icon="el-icon-plus" @click="openCreate">新建素材</el-button>
          </div>
        </div>
      </template>
      <el-row :gutter="12" style="margin-bottom: 12px;">
        <el-col :span="6">
          <el-select v-model="selectedProjectId" placeholder="按项目" clearable @change="reload" filterable>
            <el-option v-for="p in projects" :key="p.id" :label="p.title" :value="p.id" />
          </el-select>
        </el-col>
        <el-col :span="6">
          <el-select v-model="filter.type" placeholder="按类型" clearable @change="reload">
            <el-option v-for="c in categories" :key="c.id" :label="c.name" :value="c.code" />
          </el-select>
        </el-col>
        <el-col :span="6">
          <el-input v-model="filter.keyword" placeholder="按标题/简介搜索" clearable @keyup.enter="reload" />
        </el-col>
        <el-col :span="6">
          <el-button @click="reload">查询</el-button>
        </el-col>
      </el-row>
      <el-table :data="pageData.records" stripe>
        <el-table-column prop="id" label="ID" width="80" />
        <el-table-column prop="title" label="标题" />
        <el-table-column label="类型" width="100">
          <template #default="{ row }">
            <el-tag effect="plain">{{ typeName(row.type) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="summary" label="简介" show-overflow-tooltip />
        <el-table-column prop="useCount" label="使用次数" width="80" />
        <el-table-column label="操作" width="120">
          <template #default="{ row }">
            <el-button size="small" type="primary" @click="openEdit(row)">编辑</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-pagination
        style="margin-top: 12px; text-align: right;"
        :current-page="filter.pageNo"
        :page-size="filter.pageSize"
        :total="pageData.total"
        layout="total, prev, pager, next"
        @current-change="onPageChange"
      />
    </el-card>

    <el-dialog v-model="dialogVisible" class="nsg-dialog" :title="editingId ? '编辑素材' : '新建素材'" width="600px" append-to-body>
      <el-form label-position="top">
        <el-form-item label="code" required>
          <el-input v-model="form.code" />
        </el-form-item>
        <el-form-item label="title" required>
          <el-input v-model="form.title" />
        </el-form-item>
        <el-form-item label="type" required>
          <el-select v-model="form.type">
            <el-option v-for="c in categories" :key="c.id" :label="c.name" :value="c.code" />
          </el-select>
        </el-form-item>
        <el-form-item label="summary">
          <el-input v-model="form.summary" type="textarea" :rows="2" />
        </el-form-item>
        <el-form-item label="content">
          <el-input v-model="form.content" type="textarea" :rows="4" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" @click="onSubmit">保存</el-button>
      </template>
    </el-dialog>

    <!-- AI 模板化生成弹窗（5 库共用） -->
    <TemplateGenerateDialog
      v-model="generateDialogVisible"
      kind="material"
      :target-id="selectedProjectId"
      @success="onGenerateSuccess"
    />
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import request from '@/utils/request'
import TemplateGenerateDialog from '@/components/TemplateGenerateDialog.vue'

const categories = ref<any[]>([])
const projects = ref<any[]>([])
const selectedProjectId = ref<number | null>(null)
const pageData = ref<any>({ records: [], total: 0 })
const dialogVisible = ref(false)
const editingId = ref<number | null>(null)
const form = reactive({ code: '', title: '', type: '', summary: '', content: '' })
const filter = reactive({ type: '', keyword: '', pageNo: 1, pageSize: 20 })

// ──────────── AI 模板化生成 ────────────

const generateDialogVisible = ref(false)
function openGenerateDialog() {
  if (!selectedProjectId.value) {
    ElMessage.warning('请先在上方选择项目')
    return
  }
  generateDialogVisible.value = true
}
function onGenerateSuccess(payload: { content: string }) {
  // 模板化生成结果自动填到表单，等待用户微调后保存
  form.title = form.title || `AI 生成素材 · ${new Date().toLocaleString()}`
  form.content = payload.content
  form.summary = payload.content.slice(0, 80)
  dialogVisible.value = true
  reload()
}

async function reload() {
  const params: any = { ...filter, projectId: selectedProjectId.value ?? undefined }
  const res: any = await request.get('/api/admin/novel/material/list', { params })
  pageData.value = res.data || { records: [], total: 0 }
}

async function loadCategories() {
  const res: any = await request.get('/api/admin/novel/material/category/all')
  categories.value = res.data || []
}

async function loadProjects() {
  const res: any = await request.get('/api/admin/novel/project/all')
  projects.value = res.data || []
}

function typeName(code: string) {
  const c = categories.value.find(c => c.code === code)
  return c ? c.name : code
}

function openCreate() {
  editingId.value = null
  Object.assign(form, { code: '', title: '', type: '', summary: '', content: '' })
  dialogVisible.value = true
}
function openEdit(row: any) {
  editingId.value = row.id
  Object.assign(form, { code: row.code, title: row.title, type: row.type, summary: row.summary, content: row.content })
  dialogVisible.value = true
}

async function onSubmit() {
  if (editingId.value) {
    await request.put(`/api/admin/novel/material/${editingId.value}`, form)
    ElMessage.success('更新成功')
  } else {
    await request.post('/api/admin/novel/material/create', form)
    ElMessage.success('创建成功')
  }
  dialogVisible.value = false
  reload()
}

function onPageChange(p: number) { filter.pageNo = p; reload() }

onMounted(() => { loadCategories(); loadProjects(); reload() })
</script>

<style scoped>
.page { padding: 12px; }
.header-row { display: flex; justify-content: space-between; align-items: center; }
.title { font-size: 16px; font-weight: 600; }
</style>
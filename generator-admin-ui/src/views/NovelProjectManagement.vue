<script setup lang="ts">
/**
 * 小说项目管理（前端 ↔ 后端 §3 ① 项目空间）。
 *
 * <p>对照 AdminNovelProjectController 5 个端点：
 * <ul>
 *   <li>GET /api/admin/novel/projects → 列表 + 分页 + 关键字/状态过滤</li>
 *   <li>GET /api/admin/novel/projects/{id} → 打开编辑弹窗前获取详情</li>
 *   <li>POST /api/admin/novel/projects → 创建</li>
 *   <li>PUT /api/admin/novel/projects/{id} → 更新（带乐观锁 version）</li>
 *   <li>DELETE /api/admin/novel/projects/{id} → 软删除</li>
 * </ul>
 */
import { ref, reactive, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  listProjects,
  getProject,
  createProject,
  updateProject,
  deleteProject,
  getStatusLabel,
  getStatusType,
  NOVEL_STATUS_OPTIONS,
  type NovelProjectListItem,
  type NovelProjectDetailVO,
  type NovelProjectCreateForm,
  type NovelProjectUpdateForm,
} from '@/api/novel'
import NovelProjectFormDialog from './NovelProjectFormDialog.vue'

// ==================== 状态 ====================
const loading = ref(false)
const submitting = ref(false)
const tableData = ref<NovelProjectListItem[]>([])
const total = ref(0)

const query = reactive({
  keyword: '',
  status: undefined as number | undefined,
  current: 1,
  size: 10,
})

const dialogVisible = ref(false)
const editingDetail = ref<NovelProjectDetailVO | null>(null)
// 乐观锁版本（编辑模式从分页记录里取，优先于详情接口）
const editingVersion = ref<number | undefined>(undefined)

// ==================== 数据 ====================
async function loadList() {
  loading.value = true
  try {
    const resp = await listProjects({
      keyword: query.keyword || undefined,
      status: query.status,
      current: query.current,
      size: query.size,
    })
    tableData.value = resp.records
    total.value = resp.total
  } catch (e: any) {
    ElMessage.error(e?.message ?? '加载列表失败')
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  query.current = 1
  loadList()
}

function handleReset() {
  query.keyword = ''
  query.status = undefined
  query.current = 1
  loadList()
}

function handlePageChange(page: number) {
  query.current = page
  loadList()
}

function handleSizeChange(size: number) {
  query.size = size
  query.current = 1
  loadList()
}

// ==================== 新建 ====================
function handleCreate() {
  editingDetail.value = null
  editingVersion.value = undefined
  dialogVisible.value = true
}

async function handleCreateSubmit(form: NovelProjectCreateForm) {
  submitting.value = true
  try {
    const resp = await createProject(form)
    ElMessage.success(`创建成功，ID: ${resp}`)
    dialogVisible.value = false
    await loadList()
  } catch (e: any) {
    ElMessage.error(e?.message ?? '创建失败')
  } finally {
    submitting.value = false
  }
}

// ==================== 编辑 ====================
async function handleEdit(row: NovelProjectListItem) {
  // 编辑时优先用分页里的 version（更准确），如果分页没有则拉详情
  editingVersion.value = (row as any).version
  try {
    const resp = await getProject(row.id)
    editingDetail.value = resp
    // 用详情接口的 version 覆盖（如果返回了）
    if ((resp as any).version !== undefined) {
      editingVersion.value = (resp as any).version
    }
    dialogVisible.value = true
  } catch (e: any) {
    ElMessage.error(e?.message ?? '获取详情失败')
  }
}

async function handleUpdateSubmit(id: number, form: NovelProjectUpdateForm) {
  submitting.value = true
  try {
    // 乐观锁：保证 version 提交
    const payload = { ...form, version: editingVersion.value ?? form.version }
    await updateProject(id, payload)
    ElMessage.success('更新成功')
    dialogVisible.value = false
    await loadList()
  } catch (e: any) {
    ElMessage.error(e?.message ?? '更新失败')
  } finally {
    submitting.value = false
  }
}

// ==================== 删除 ====================
async function handleDelete(row: NovelProjectListItem) {
  try {
    await ElMessageBox.confirm(
      `确认删除项目「${row.title}」？删除后不可恢复。`,
      '删除确认',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
    )
  } catch {
    return // 用户取消
  }
  try {
    await deleteProject(row.id)
    ElMessage.success('删除成功')
    await loadList()
  } catch (e: any) {
    ElMessage.error(e?.message ?? '删除失败')
  }
}

function formatDateTime(iso: string | null | undefined): string {
  if (!iso) return '-'
  const d = new Date(iso)
  if (isNaN(d.getTime())) return '-'
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`
}

onMounted(loadList)
</script>

<template>
  <div class="page-container">
    <el-card shadow="never">
      <!-- 搜索栏 -->
      <el-form :inline="true" :model="query" @submit.prevent>
        <el-form-item label="关键字">
          <el-input
            v-model="query.keyword"
            placeholder="项目编码 / 名称"
            clearable
            @keyup.enter="handleSearch"
          />
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="query.status" placeholder="全部" clearable style="width: 140px">
            <el-option
              v-for="s in NOVEL_STATUS_OPTIONS"
              :key="s.value"
              :label="s.label"
              :value="s.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="handleSearch">查询</el-button>
          <el-button @click="handleReset">重置</el-button>
        </el-form-item>
      </el-form>

      <!-- 工具栏 -->
      <div style="margin-bottom: 12px">
        <el-button type="primary" @click="handleCreate">新建项目</el-button>
      </div>

      <!-- 表格 -->
      <el-table v-loading="loading" :data="tableData" border stripe>
        <el-table-column prop="id" label="ID" width="100" />
        <el-table-column prop="code" label="项目编码" width="160" />
        <el-table-column prop="title" label="项目名" min-width="180" show-overflow-tooltip />
        <el-table-column prop="genre" label="题材" width="100" />
        <el-table-column label="目标章节" width="100" align="right">
          <template #default="{ row }: { row: NovelProjectListItem }">
            {{ row.targetChapterCount ?? '-' }}
          </template>
        </el-table-column>
        <el-table-column label="目标字数" width="120" align="right">
          <template #default="{ row }: { row: NovelProjectListItem }">
            {{ row.targetWordCount ? row.targetWordCount.toLocaleString() : '-' }}
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }: { row: NovelProjectListItem }">
            <el-tag :type="(getStatusType(row.status) as any)">{{ getStatusLabel(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="创建时间" width="160">
          <template #default="{ row }: { row: NovelProjectListItem }">
            {{ formatDateTime(row.createTime) }}
          </template>
        </el-table-column>
        <el-table-column label="更新时间" width="160">
          <template #default="{ row }: { row: NovelProjectListItem }">
            {{ formatDateTime(row.updateTime) }}
          </template>
        </el-table-column>
        <el-table-column label="操作" width="180" fixed="right">
          <template #default="{ row }: { row: NovelProjectListItem }">
            <el-button size="small" link type="primary" @click="handleEdit(row)">编辑</el-button>
            <el-button size="small" link type="danger" @click="handleDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <!-- 分页 -->
      <div style="margin-top: 16px; display: flex; justify-content: flex-end">
        <el-pagination
          v-model:current-page="query.current"
          v-model:page-size="query.size"
          :total="total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next, jumper"
          @current-change="handlePageChange"
          @size-change="handleSizeChange"
        />
      </div>
    </el-card>

    <!-- 表单弹窗 -->
    <NovelProjectFormDialog
      v-model="dialogVisible"
      :editing="editingDetail"
      @create="handleCreateSubmit"
      @update="handleUpdateSubmit"
    />
  </div>
</template>

<style scoped>
.page-container {
  padding: 16px;
}
</style>

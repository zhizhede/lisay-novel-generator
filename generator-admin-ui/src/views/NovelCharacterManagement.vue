<template>
  <div class="novel-character-management">
    <el-card>
      <template #header>
        <div class="header-row">
          <span class="title">角色管理（P4 4 层结构）</span>
          <el-button type="primary" icon="el-icon-plus" @click="openCreate">新建角色</el-button>
        </div>
      </template>

      <!-- 过滤 -->
      <el-row :gutter="12" style="margin-bottom: 12px;">
        <el-col :span="6">
          <el-select v-model="filter.projectId" placeholder="按项目" clearable @change="reload">
            <el-option
              v-for="p in projects"
              :key="p.id"
              :label="p.title"
              :value="p.id"
            />
          </el-select>
        </el-col>
        <el-col :span="6">
          <el-select v-model="filter.characterType" placeholder="按类型" clearable @change="reload">
            <el-option label="主角" :value="1" />
            <el-option label="配角" :value="2" />
            <el-option label="反派" :value="3" />
            <el-option label="工具人" :value="4" />
          </el-select>
        </el-col>
        <el-col :span="6">
          <el-input v-model="filter.keyword" placeholder="按角色名搜索" clearable @keyup.enter="reload" />
        </el-col>
        <el-col :span="6">
          <el-button @click="reload">查询</el-button>
        </el-col>
      </el-row>

      <el-table :data="pageData.records" stripe>
        <el-table-column prop="name" label="角色名" />
        <el-table-column prop="nickname" label="昵称" />
        <el-table-column label="类型" width="80">
          <template #default="{ row }">
            <el-tag v-if="row.characterType === 1" type="danger">主角</el-tag>
            <el-tag v-else-if="row.characterType === 2" type="warning">配角</el-tag>
            <el-tag v-else-if="row.characterType === 3">反派</el-tag>
            <el-tag v-else type="info">工具人</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="4 层结构" width="120">
          <template #default="{ row }">
            <el-tag v-if="hasProfile(row)" type="success">已填</el-tag>
            <el-tag v-else type="info" effect="plain">未填</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="updateTime" label="更新时间" width="180" />
        <el-table-column label="操作" width="180">
          <template #default="{ row }">
            <el-button size="small" type="primary" @click="openEdit(row)">编辑 4 层</el-button>
            <el-button size="small" type="danger" @click="onDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination
        style="margin-top: 12px; text-align: right;"
        :current-page="filter.pageNo"
        :page-size="filter.pageSize"
        :total="pageData.total"
        layout="total, sizes, prev, pager, next, jumper"
        :page-sizes="[10, 20, 50, 100]"
        @current-change="onPageChange"
        @size-change="onSizeChange"
      />
    </el-card>

    <NovelCharacterFormDialog
      v-model:visible="dialogVisible"
      :initial-profile="editingProfile"
      @submit="onSubmit"
    />
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted, reactive, defineAsyncComponent } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '@/utils/request'

const NovelCharacterFormDialog = defineAsyncComponent(() => import('./NovelCharacterFormDialog.vue'))

const projects = ref<any[]>([])
const pageData = ref<any>({ records: [], total: 0 })
const dialogVisible = ref(false)
const editingProfile = ref<any>(null)
const editingId = ref<number | null>(null)

const filter = reactive({
  projectId: null as number | null,
  characterType: null as number | null,
  keyword: '',
  pageNo: 1,
  pageSize: 20
})

async function reload() {
  const res: any = await request.get('/api/admin/novel/character/list', { params: filter })
  pageData.value = res.data || { records: [], total: 0 }
}

async function loadProjects() {
  const res: any = await request.get('/api/admin/novel/project/all')
  projects.value = res.data || []
}

function hasProfile(row: any) {
  // 后端返回 ListVO 不含 profile；此处仅按 ID 占位，详情查询判断
  return row.id > 0
}

function openCreate() {
  editingId.value = null
  editingProfile.value = null
  dialogVisible.value = true
}

async function openEdit(row: any) {
  editingId.value = row.id
  const res: any = await request.get(`/api/admin/novel/character/${row.id}`)
  editingProfile.value = res.data?.profile || null
  dialogVisible.value = true
}

async function onSubmit(profile: any) {
  const form: any = {
    projectId: filter.projectId || 1,
    name: profile.metadata.characterName,
    characterType: Number(profile.metadata.characterType || 1),
    profile
  }
  if (editingId.value) {
    await request.put(`/api/admin/novel/character/${editingId.value}`, form)
    ElMessage.success('更新成功')
  } else {
    await request.post('/api/admin/novel/character/create', form)
    ElMessage.success('创建成功')
  }
  reload()
}

async function onDelete(row: any) {
  await ElMessageBox.confirm(`确认删除角色「${row.name}」？`, '确认', { type: 'warning' })
  await request.delete(`/api/admin/novel/character/${row.id}`)
  ElMessage.success('删除成功')
  reload()
}

function onPageChange(p: number) {
  filter.pageNo = p
  reload()
}
function onSizeChange(s: number) {
  filter.pageSize = s
  reload()
}

onMounted(() => {
  loadProjects()
  reload()
})
</script>

<style scoped>
.novel-character-management {
  padding: 12px;
}
.header-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.title {
  font-size: 16px;
  font-weight: 600;
}
</style>
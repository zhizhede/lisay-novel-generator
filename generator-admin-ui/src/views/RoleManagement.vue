<script setup lang="ts">
import { ref, reactive, onMounted, watch, computed } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, Refresh, Plus, Delete, Edit, Setting as LockIcon } from '@element-plus/icons-vue'
import {
  listRoles,
  listPermissions,
  createRole,
  updateRole,
  deleteRole,
  assignPermissions,
  type RoleInfo,
  type PermissionInfo,
  type UserType,
  type RoleFormReq,
} from '@/api/admin'

const activeTab = ref<UserType>('ADMIN')
const loading = ref(false)
const roles = ref<RoleInfo[]>([])
const total = ref(0)
const keyword = ref('')
const current = ref(1)
const size = ref(10)

const formDialogVisible = ref(false)
const editingRole = ref<RoleInfo | null>(null)
const form = reactive<RoleFormReq>({
  userType: 'ADMIN',
  code: '',
  name: '',
  description: '',
  sortOrder: 0,
  status: 1,
  permissionIds: [],
})

const permDialogVisible = ref(false)
const permDialogRole = ref<RoleInfo | null>(null)
const permDialogList = ref<PermissionInfo[]>([])
const permDialogChecked = ref<number[]>([])
const loadingPerms = ref(false)

const rules = {
  userType: [{ required: true, message: '请选择端类型', trigger: 'change' }],
  code: [
    { required: true, message: '请输入 code', trigger: 'blur' },
    { pattern: /^[A-Z_]{2,50}$/, message: '只能大写字母和下划线', trigger: 'blur' },
  ],
  name: [{ required: true, message: '请输入名称', trigger: 'blur' }],
}

async function loadData() {
  loading.value = true
  try {
    const resp = await listRoles({
      userType: activeTab.value,
      keyword: keyword.value || undefined,
      current: current.value,
      size: size.value,
    })
    roles.value = resp.records
    total.value = resp.total
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  current.value = 1
  loadData()
}

function handleReset() {
  keyword.value = ''
  current.value = 1
  loadData()
}

watch(activeTab, () => {
  current.value = 1
  loadData()
})

function handleCreate() {
  editingRole.value = null
  form.userType = activeTab.value
  form.code = ''
  form.name = ''
  form.description = ''
  form.sortOrder = 0
  form.status = 1
  form.permissionIds = []
  formDialogVisible.value = true
}

function handleEdit(row: RoleInfo) {
  editingRole.value = row
  form.userType = row.userType
  form.code = row.code
  form.name = row.name
  form.description = row.description ?? ''
  form.sortOrder = row.sortOrder ?? 0
  form.status = row.status
  form.permissionIds = [...(row.permissionIds || [])]
  formDialogVisible.value = true
}

async function handleFormSubmit() {
  if (!editingRole.value) {
    // 创建
    if (!form.code || !form.name) {
      ElMessage.warning('请填写 code 和 name')
      return
    }
    await createRole(form)
    ElMessage.success('创建成功')
  } else {
    // 更新：保留 code 不变
    await updateRole(editingRole.value.userType, editingRole.value.id, form)
    ElMessage.success('更新成功')
  }
  formDialogVisible.value = false
  loadData()
}

async function handleDelete(row: RoleInfo) {
  await ElMessageBox.confirm(
    `确定要删除角色「${row.name}」吗？该角色绑定的权限也会一并解绑。`,
    '提示',
    { type: 'warning' },
  ).catch(() => null) ?? Promise.reject(new Error('cancel'))
  try {
    await deleteRole(row.userType, row.id)
    ElMessage.success('删除成功')
    loadData()
  } catch (e) {
    if ((e as Error).message !== 'cancel') throw e
  }
}

async function openPermDialog(row: RoleInfo) {
  permDialogRole.value = row
  permDialogChecked.value = [...(row.permissionIds || [])]
  loadingPerms.value = true
  try {
    permDialogList.value = await listPermissions(row.userType)
  } finally {
    loadingPerms.value = false
  }
  permDialogVisible.value = true
}

async function submitPermDialog() {
  if (!permDialogRole.value) return
  await assignPermissions(permDialogRole.value.userType, permDialogRole.value.id, permDialogChecked.value)
  ElMessage.success('权限已更新')
  permDialogVisible.value = false
  loadData()
}

const tabLabel = computed(() => activeTab.value === 'ADMIN' ? '管理员角色' : '客户端角色')

onMounted(loadData)
</script>

<template>
  <div class="role-mgmt">
    <el-card shadow="hover">
      <el-tabs v-model="activeTab" class="role-tabs">
        <el-tab-pane label="管理员角色 (ADMIN)" name="ADMIN" />
        <el-tab-pane label="客户端角色 (CLIENT)" name="CLIENT" />
      </el-tabs>

      <div class="toolbar">
        <el-input
          v-model="keyword"
          placeholder="搜索 code / 名称"
          :prefix-icon="Search"
          clearable
          style="width: 240px"
          @keyup.enter="handleSearch"
        />
        <el-button type="primary" :icon="Search" @click="handleSearch">搜索</el-button>
        <el-button :icon="Refresh" @click="handleReset">重置</el-button>
        <el-button type="success" :icon="Plus" @click="handleCreate">
          新建{{ tabLabel }}
        </el-button>
      </div>

      <el-table v-loading="loading" :data="roles" border stripe>
        <el-table-column prop="id" label="ID" width="70" />
        <el-table-column prop="code" label="Code" width="180" />
        <el-table-column prop="name" label="名称" width="140" />
        <el-table-column prop="description" label="描述" min-width="180" show-overflow-tooltip />
        <el-table-column prop="sortOrder" label="排序" width="80" />
        <el-table-column prop="status" label="状态" width="80">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">
              {{ row.status === 1 ? '启用' : '禁用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="已绑权限数" width="100">
          <template #default="{ row }">
            <el-tag type="primary" size="small">{{ row.permissionIds?.length || 0 }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="创建时间" width="170" />
        <el-table-column label="操作" width="280" fixed="right">
          <template #default="{ row }">
            <el-button size="small" :icon="Edit" @click="handleEdit(row)">
              编辑
            </el-button>
            <el-button size="small" :icon="LockIcon" @click="openPermDialog(row)">
              分配权限
            </el-button>
            <el-button size="small" type="danger" :icon="Delete" @click="handleDelete(row)">
              删除
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination
        v-model:current-page="current"
        v-model:page-size="size"
        :total="total"
        :page-sizes="[10, 20, 50]"
        layout="total, sizes, prev, pager, next, jumper"
        style="margin-top: 16px; justify-content: flex-end; display: flex"
        @current-change="loadData"
        @size-change="loadData"
      />
    </el-card>

    <!-- 角色表单对话框 -->
    <el-dialog
      v-model="formDialogVisible"
      :title="editingRole ? `编辑角色 #${editingRole.id}` : '新建角色'"
      width="520px"
      :close-on-click-modal="false"
      append-to-body
    >
      <el-form :model="form" :rules="rules" label-width="100px">
        <el-form-item label="端类型" prop="userType">
          <el-radio-group v-model="form.userType" :disabled="!!editingRole">
            <el-radio value="ADMIN">管理员端</el-radio>
            <el-radio value="CLIENT">客户端</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="Code" prop="code">
          <el-input v-model="form.code" :disabled="!!editingRole" placeholder="例如：SUPER_ADMIN / USER" />
        </el-form-item>
        <el-form-item label="名称" prop="name">
          <el-input v-model="form.name" />
        </el-form-item>
        <el-form-item label="描述">
          <el-input v-model="form.description" type="textarea" :rows="2" />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sortOrder" :min="0" :max="9999" />
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="form.status" :active-value="1" :inactive-value="0" />
        </el-form-item>
        <el-form-item label="分配权限">
          <div class="perm-hint">
            创建后可点击「分配权限」按钮单独管理
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="formDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="handleFormSubmit">保存</el-button>
      </template>
    </el-dialog>

    <!-- 权限分配对话框 -->
    <el-dialog
      v-model="permDialogVisible"
      class="nsg-dialog"
      :title="`分配权限 - ${permDialogRole?.name || ''}`"
      width="640px"
      :close-on-click-modal="false"
      append-to-body
    >
      <div v-loading="loadingPerms" class="perm-grid">
        <el-checkbox-group v-model="permDialogChecked">
          <el-checkbox
            v-for="p in permDialogList"
            :key="p.id"
            :value="p.id"
            :label="p.id"
            class="perm-item"
          >
            <span class="perm-code">{{ p.code }}</span>
            <span class="perm-name">{{ p.name }}</span>
          </el-checkbox>
        </el-checkbox-group>
        <div v-if="!loadingPerms && permDialogList.length === 0" class="empty">
          该端暂无权限数据
        </div>
      </div>
      <template #footer>
        <el-button @click="permDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="submitPermDialog">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.role-tabs {
  margin-bottom: 16px;
}
.toolbar {
  display: flex;
  gap: 12px;
  margin-bottom: 16px;
}
.perm-hint {
  color: #909399;
  font-size: 12px;
}
.perm-grid {
  max-height: 480px;
  overflow: auto;
}
.perm-item {
  display: flex !important;
  width: 100%;
  margin-right: 0 !important;
  margin-bottom: 8px;
  padding: 6px 8px;
  border-radius: 4px;
}
.perm-item:hover {
  background: #f5f7fa;
}
.perm-code {
  font-family: 'Courier New', monospace;
  color: #e6a23c;
  font-weight: 600;
  margin-right: 8px;
}
.perm-name {
  color: #606266;
}
.empty {
  text-align: center;
  color: #909399;
  padding: 32px;
}
</style>

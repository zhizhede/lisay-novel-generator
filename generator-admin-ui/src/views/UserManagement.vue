<script setup lang="ts">
import { ref, reactive, onMounted, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, Refresh, Plus, Key, Delete, Edit } from '@element-plus/icons-vue'
import {
  listUsers,
  updateUserStatus,
  resetPassword,
  deleteUser,
  updateUser,
  createUser,
  assignRoles,
  type UserInfo,
  type UserType,
  type UserFormReq,
} from '@/api/admin'
import UserFormDialog from './UserFormDialog.vue'

const activeTab = ref<UserType>('ADMIN')
const loading = ref(false)
const users = ref<UserInfo[]>([])
const total = ref(0)
const keyword = ref('')
const statusFilter = ref<number | undefined>()
const current = ref(1)
const size = ref(10)

const formDialogVisible = ref(false)
const editingUser = ref<UserInfo | null>(null)

async function loadData() {
  loading.value = true
  try {
    const resp = await listUsers({
      userType: activeTab.value,
      keyword: keyword.value || undefined,
      status: statusFilter.value,
      current: current.value,
      size: size.value,
    })
    users.value = resp.records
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
  statusFilter.value = undefined
  current.value = 1
  loadData()
}

watch(activeTab, () => {
  current.value = 1
  loadData()
})

async function handleToggleStatus(row: UserInfo) {
  const newStatus = row.status === 1 ? 0 : 1
  const action = newStatus === 1 ? '启用' : '禁用'
  await ElMessageBox.confirm(`确定要${action}用户「${row.username}」吗？`, '提示', {
    type: 'warning',
  }).catch(() => null) ?? Promise.reject(new Error('cancel'))
  try {
    await updateUserStatus(row.userType, row.id, newStatus)
    ElMessage.success(`${action}成功`)
    row.status = newStatus
  } catch (e) {
    if ((e as Error).message !== 'cancel') throw e
  }
}

async function handleResetPassword(row: UserInfo) {
  await ElMessageBox.confirm(
    `确定要重置「${row.username}」的密码吗？`,
    '提示',
    { type: 'warning' },
  ).catch(() => null) ?? Promise.reject(new Error('cancel'))
  try {
    const resp = await resetPassword(row.userType, row.id)
    await ElMessageBox.alert(
      `新密码：${resp.newPassword}\n请妥善保管，刷新后无法再次查看。`,
      '密码已重置',
      { type: 'success' },
    )
  } catch (e) {
    if ((e as Error).message !== 'cancel') throw e
  }
}

async function handleDelete(row: UserInfo) {
  await ElMessageBox.confirm(
    `确定要删除「${row.username}」吗？此操作不可恢复。`,
    '危险操作',
    { type: 'error' },
  ).catch(() => null) ?? Promise.reject(new Error('cancel'))
  try {
    await deleteUser(row.userType, row.id)
    ElMessage.success('删除成功')
    loadData()
  } catch (e) {
    if ((e as Error).message !== 'cancel') throw e
  }
}

function handleCreate() {
  editingUser.value = null
  formDialogVisible.value = true
}

function handleEdit(row: UserInfo) {
  editingUser.value = row
  formDialogVisible.value = true
}

async function handleFormSubmit(data: UserFormReq) {
  try {
    // 如果有密码，按开关决定是否 RSA 加密
    const payload: UserFormReq = { ...data }
    if (payload.password && payload.password.length > 0) {
      payload.password = await encryptPassword(payload.password)
    }
    if (editingUser.value) {
      // 编辑：不带 username / password（password 为空表示不改）
      await updateUser(editingUser.value.userType, editingUser.value.id, {
        ...payload,
        username: undefined,  // 后端忽略
      })
      ElMessage.success('更新成功')
    } else {
      // 创建
      await createUser(payload)
      ElMessage.success('创建成功')
    }
    formDialogVisible.value = false
    loadData()
  } catch {
    // 拦截器已提示
  }
}

const tabLabel = () => activeTab.value === 'ADMIN' ? '管理员' : '客户端用户'

onMounted(loadData)
</script>

<template>
  <div class="user-mgmt">
    <el-card shadow="hover">
      <el-tabs v-model="activeTab" class="user-tabs">
        <el-tab-pane label="管理员 (ADMIN)" name="ADMIN" />
        <el-tab-pane label="客户端用户 (CLIENT)" name="CLIENT" />
      </el-tabs>

      <div class="toolbar">
        <el-input
          v-model="keyword"
          placeholder="搜索用户名 / 昵称 / 邮箱"
          :prefix-icon="Search"
          clearable
          style="width: 280px"
          @keyup.enter="handleSearch"
        />
        <el-select
          v-model="statusFilter"
          placeholder="状态"
          clearable
          style="width: 120px"
        >
          <el-option label="启用" :value="1" />
          <el-option label="禁用" :value="0" />
        </el-select>
        <el-button type="primary" :icon="Search" @click="handleSearch">搜索</el-button>
        <el-button :icon="Refresh" @click="handleReset">重置</el-button>
        <el-button type="success" :icon="Plus" @click="handleCreate">
          新建{{ tabLabel() }}
        </el-button>
      </div>

      <el-table v-loading="loading" :data="users" border stripe>
        <el-table-column prop="id" label="ID" width="70" />
        <el-table-column prop="username" label="用户名" width="120" />
        <el-table-column prop="nickname" label="昵称" width="120" />
        <el-table-column prop="email" label="邮箱" min-width="180" show-overflow-tooltip />
        <el-table-column label="角色" min-width="160">
          <template #default="{ row }">
            <el-tag
              v-for="r in (row.roles || [])"
              :key="r"
              size="small"
              style="margin-right: 4px"
            >
              {{ r }}
            </el-tag>
            <span v-if="!row.roles || row.roles.length === 0" class="muted">-</span>
          </template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="80">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'danger'" size="small">
              {{ row.status === 1 ? '启用' : '禁用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="lastLoginTime" label="最后登录" width="170">
          <template #default="{ row }">
            <span v-if="row.lastLoginTime" class="muted">{{ row.lastLoginTime }}</span>
            <span v-else class="muted">从未</span>
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="注册时间" width="170" />
        <el-table-column label="操作" width="280" fixed="right">
          <template #default="{ row }">
            <el-button size="small" :icon="Edit" @click="handleEdit(row)">
              编辑
            </el-button>
            <el-button
              size="small"
              :type="row.status === 1 ? 'warning' : 'success'"
              @click="handleToggleStatus(row)"
            >
              {{ row.status === 1 ? '禁用' : '启用' }}
            </el-button>
            <el-button size="small" :icon="Key" @click="handleResetPassword(row)">
              重置密码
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

    <UserFormDialog
      v-model="formDialogVisible"
      :editing="editingUser"
      :default-user-type="activeTab"
      @submit="handleFormSubmit"
    />
  </div>
</template>

<style scoped>
.user-tabs {
  margin-bottom: 16px;
}
.toolbar {
  display: flex;
  gap: 12px;
  margin-bottom: 16px;
}
.muted {
  color: #909399;
  font-size: 12px;
}
</style>

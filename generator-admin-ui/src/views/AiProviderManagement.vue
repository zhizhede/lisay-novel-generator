<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Connection,
  Edit,
  Plus,
  Refresh,
  Search,
} from '@element-plus/icons-vue'
import {
  createProvider,
  deleteProvider,
  type AiProviderFormReq,
  type AiProviderVO,
  getProvider,
  pageProviders,
  updateProvider,
  updateProviderStatus,
} from '@/api/ai-admin'

// ──── 列表 ────
const loading = ref(false)
const keyword = ref('')
const providers = ref<AiProviderVO[]>([])
const total = ref(0)
const pageNum = ref(1)
const pageSize = ref(10)

async function loadList() {
  loading.value = true
  try {
    const page = await pageProviders(keyword.value, pageNum.value, pageSize.value)
    providers.value = page.records
    total.value = page.total
  } finally {
    loading.value = false
  }
}

function onSearch() {
  pageNum.value = 1
  loadList()
}

function onPageChange(p: { pageNum: number; pageSize: number }) {
  pageNum.value = p.pageNum
  pageSize.value = p.pageSize
  loadList()
}

// ──── 表单弹窗 ────
const dialogVisible = ref(false)
const editing = ref<AiProviderVO | null>(null)
const formRef = ref()
const form = reactive<AiProviderFormReq>({
  providerCode: '',
  baseUrl: '',
  apiKey: '',
  defaultModel: '',
  timeoutMillis: 60000,
  status: 1,
  remark: '',
})

const rules = {
  providerCode: [
    { required: true, message: 'Code 不能为空', trigger: 'blur' },
    { pattern: /^[a-z0-9_-]{2,50}$/, message: '2-50 字符，小写字母/数字/_/-', trigger: 'blur' },
  ],
  baseUrl: [
    { required: true, message: 'Base URL 不能为空', trigger: 'blur' },
    { pattern: /^https?:\/\/.+/, message: '必须以 http(s):// 开头', trigger: 'blur' },
  ],
}

function resetForm() {
  Object.assign(form, {
    providerCode: '',
    baseUrl: '',
    apiKey: '',
    defaultModel: '',
    timeoutMillis: 60000,
    status: 1,
    remark: '',
  })
  editing.value = null
}

function openCreate() {
  resetForm()
  dialogVisible.value = true
}

async function openEdit(p: AiProviderVO) {
  resetForm()
  const full = await getProvider(p.providerCode)
  editing.value = full
  form.providerCode = full.providerCode
  form.baseUrl = full.baseUrl
  form.defaultModel = full.defaultModel ?? ''
  form.timeoutMillis = full.timeoutMillis ?? 60000
  form.status = full.status
  form.remark = full.remark ?? ''
  form.apiKey = '' // 编辑时永远留空=不改；后端会跳过
  dialogVisible.value = true
}

async function handleSubmit() {
  await formRef.value?.validate()
  if (editing.value) {
    await updateProvider(editing.value.providerCode, form)
    ElMessage.success('更新成功')
  } else {
    await createProvider(form)
    ElMessage.success('创建成功')
  }
  dialogVisible.value = false
  loadList()
}

// ──── 启停 ────
async function toggleStatus(p: AiProviderVO) {
  const next = p.status === 1 ? 0 : 1
  await updateProviderStatus(p.providerCode, next)
  ElMessage.success(next === 1 ? '已启用' : '已禁用')
  loadList()
}

// ──── 删除 ────
async function handleDelete(p: AiProviderVO) {
  await ElMessageBox.confirm(
    `确认删除 Provider "${p.providerCode}" 吗？（引用此 Provider 的 Model 将无法调用）`,
    '删除确认',
    { type: 'warning' },
  )
  await deleteProvider(p.providerCode)
  ElMessage.success('删除成功')
  loadList()
}

onMounted(loadList)
</script>

<template>
  <div class="ai-provider-mgmt">
    <el-card>
      <template #header>
        <div class="toolbar">
          <span>AI Provider 管理</span>
          <el-button type="primary" :icon="Plus" @click="openCreate">
            新建全局 Provider
          </el-button>
        </div>
      </template>

      <!-- 搜索 -->
      <div class="filter">
        <el-input
          v-model="keyword"
          placeholder="搜索 providerCode / baseUrl"
          clearable
          style="width: 280px"
          :prefix-icon="Search"
          @keyup.enter="onSearch"
        />
        <el-button type="primary" :icon="Search" @click="onSearch">搜索</el-button>
        <el-button :icon="Refresh" @click="loadList">刷新</el-button>
      </div>

      <!-- 表格 -->
      <el-table :data="providers" v-loading="loading" stripe border>
        <el-table-column prop="id" label="ID" width="70" />
        <el-table-column prop="providerCode" label="Code" min-width="120" />
        <el-table-column prop="baseUrl" label="Base URL" min-width="220" show-overflow-tooltip />
        <el-table-column prop="defaultModel" label="默认 Model" min-width="120" />
        <el-table-column label="API Key" min-width="160">
          <template #default="{ row }">
            <code v-if="row.apiKey">{{ row.apiKey }}</code>
            <span v-else class="muted">—</span>
          </template>
        </el-table-column>
        <el-table-column prop="timeoutMillis" label="超时(ms)" width="100" />
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-switch
              :model-value="row.status === 1"
              :before-change="() => {
                toggleStatus(row)
                return false
              }"
            />
          </template>
        </el-table-column>
        <el-table-column label="归属" width="100">
          <template #default>
            <el-tag type="warning" size="small">系统公共</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="updateTime" label="更新时间" width="170" />
        <el-table-column label="操作" width="200" fixed="right">
          <template #default="{ row }">
            <el-button size="small" :icon="Edit" @click="openEdit(row)">编辑</el-button>
            <el-button size="small" type="danger" @click="handleDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination
        class="pager"
        background
        layout="total, prev, pager, next, sizes"
        :total="total"
        :current-page="pageNum"
        :page-size="pageSize"
        :page-sizes="[10, 20, 50]"
        @current-change="(p: number) => onPageChange({ pageNum: p, pageSize: pageSize })"
        @size-change="(s: number) => onPageChange({ pageNum: 1, pageSize: s })"
      />
    </el-card>

    <!-- 表单弹窗 -->
    <el-dialog
      v-model="dialogVisible"
      class="nsg-dialog"
      :title="editing ? `编辑 Provider #${editing.id}` : '新建全局 Provider'"
      width="640px"
      :close-on-click-modal="false"
      append-to-body
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="120px">
        <el-form-item label="Code" prop="providerCode">
          <el-input
            v-model="form.providerCode"
            :disabled="!!editing"
            placeholder="openai / deepseek / dashscope ..."
          />
        </el-form-item>
        <el-form-item label="Base URL" prop="baseUrl">
          <el-input v-model="form.baseUrl" placeholder="https://api.openai.com/v1" />
        </el-form-item>
        <el-form-item label="API Key" prop="apiKey">
          <el-input
            v-model="form.apiKey"
            :placeholder="editing ? '留空=不改（当前已脱敏）' : '明文 apiKey'"
            show-password
          />
        </el-form-item>
        <el-form-item label="默认 Model">
          <el-input v-model="form.defaultModel" placeholder="可选" />
        </el-form-item>
        <el-form-item label="超时(ms)">
          <el-input-number v-model="form.timeoutMillis" :min="1000" :max="300000" :step="1000" />
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="form.status" :active-value="1" :inactive-value="0" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" @click="handleSubmit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.ai-provider-mgmt {
  max-width: 1280px;
  margin: 0 auto;
}
.toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.filter {
  display: flex;
  gap: 12px;
  margin-bottom: 16px;
}
.muted {
  color: #909399;
  font-size: 12px;
}
.pager {
  margin-top: 16px;
  justify-content: flex-end;
}
code {
  font-family: 'Courier New', monospace;
  background: #f5f7fa;
  padding: 2px 6px;
  border-radius: 3px;
  font-size: 12px;
}
</style>
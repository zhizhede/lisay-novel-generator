<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  Cpu,
  Edit,
  Plus,
  Refresh,
  Search,
  VideoPlay,
} from '@element-plus/icons-vue'
import {
  createModel,
  deleteModel,
  type AiModelFormReq,
  type AiModelVO,
  type AiProviderVO,
  type ConnectivityTestResultVO,
  getModel,
  listAllEnabledProviders,
  pageModels,
  reloadAiConfig,
  testModel,
  updateModel,
  updateModelStatus,
} from '@/api/ai-admin'

// ──── 列表 ────
const loading = ref(false)
const keyword = ref('')
const models = ref<AiModelVO[]>([])
const total = ref(0)
const pageNum = ref(1)
const pageSize = ref(10)

async function loadList() {
  loading.value = true
  try {
    const page = await pageModels(keyword.value, pageNum.value, pageSize.value)
    models.value = page.records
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

// ──── Provider 下拉 ────
const providers = ref<AiProviderVO[]>([])

async function loadProviders() {
  providers.value = await listAllEnabledProviders()
}

// ──── 表单弹窗 ────
const dialogVisible = ref(false)
const editing = ref<AiModelVO | null>(null)
const formRef = ref()
const form = reactive<AiModelFormReq>({
  modelCode: '',
  modelName: '',
  providerCode: '',
  modelType: 'CHAT',
  maxTokens: 4096,
  priority: 100,
  status: 1,
  isDefault: false,
  remark: '',
})

const rules = {
  modelCode: [
    { required: true, message: 'Code 不能为空', trigger: 'blur' },
    { pattern: /^[a-zA-Z0-9._-]{2,64}$/, message: '2-64 字符', trigger: 'blur' },
  ],
  modelName: [{ required: true, message: '名称不能为空', trigger: 'blur' }],
  providerCode: [{ required: true, message: '请选择 Provider', trigger: 'change' }],
  modelType: [{ required: true, message: '请选择类型', trigger: 'change' }],
}

function resetForm() {
  Object.assign(form, {
    modelCode: '',
    modelName: '',
    providerCode: '',
    modelType: 'CHAT',
    maxTokens: 4096,
    priority: 100,
    status: 1,
    isDefault: false,
    remark: '',
  })
  editing.value = null
}

function openCreate() {
  resetForm()
  loadProviders()
  dialogVisible.value = true
}

async function openEdit(m: AiModelVO) {
  resetForm()
  loadProviders()
  const full = await getModel(m.modelCode)
  editing.value = full
  form.modelCode = full.modelCode
  form.modelName = full.modelName
  form.providerCode = full.providerCode
  form.modelType = full.modelType
  form.maxTokens = full.maxTokens ?? 4096
  form.priority = full.priority ?? 100
  form.status = full.status
  form.isDefault = full.isDefault
  form.remark = full.remark ?? ''
  dialogVisible.value = true
}

async function handleSubmit() {
  await formRef.value?.validate()
  if (editing.value) {
    await updateModel(editing.value.modelCode, form)
    ElMessage.success('更新成功，建议点列表行「测试」验证连通性')
  } else {
    await createModel(form)
    ElMessage.success('创建成功，建议点列表行「测试」验证连通性')
  }
  dialogVisible.value = false
  loadList()
}

// ──── 启停 ────
async function toggleStatus(m: AiModelVO) {
  const next = m.status === 1 ? 0 : 1
  await updateModelStatus(m.modelCode, next)
  ElMessage.success(next === 1 ? '已启用' : '已禁用')
  loadList()
}

// ──── 删除 ────
async function handleDelete(m: AiModelVO) {
  await ElMessageBox.confirm(`确认删除 Model "${m.modelCode}" 吗？`, '删除确认', {
    type: 'warning',
  })
  await deleteModel(m.modelCode)
  ElMessage.success('删除成功')
  loadList()
}

// ──── 连通性测试 ────
const testDialogVisible = ref(false)
const testResult = ref<ConnectivityTestResultVO | null>(null)
const testLoading = ref(false)

async function handleTest(m: AiModelVO) {
  testDialogVisible.value = true
  testResult.value = null
  testLoading.value = true
  try {
    testResult.value = await testModel(m.id)
  } finally {
    testLoading.value = false
  }
}

// ──── reload ────
async function handleReload() {
  await ElMessageBox.confirm('全量 reload 会清空 ModelRouter 内存索引并重新加载，确认吗？', 'reload', {
    type: 'warning',
  })
  await reloadAiConfig()
  ElMessage.success('reload 完成')
  loadList()
}

onMounted(loadList)
</script>

<template>
  <div class="ai-model-mgmt">
    <el-card>
      <template #header>
        <div class="toolbar">
          <span>AI Model 管理</span>
          <div>
            <el-button type="primary" :icon="Plus" @click="openCreate">新建全局 Model</el-button>
            <el-button :icon="Refresh" @click="handleReload">全量 Reload</el-button>
          </div>
        </div>
      </template>

      <!-- 搜索 -->
      <div class="filter">
        <el-input
          v-model="keyword"
          placeholder="搜索 modelCode / modelName"
          clearable
          style="width: 280px"
          :prefix-icon="Search"
          @keyup.enter="onSearch"
        />
        <el-button type="primary" :icon="Search" @click="onSearch">搜索</el-button>
        <el-button :icon="Refresh" @click="loadList">刷新</el-button>
      </div>

      <!-- 表格 -->
      <el-table :data="models" v-loading="loading" stripe border>
        <el-table-column prop="id" label="ID" width="70" />
        <el-table-column prop="modelCode" label="Code" min-width="140" />
        <el-table-column prop="modelName" label="名称" min-width="140" />
        <el-table-column prop="providerCode" label="Provider" min-width="120" />
        <el-table-column label="类型" width="100">
          <template #default="{ row }">
            <el-tag size="small">{{ row.modelType }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="priority" label="优先级" width="80" />
        <el-table-column prop="maxTokens" label="maxTokens" width="100" />
        <el-table-column label="默认" width="80">
          <template #default="{ row }">
            <el-tag v-if="row.isDefault" type="success" size="small">默认</el-tag>
            <span v-else class="muted">—</span>
          </template>
        </el-table-column>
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
        <el-table-column prop="updateTime" label="更新时间" width="170" />
        <el-table-column label="操作" width="280" fixed="right">
          <template #default="{ row }">
            <el-button size="small" :icon="Edit" @click="openEdit(row)">编辑</el-button>
            <el-button
              size="small"
              :icon="VideoPlay"
              type="success"
              :loading="testLoading"
              @click="handleTest(row)"
            >测试</el-button>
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
      :title="editing ? `编辑 Model #${editing.id}` : '新建全局 Model'"
      width="640px"
      :close-on-click-modal="false"
      append-to-body
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="120px">
        <el-form-item label="Code" prop="modelCode">
          <el-input
            v-model="form.modelCode"
            :disabled="!!editing"
            placeholder="上游 API 真实模型名，如 MiniMax-Text-01"
          />
          <span class="hint">必须填上游 API 真实模型名（非简称），否则调用返回 400 unknown model。保存后可点列表行「测试」验证。</span>
        </el-form-item>
        <el-form-item label="名称" prop="modelName">
          <el-input v-model="form.modelName" />
        </el-form-item>
        <el-form-item label="Provider" prop="providerCode">
          <el-select v-model="form.providerCode" filterable placeholder="选择全局 Provider">
            <el-option
              v-for="p in providers"
              :key="p.id"
              :label="`${p.providerCode} (${p.baseUrl})`"
              :value="p.providerCode"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="类型" prop="modelType">
          <el-select v-model="form.modelType">
            <el-option label="CHAT" value="CHAT" />
            <el-option label="EMBED" value="EMBED" />
            <el-option label="RERANK" value="RERANK" />
            <el-option label="VISION" value="VISION" />
          </el-select>
        </el-form-item>
        <el-form-item label="maxTokens">
          <el-input-number v-model="form.maxTokens" :min="1" :max="200000" :step="256" />
        </el-form-item>
        <el-form-item label="优先级">
          <el-input-number v-model="form.priority" :min="1" :max="1000" />
        </el-form-item>
        <el-form-item label="默认">
          <el-switch v-model="form.isDefault" />
          <span class="hint">仅同类型唯一；新建时会与已有默认冲突时由后端拦截</span>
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

    <!-- 连通性测试结果弹窗 -->
    <el-dialog v-model="testDialogVisible" class="nsg-dialog" title="连通性测试结果" width="640px" append-to-body>
      <div v-loading="testLoading">
        <el-alert
          v-if="testResult?.success"
          type="success"
          :closable="false"
          show-icon
        >
          测试成功 — 耗时 {{ testResult.latencyMillis }}ms · HTTP {{ testResult.httpStatus }}
        </el-alert>
        <el-alert
          v-else-if="testResult"
          type="error"
          :closable="false"
          show-icon
        >
          测试失败 — HTTP {{ testResult.httpStatus || '-' }} · {{ testResult.errorMessage || '未知错误' }}
        </el-alert>
      </div>
      <template v-if="testResult?.responseSnippet">
        <div class="snippet-title">响应片段</div>
        <pre class="snippet">{{ testResult.responseSnippet }}</pre>
      </template>
      <div class="snippet-meta" v-if="testResult">
        <el-descriptions :column="1" size="small" border>
          <el-descriptions-item label="模型">{{ testResult.usedModelCode }}</el-descriptions-item>
          <el-descriptions-item label="Provider">{{ testResult.usedProviderCode }}</el-descriptions-item>
          <el-descriptions-item label="测试时间">{{ testResult.testedAt }}</el-descriptions-item>
        </el-descriptions>
      </div>
      <template #footer>
        <el-button @click="testDialogVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.ai-model-mgmt {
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
.hint {
  margin-left: 12px;
  color: #909399;
  font-size: 12px;
}
.snippet-title {
  margin-top: 16px;
  margin-bottom: 6px;
  font-size: 13px;
  font-weight: 600;
}
.snippet {
  margin: 0;
  padding: 12px;
  background: #1f2d3d;
  color: #e6e23c;
  border-radius: 4px;
  font-family: 'Courier New', monospace;
  font-size: 12px;
  max-height: 200px;
  overflow: auto;
  white-space: pre-wrap;
  word-break: break-all;
}
.snippet-meta {
  margin-top: 16px;
}
</style>
<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Delete, Edit, Plus, VideoPlay } from '@element-plus/icons-vue'
import { useUserStore } from '@/stores/user'
import LoginGuide from '@/components/LoginGuide.vue'
import {
  createMyModel,
  createMyProvider,
  deleteMyModel,
  deleteMyProvider,
  type AiModelFormReq,
  type AiModelVO,
  type AiProviderFormReq,
  type AiProviderVO,
  type ConnectivityTestResultVO,
  listMyModels,
  listMyProviders,
  testMyModel,
  updateMyModel,
  updateMyProvider,
} from '@/api/my-ai-config'

const userStore = useUserStore()
// 「我的 AI 配置」是用户私有数据，匿名展示登录引导
const isLoggedIn = computed(() => userStore.isLoggedIn())

const loading = ref(false)
const providers = ref<AiProviderVO[]>([])
const models = ref<AiModelVO[]>([])

const globalProviders = computed(() => providers.value.filter((p) => p.scopeType === 0))
const privateProviders = computed(() => providers.value.filter((p) => p.scopeType === 1))
const globalModels = computed(() => models.value.filter((m) => m.scopeType === 0))
const privateModels = computed(() => models.value.filter((m) => m.scopeType === 1))

async function loadAll() {
  loading.value = true
  try {
    const [p, m] = await Promise.all([listMyProviders(), listMyModels()])
    providers.value = p
    models.value = m
  } finally {
    loading.value = false
  }
}

// ──── Model 弹窗 ────
const modelDialogVisible = ref(false)
const editingModel = ref<AiModelVO | null>(null)
const modelFormRef = ref()
const modelForm = reactive<AiModelFormReq>({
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

const modelRules = {
  modelCode: [
    { required: true, message: 'Code 不能为空', trigger: 'blur' },
    { pattern: /^[a-zA-Z0-9._-]{2,64}$/, message: '2-64 字符', trigger: 'blur' },
  ],
  modelName: [{ required: true, message: '名称不能为空', trigger: 'blur' }],
  providerCode: [{ required: true, message: '请选择 Provider', trigger: 'change' }],
  modelType: [{ required: true, message: '请选择类型', trigger: 'change' }],
}

function resetModelForm() {
  Object.assign(modelForm, {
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
  editingModel.value = null
}

function openCreateModel() {
  resetModelForm()
  modelDialogVisible.value = true
}

function openEditModel(m: AiModelVO) {
  resetModelForm()
  editingModel.value = m
  modelForm.modelCode = m.modelCode
  modelForm.modelName = m.modelName
  modelForm.providerCode = m.providerCode
  modelForm.modelType = m.modelType
  modelForm.maxTokens = m.maxTokens ?? 4096
  modelForm.priority = m.priority ?? 100
  modelForm.status = m.status
  modelForm.isDefault = false // 私有永远 false
  modelForm.remark = m.remark ?? ''
  modelDialogVisible.value = true
}

async function submitModel() {
  await modelFormRef.value?.validate()
  // 私有 model 强制 isDefault=false（前端保险）
  modelForm.isDefault = false
  if (editingModel.value) {
    await updateMyModel(editingModel.value.modelCode, modelForm)
    ElMessage.success('更新成功')
  } else {
    await createMyModel(modelForm)
    ElMessage.success('创建成功')
  }
  modelDialogVisible.value = false
  loadAll()
}

async function deleteModel(m: AiModelVO) {
  await ElMessageBox.confirm(`确认删除私有 Model "${m.modelCode}" 吗？`, '删除', {
    type: 'warning',
  })
  await deleteMyModel(m.modelCode)
  ElMessage.success('删除成功')
  loadAll()
}

// ──── Provider 弹窗 ────
const providerDialogVisible = ref(false)
const editingProvider = ref<AiProviderVO | null>(null)
const providerFormRef = ref()
const providerForm = reactive<AiProviderFormReq>({
  providerCode: '',
  baseUrl: '',
  apiKey: '',
  defaultModel: '',
  timeoutMillis: 60000,
  status: 1,
  remark: '',
})

const providerRules = {
  providerCode: [
    { required: true, message: 'Code 不能为空', trigger: 'blur' },
    { pattern: /^[a-z0-9_-]{2,50}$/, message: '2-50 字符', trigger: 'blur' },
  ],
  baseUrl: [
    { required: true, message: 'Base URL 不能为空', trigger: 'blur' },
    { pattern: /^https?:\/\/.+/, message: '必须以 http(s):// 开头', trigger: 'blur' },
  ],
}

function resetProviderForm() {
  Object.assign(providerForm, {
    providerCode: '',
    baseUrl: '',
    apiKey: '',
    defaultModel: '',
    timeoutMillis: 60000,
    status: 1,
    remark: '',
  })
  editingProvider.value = null
}

function openCreateProvider() {
  resetProviderForm()
  providerDialogVisible.value = true
}

function openEditProvider(p: AiProviderVO) {
  resetProviderForm()
  editingProvider.value = p
  providerForm.providerCode = p.providerCode
  providerForm.baseUrl = p.baseUrl
  providerForm.defaultModel = p.defaultModel ?? ''
  providerForm.timeoutMillis = p.timeoutMillis ?? 60000
  providerForm.status = p.status
  providerForm.remark = p.remark ?? ''
  providerForm.apiKey = '' // 编辑永远留空=不改
  providerDialogVisible.value = true
}

async function submitProvider() {
  await providerFormRef.value?.validate()
    if (editingProvider.value) {
    // 编辑时若 apiKey 留空，从 payload 删除（避免后端误以为要清空）。
    // 必须拷贝成普通对象再 delete：reactive() 包装的对象在 TS 看来字段是 required 的
    const payload: Record<string, unknown> = { ...providerForm }
    if (!payload.apiKey) {
      delete payload.apiKey
    }
    await updateMyProvider(editingProvider.value.providerCode, payload as AiProviderFormReq)
    ElMessage.success('更新成功')
  } else {
    await createMyProvider(providerForm)
    ElMessage.success('创建成功')
  }
  providerDialogVisible.value = false
  loadAll()
}

async function deleteProvider(p: AiProviderVO) {
  await ElMessageBox.confirm(
    `确认删除私有 Provider "${p.providerCode}" 吗？引用它的 Model 将无法调用。`,
    '删除',
    { type: 'warning' },
  )
  await deleteMyProvider(p.providerCode)
  ElMessage.success('删除成功')
  loadAll()
}

// ──── 连通性测试 ────
const testDialogVisible = ref(false)
const testResult = ref<ConnectivityTestResultVO | null>(null)
const testLoading = ref(false)

async function runTest(m: AiModelVO) {
  testDialogVisible.value = true
  testResult.value = null
  testLoading.value = true
  try {
    testResult.value = await testMyModel(m.id)
  } finally {
    testLoading.value = false
  }
}

onMounted(() => {
  if (isLoggedIn.value) loadAll()
})
</script>

<template>
  <div class="my-ai-config">
    <LoginGuide v-if="!isLoggedIn" />
    <template v-else>
    <el-tabs>
      <el-tab-pane label="我的模型">
        <el-card>
          <template #header>
            <div class="card-header">
              <span>模型列表</span>
              <el-button type="primary" :icon="Plus" @click="openCreateModel">
                新建私有 Model
              </el-button>
            </div>
          </template>

          <el-alert type="info" :closable="false" class="block-tip" show-icon>
            以下为系统公共模型，所有用户可见可用，但不可编辑/测试。
          </el-alert>
          <el-table :data="globalModels" v-loading="loading" stripe border>
            <el-table-column prop="modelCode" label="Code" min-width="140" />
            <el-table-column prop="modelName" label="名称" min-width="140" />
            <el-table-column prop="providerCode" label="Provider" min-width="120" />
            <el-table-column label="类型" width="90">
              <template #default="{ row }">
                <el-tag size="small">{{ row.modelType }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="priority" label="优先级" width="80" />
            <el-table-column label="状态" width="80">
              <template #default="{ row }">
                <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">
                  {{ row.status === 1 ? '启用' : '禁用' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="归属" width="100">
              <template #default>
                <el-tag type="warning" size="small">系统公共</el-tag>
              </template>
            </el-table-column>
          </el-table>

          <el-divider />

          <el-alert type="success" :closable="false" class="block-tip" show-icon>
            以下为你创建的私有模型，仅你本人可编辑、测试、调用。
          </el-alert>
          <el-table :data="privateModels" v-loading="loading" stripe border>
            <el-table-column prop="modelCode" label="Code" min-width="140" />
            <el-table-column prop="modelName" label="名称" min-width="140" />
            <el-table-column prop="providerCode" label="Provider" min-width="120" />
            <el-table-column label="类型" width="90">
              <template #default="{ row }">
                <el-tag size="small">{{ row.modelType }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="priority" label="优先级" width="80" />
            <el-table-column prop="maxTokens" label="maxTokens" width="100" />
            <el-table-column label="状态" width="80">
              <template #default="{ row }">
                <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">
                  {{ row.status === 1 ? '启用' : '禁用' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="归属" width="100">
              <template #default>
                <el-tag size="small" type="success">我的私有</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="280" fixed="right">
              <template #default="{ row }">
                <el-button size="small" :icon="Edit" @click="openEditModel(row)">编辑</el-button>
                <el-button
                  size="small"
                  :icon="VideoPlay"
                  type="success"
                  :loading="testLoading"
                  @click="runTest(row)"
                >测试</el-button>
                <el-button size="small" :icon="Delete" type="danger" @click="deleteModel(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
          <div v-if="!privateModels.length" class="empty-tip">
            你还没有创建私有模型，点击右上角「新建私有 Model」开始。
          </div>
        </el-card>
      </el-tab-pane>

      <el-tab-pane label="我的 Provider">
        <el-card>
          <template #header>
            <div class="card-header">
              <span>服务商管理</span>
              <el-button type="primary" :icon="Plus" @click="openCreateProvider">
                新建私有 Provider
              </el-button>
            </div>
          </template>

          <el-alert type="info" :closable="false" class="block-tip" show-icon>
            以下为系统公共服务商，所有用户可见可用，但不可编辑/删除。
          </el-alert>
          <el-table :data="globalProviders" v-loading="loading" stripe border>
            <el-table-column prop="providerCode" label="Code" min-width="120" />
            <el-table-column prop="baseUrl" label="Base URL" min-width="220" show-overflow-tooltip />
            <el-table-column prop="defaultModel" label="默认 Model" min-width="120" />
            <el-table-column label="API Key" min-width="140">
              <template #default="{ row }">
                <code v-if="row.apiKey">{{ row.apiKey }}</code>
                <span v-else class="muted">—</span>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="80">
              <template #default="{ row }">
                <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">
                  {{ row.status === 1 ? '启用' : '禁用' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="归属" width="100">
              <template #default>
                <el-tag type="warning" size="small">系统公共</el-tag>
              </template>
            </el-table-column>
          </el-table>

          <el-divider />

          <el-alert type="success" :closable="false" class="block-tip" show-icon>
            以下为你创建的私有服务商，可用于你的私有 Model。
          </el-alert>
          <el-table :data="privateProviders" v-loading="loading" stripe border>
            <el-table-column prop="providerCode" label="Code" min-width="120" />
            <el-table-column prop="baseUrl" label="Base URL" min-width="220" show-overflow-tooltip />
            <el-table-column prop="defaultModel" label="默认 Model" min-width="120" />
            <el-table-column label="API Key" min-width="140">
              <template #default="{ row }">
                <code v-if="row.apiKey">{{ row.apiKey }}</code>
                <span v-else class="muted">—</span>
              </template>
            </el-table-column>
            <el-table-column prop="timeoutMillis" label="超时(ms)" width="100" />
            <el-table-column label="状态" width="80">
              <template #default="{ row }">
                <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">
                  {{ row.status === 1 ? '启用' : '禁用' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="归属" width="100">
              <template #default>
                <el-tag size="small" type="success">我的私有</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="200" fixed="right">
              <template #default="{ row }">
                <el-button size="small" :icon="Edit" @click="openEditProvider(row)">编辑</el-button>
                <el-button size="small" :icon="Delete" type="danger" @click="deleteProvider(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
          <div v-if="!privateProviders.length" class="empty-tip">
            你还没有创建私有 Provider，点击右上角「新建私有 Provider」开始。
          </div>
        </el-card>
      </el-tab-pane>
    </el-tabs>

    <!-- Model 弹窗 -->
    <el-dialog
      v-model="modelDialogVisible"
      class="nsg-dialog"
      :title="editingModel ? `编辑私有 Model #${editingModel.id}` : '新建私有 Model'"
      width="640px"
      :close-on-click-modal="false"
      append-to-body
    >
      <el-form ref="modelFormRef" :model="modelForm" :rules="modelRules" label-width="120px">
        <el-form-item label="Code" prop="modelCode">
          <el-input v-model="modelForm.modelCode" :disabled="!!editingModel" />
        </el-form-item>
        <el-form-item label="名称" prop="modelName">
          <el-input v-model="modelForm.modelName" />
        </el-form-item>
        <el-form-item label="Provider" prop="providerCode">
          <el-select v-model="modelForm.providerCode" filterable placeholder="选全局或自己的私有 Provider">
            <el-option-group label="系统公共">
              <el-option
                v-for="p in globalProviders"
                :key="`g-${p.id}`"
                :label="`${p.providerCode} (${p.baseUrl})`"
                :value="p.providerCode"
              />
            </el-option-group>
            <el-option-group v-if="privateProviders.length" label="我的私有">
              <el-option
                v-for="p in privateProviders"
                :key="`p-${p.id}`"
                :label="`${p.providerCode} (${p.baseUrl})`"
                :value="p.providerCode"
              />
            </el-option-group>
          </el-select>
        </el-form-item>
        <el-form-item label="类型" prop="modelType">
          <el-select v-model="modelForm.modelType">
            <el-option label="CHAT" value="CHAT" />
            <el-option label="EMBED" value="EMBED" />
            <el-option label="RERANK" value="RERANK" />
            <el-option label="VISION" value="VISION" />
          </el-select>
        </el-form-item>
        <el-form-item label="maxTokens">
          <el-input-number v-model="modelForm.maxTokens" :min="1" :max="200000" :step="256" />
        </el-form-item>
        <el-form-item label="优先级">
          <el-input-number v-model="modelForm.priority" :min="1" :max="1000" />
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="modelForm.status" :active-value="1" :inactive-value="0" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="modelForm.remark" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="modelDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="submitModel">保存</el-button>
      </template>
    </el-dialog>

    <!-- Provider 弹窗 -->
    <el-dialog
      v-model="providerDialogVisible"
      class="nsg-dialog"
      :title="editingProvider ? `编辑私有 Provider #${editingProvider.id}` : '新建私有 Provider'"
      width="640px"
      :close-on-click-modal="false"
      append-to-body
    >
      <el-form ref="providerFormRef" :model="providerForm" :rules="providerRules" label-width="120px">
        <el-form-item label="Code" prop="providerCode">
          <el-input v-model="providerForm.providerCode" :disabled="!!editingProvider" placeholder="openai / deepseek ..." />
        </el-form-item>
        <el-form-item label="Base URL" prop="baseUrl">
          <el-input v-model="providerForm.baseUrl" placeholder="https://api.openai.com/v1" />
        </el-form-item>
        <el-form-item label="API Key" prop="apiKey">
          <el-input
            v-model="providerForm.apiKey"
            show-password
            :placeholder="editingProvider ? '留空=不改' : '明文 apiKey'"
          />
          <div class="hint">仅你本人可见，明文保存（P2.5 会加密）。</div>
        </el-form-item>
        <el-form-item label="默认 Model">
          <el-input v-model="providerForm.defaultModel" placeholder="可选" />
        </el-form-item>
        <el-form-item label="超时(ms)">
          <el-input-number v-model="providerForm.timeoutMillis" :min="1000" :max="300000" :step="1000" />
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="providerForm.status" :active-value="1" :inactive-value="0" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="providerForm.remark" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="providerDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="submitProvider">保存</el-button>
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
    </template>
  </div>
</template>

<style scoped>
.my-ai-config {
  max-width: 1280px;
  margin: 0 auto;
}
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.block-tip {
  margin-bottom: 12px;
}
.empty-tip {
  margin-top: 12px;
  color: #909399;
  font-size: 13px;
  text-align: center;
  padding: 24px 0;
}
.muted {
  color: #909399;
  font-size: 12px;
}
.hint {
  margin-top: 4px;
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
code {
  font-family: 'Courier New', monospace;
  background: #f5f7fa;
  padding: 2px 6px;
  border-radius: 3px;
  font-size: 12px;
}
</style>
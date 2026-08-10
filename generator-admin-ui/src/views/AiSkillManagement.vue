<!--
  Skill 库（系统提示词库）管理页。

  对应后端 SkillAdminController：
    GET    /api/admin/ai/skill/codes        列出所有 code（轻量）
    GET    /api/admin/ai/skill/{code}       详情（含 content）
    PUT    /api/admin/ai/skill/{code}       更新（带乐观锁 cacheVersion）
    POST   /api/admin/ai/skill/reload       热 reload（清空内存重新加载 DB）
    GET    /api/admin/ai/skill/{code}/audit 审计历史

  业务价值：
    Skill 是 LLM Prompt 的"前置系统提示词 / 指令模板"。
    在 AI 对话实验室 / 章节生成 / 角色档案生成前会自动注入对应的 Skill。
    这里可以集中编辑 Skill，按场景调优（不需要重启）。
-->
<template>
  <div class="skill-mgmt">
    <el-card>
      <template #header>
        <div class="toolbar">
          <div>
            <span class="title">Skill 库（系统提示词管理）</span>
            <el-tag class="status-tag" :type="registryLoaded ? 'success' : 'info'" size="small">
              {{ registryLoaded ? `已加载 ${totalCount} 个` : '未加载' }}
            </el-tag>
          </div>
          <div class="toolbar-right">
            <el-input
              v-model="keyword"
              placeholder="搜索 code / name"
              clearable
              style="width: 240px"
              :prefix-icon="Search"
              @keyup.enter="onSearch"
            />
            <el-button type="primary" :icon="Search" @click="onSearch">搜索</el-button>
            <el-button :icon="Refresh" @click="loadList">刷新列表</el-button>
            <el-button type="warning" :icon="Loading" @click="handleReload">热 Reload</el-button>
          </div>
        </div>
      </template>

      <el-table :data="filteredList" v-loading="loading" stripe border>
        <el-table-column prop="code" label="Code" min-width="200" />
        <el-table-column prop="name" label="名称" min-width="200" />
        <el-table-column label="Scope" width="100">
          <template #default="{ row }">
            <el-tag size="small">{{ row.scope ?? 'GLOBAL' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="version" label="版本" width="80" />
        <el-table-column label="启用" width="80">
          <template #default="{ row }">
            <el-tag v-if="row.enabled" type="success" size="small">ON</el-tag>
            <el-tag v-else type="info" size="small">OFF</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="description" label="描述" show-overflow-tooltip min-width="200" />
        <el-table-column label="操作" width="240" fixed="right">
          <template #default="{ row }">
            <el-button size="small" :icon="Edit" @click="openEdit(row)">编辑</el-button>
            <el-button size="small" :icon="View" @click="openAudit(row)">审计</el-button>
            <el-button size="small" :icon="Copy" @click="copyCode(row)">复制 Code</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="footer-hint">
        <el-text size="small" type="info">
          Skill 内容为 LLM 系统提示词，修改后需点击"热 Reload"才会立即生效（默认下一次 reload 时生效）。
          内容大小建议 &lt; 16 KB。
        </el-text>
      </div>
    </el-card>

    <!-- 编辑弹窗 -->
    <el-dialog
      v-model="editDialogVisible"
      class="nsg-dialog"
      :title="`编辑 Skill · ${editing?.code ?? ''}`"
      width="880px"
      :close-on-click-modal="false"
      append-to-body
    >
      <el-form v-if="editing" :model="editForm" label-position="top" v-loading="editLoading">
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="名称">
              <el-input v-model="editForm.name" />
            </el-form-item>
          </el-col>
          <el-col :span="6">
            <el-form-item label="启用">
              <el-switch v-model="editForm.enabled" />
            </el-form-item>
          </el-col>
          <el-col :span="6">
            <el-form-item label="乐观锁版本">
              <el-input-number v-model="editForm.cacheVersion" :min="0" :step="1" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="描述">
          <el-input v-model="editForm.description" maxlength="200" show-word-limit />
        </el-form-item>
        <el-form-item label="Tags（逗号分隔）">
          <el-input v-model="tagsInput" placeholder="novel,character,outline" />
        </el-form-item>
        <el-form-item label="Content（系统提示词正文）">
          <el-input
            v-model="editForm.content"
            type="textarea"
            :rows="18"
            maxlength="64000"
            show-word-limit
            placeholder="在这里编辑 Skill 的正文内容，将作为 LLM 的 system 消息传入。"
          />
          <div class="content-stats">
            <span>{{ editForm.content.length }} / 64000 字符</span>
            <span>{{ lineCount }} 行</span>
            <el-text size="small" type="info">修改后请到顶部点"热 Reload"使其他在线客户端立即生效</el-text>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="editLoading" @click="handleSave">保存</el-button>
      </template>
    </el-dialog>

    <!-- 审计弹窗 -->
    <el-dialog
      v-model="auditDialogVisible"
      class="nsg-dialog"
      :title="`审计 · ${auditCode}`"
      width="880px"
      append-to-body
    >
      <div v-loading="auditLoading">
        <el-table v-if="auditList.length" :data="auditList" stripe size="small">
          <el-table-column prop="operatedAt" label="时间" width="170" />
          <el-table-column prop="operator" label="操作人" width="120" />
          <el-table-column prop="action" label="动作" width="120">
            <template #default="{ row }">
              <el-tag size="small">{{ row.action }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="remark" label="备注" show-overflow-tooltip />
          <el-table-column label="差异" width="80">
            <template #default="{ row }">
              <el-button
                v-if="row.beforeContent && row.afterContent"
                size="small"
                text
                type="primary"
                @click="showDiff(row)"
              >查看</el-button>
              <span v-else class="muted">—</span>
            </template>
          </el-table-column>
        </el-table>
        <el-empty v-else description="暂无审计记录" />
      </div>
      <template #footer>
        <el-button @click="auditDialogVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <!-- Diff 弹窗 -->
    <el-dialog v-model="diffDialogVisible" class="nsg-dialog" title="内容变更 Diff" width="880px" append-to-body>
      <div v-loading="false" class="diff-container">
        <h4>变更前</h4>
        <pre class="diff-block">{{ diffBefore }}</pre>
        <h4>变更后</h4>
        <pre class="diff-block">{{ diffAfter }}</pre>
      </div>
      <template #footer>
        <el-button @click="diffDialogVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Copy, Edit, Loading, Refresh, Search, View } from '@element-plus/icons-vue'
import {
  getSkill,
  getSkillAudit,
  listSkillCodes,
  reloadSkills,
  updateSkill,
  type AiSkillAuditVO,
  type AiSkillCodeVO,
  type AiSkillDetailVO,
  type AiSkillUpdateForm,
} from '@/api/skill'

const keyword = ref('')
const skillList = ref<AiSkillCodeVO[]>([])
const loading = ref(false)
const registryLoaded = computed(() => skillList.value.length > 0)

const filteredList = computed(() => {
  if (!keyword.value.trim()) return skillList.value
  const k = keyword.value.toLowerCase()
  return skillList.value.filter(
    (s) => s.code.toLowerCase().includes(k) || (s.name ?? '').toLowerCase().includes(k),
  )
})

const totalCount = computed(() => skillList.value.length)

async function loadList() {
  loading.value = true
  try {
    const res: any = await listSkillCodes()
    skillList.value = Array.isArray(res) ? res : (res?.data ?? [])
  } catch (e: any) {
    ElMessage.error('加载 Skill 列表失败：' + (e?.message ?? e))
    skillList.value = []
  } finally {
    loading.value = false
  }
}

function onSearch() {
  /* 触发 computed 重新计算 */
}

async function handleReload() {
  try {
    await ElMessageBox.confirm(
      '热 Reload 会清空 SkillRegistry 内存索引并从 DB 重新加载，确认吗？',
      'reload',
      { type: 'warning' },
    )
    await reloadSkills()
    ElMessage.success('reload 完成')
    loadList()
  } catch {
    /* 用户取消 */
  }
}

function copyCode(row: AiSkillCodeVO) {
  navigator.clipboard.writeText(row.code).then(
    () => ElMessage.success('已复制：' + row.code),
    () => ElMessage.error('复制失败'),
  )
}

// ──────────── 编辑 ────────────

const editDialogVisible = ref(false)
const editLoading = ref(false)
const editing = ref<AiSkillCodeVO | null>(null)
const editForm = ref<AiSkillUpdateForm>({
  name: '',
  content: '',
  enabled: true,
  cacheVersion: 0,
  description: '',
})
const tagsInput = ref('')

const lineCount = computed(() => (editForm.value.content?.split('\n').length ?? 0))

async function openEdit(row: AiSkillCodeVO) {
  editDialogVisible.value = true
  editLoading.value = true
  try {
    const res: any = await getSkill(row.code)
    const detail: AiSkillDetailVO = res?.data ?? res
    editing.value = row
    editForm.value = {
      name: detail.name,
      content: detail.content,
      enabled: detail.enabled,
      cacheVersion: detail.cacheVersion ?? detail.version ?? 0,
      description: detail.description ?? '',
      tags: detail.tags ?? [],
    }
    tagsInput.value = (detail.tags ?? []).join(',')
  } catch (e: any) {
    ElMessage.error('加载 Skill 详情失败：' + (e?.message ?? e))
    editDialogVisible.value = false
  } finally {
    editLoading.value = false
  }
}

async function handleSave() {
  if (!editing.value) return
  if (!editForm.value.content?.trim()) {
    ElMessage.warning('Content 不能为空')
    return
  }
  editLoading.value = true
  try {
    const payload: AiSkillUpdateForm = {
      ...editForm.value,
      tags: tagsInput.value
        .split(',')
        .map((t) => t.trim())
        .filter(Boolean),
    }
    await updateSkill(editing.value.code, payload)
    ElMessage.success('保存成功')
    editDialogVisible.value = false
    loadList()
  } catch (e: any) {
    ElMessage.error('保存失败：' + (e?.message ?? e))
  } finally {
    editLoading.value = false
  }
}

// ──────────── 审计 ────────────

const auditDialogVisible = ref(false)
const auditLoading = ref(false)
const auditCode = ref('')
const auditList = ref<AiSkillAuditVO[]>([])

async function openAudit(row: AiSkillCodeVO) {
  auditDialogVisible.value = true
  auditCode.value = row.code
  auditLoading.value = true
  try {
    const res: any = await getSkillAudit(row.code)
    auditList.value = res?.data ?? res ?? []
  } catch (e: any) {
    ElMessage.error('加载审计失败：' + (e?.message ?? e))
    auditList.value = []
  } finally {
    auditLoading.value = false
  }
}

// ──────────── Diff ────────────

const diffDialogVisible = ref(false)
const diffBefore = ref('')
const diffAfter = ref('')

function showDiff(row: AiSkillAuditVO) {
  diffBefore.value = row.beforeContent ?? ''
  diffAfter.value = row.afterContent ?? ''
  diffDialogVisible.value = true
}

onMounted(loadList)
</script>

<style scoped>
.skill-mgmt {
  max-width: 1280px;
  margin: 0 auto;
}
.toolbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.title {
  font-size: 16px;
  font-weight: 600;
  margin-right: 12px;
}
.status-tag {
  vertical-align: middle;
}
.toolbar-right {
  display: flex;
  gap: 8px;
  align-items: center;
}
.footer-hint {
  margin-top: 12px;
}
.content-stats {
  display: flex;
  gap: 16px;
  margin-top: 6px;
  color: #909399;
  font-size: 12px;
}
.muted {
  color: #909399;
}
.diff-container h4 {
  margin: 12px 0 6px;
  color: #303133;
}
.diff-block {
  margin: 0;
  padding: 12px;
  background: #f5f7fa;
  border-radius: 4px;
  font-family: 'Courier New', monospace;
  font-size: 12px;
  max-height: 360px;
  overflow: auto;
  white-space: pre-wrap;
}
</style>
<!--
  模板库管理页。

  对应后端资源：
    src/main/resources/schema/character-profile/v1-{full,simple,lite,layer1..5}.json

  当前为前端静态扫描（Vite import.meta.glob 内联 JSON）。
  后续若后端提供 GET /api/admin/template/list 端点，可改为远端调用。

  业务价值：
    "模板化生成"工作流的"骨架模板"集合。每个骨架定义了 LLM 输出应该
    遵循的 JSON Schema（字段、数组、嵌套关系）。配合 Skill 完成"提示词
    + 骨架 → LLM → 结构化 JSON" 流程。

  页面能力：
    1) 按 category（角色档案 / 世界观 / 项目档案）筛选
    2) 显示字段数（统计 leaf 字段数）
    3) 详情抽屉：展示完整 JSON（带搜索高亮）
    4) 复制 JSON / 复制 code
    5) 一键生成：把当前模板 code 预填到 TemplateGenerateDialog
-->
<template>
  <div class="tpl-page">
    <el-card>
      <template #header>
        <div class="toolbar">
          <span class="title">模板库（Skeleton 骨架管理）</span>
          <div class="toolbar-right">
            <el-radio-group v-model="filterCategory" size="default">
              <el-radio-button value="">全部（{{ allTemplates.length }}）</el-radio-button>
              <el-radio-button value="character-profile">
                角色档案（{{ countByCategory.characterProfile }}）
              </el-radio-button>
              <el-radio-button value="worldview">世界观（{{ countByCategory.worldview }}）</el-radio-button>
              <el-radio-button value="project">项目档案（{{ countByCategory.project }}）</el-radio-button>
            </el-radio-group>
            <el-input
              v-model="keyword"
              placeholder="搜索 code / name"
              clearable
              style="width: 240px"
              :prefix-icon="Search"
            />
          </div>
        </div>
      </template>

      <el-table :data="displayed" stripe border>
        <el-table-column prop="code" label="Code" min-width="220" />
        <el-table-column prop="name" label="名称" min-width="200" />
        <el-table-column label="分类" width="120">
          <template #default="{ row }">
            <el-tag :type="categoryTagType(row.category)" size="small">{{ categoryLabel(row.category) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="变体" width="100">
          <template #default="{ row }">
            <el-tag size="small">{{ row.variant.toUpperCase() }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="fieldCount" label="字段数" width="100" sortable />
        <el-table-column prop="content" label="预览" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="preview">{{ previewOf(row.content) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="320" fixed="right">
          <template #default="{ row }">
            <el-button size="small" :icon="View" @click="openView(row)">查看 JSON</el-button>
            <el-button size="small" :icon="Copy" @click="copyJson(row)">复制</el-button>
            <el-button size="small" :icon="Copy" @click="copyCode(row)">复制 Code</el-button>
            <el-button size="small" type="primary" :icon="MagicStick" @click="openGenerate(row)">
              用此模板生成
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="footer-hint">
        <el-text size="small" type="info">
          模板来源：{@code src/main/resources/schema/}（构建时由 Vite 内联）。
          后续若需要后端管理，请实现
          {@code GET /api/admin/template/list · POST /api/admin/template/{code} · DELETE /api/admin/template/{code}}。
        </el-text>
      </div>
    </el-card>

    <!-- 详情抽屉 -->
    <el-drawer
      v-model="drawerVisible"
      :title="`模板详情 · ${activeTemplate?.code ?? ''}`"
      size="60%"
      direction="rtl"
    >
      <div v-if="activeTemplate" class="drawer-body">
        <el-descriptions :column="2" border>
          <el-descriptions-item label="Code">{{ activeTemplate.code }}</el-descriptions-item>
          <el-descriptions-item label="名称">{{ activeTemplate.name }}</el-descriptions-item>
          <el-descriptions-item label="分类">
            <el-tag size="small">{{ categoryLabel(activeTemplate.category) }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="变体">{{ activeTemplate.variant.toUpperCase() }}</el-descriptions-item>
          <el-descriptions-item label="字段数">{{ activeTemplate.fieldCount }}</el-descriptions-item>
          <el-descriptions-item label="大小">{{ activeTemplate.content.length }} 字符</el-descriptions-item>
        </el-descriptions>
        <h4>JSON 内容</h4>
        <el-input
          v-model="activeTemplate.content"
          type="textarea"
          :rows="22"
          readonly
          class="json-viewer"
        />
      </div>
    </el-drawer>

    <!-- 用此模板生成（直接打开 TemplateGenerateDialog） -->
    <TemplateGenerateDialog
      v-if="generateDialogVisible"
      v-model="generateDialogVisible"
      :kind="generateKind"
      :target-id="generateTargetId"
      :preset-skill-code="generatePresetSkill"
      @success="onGenerateSuccess"
    />
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Copy, MagicStick, Search, View } from '@element-plus/icons-vue'
import TemplateGenerateDialog from '@/components/TemplateGenerateDialog.vue'
import { listTemplates, type TemplateItem } from '@/api/template'

// ──────────── 数据 ────────────

const allTemplates = ref<TemplateItem[]>(listTemplates())
const keyword = ref('')
const filterCategory = ref<'' | TemplateItem['category']>('')

const countByCategory = computed(() => {
  const map = { 'character-profile': 0, worldview: 0, project: 0 } as Record<
    TemplateItem['category'],
    number
  >
  for (const t of allTemplates.value) map[t.category]++
  return {
    characterProfile: map['character-profile'],
    worldview: map.worldview,
    project: map.project,
  }
})

const displayed = computed(() => {
  let list = allTemplates.value
  if (filterCategory.value) list = list.filter((t) => t.category === filterCategory.value)
  if (keyword.value.trim()) {
    const k = keyword.value.toLowerCase()
    list = list.filter(
      (t) =>
        t.code.toLowerCase().includes(k) ||
        t.name.toLowerCase().includes(k),
    )
  }
  return list
})

// ──────────── 展示辅助 ────────────

function categoryLabel(c: TemplateItem['category']): string {
  return { 'character-profile': '角色档案', worldview: '世界观', project: '项目档案' }[c]
}
function categoryTagType(c: TemplateItem['category']): 'primary' | 'success' | 'warning' {
  return (
    { 'character-profile': 'primary', worldview: 'success', project: 'warning' } as const
  )[c]
}
function previewOf(content: string): string {
  return content.length > 80 ? content.slice(0, 80) + '…' : content
}

// ──────────── 抽屉 ────────────

const drawerVisible = ref(false)
const activeTemplate = ref<TemplateItem | null>(null)

function openView(t: TemplateItem) {
  activeTemplate.value = t
  drawerVisible.value = true
}

// ──────────── 复制 ────────────

function copyJson(t: TemplateItem) {
  navigator.clipboard.writeText(t.content).then(
    () => ElMessage.success('JSON 已复制'),
    () => ElMessage.error('复制失败'),
  )
}
function copyCode(t: TemplateItem) {
  navigator.clipboard.writeText(t.code).then(
    () => ElMessage.success('Code 已复制：' + t.code),
    () => ElMessage.error('复制失败'),
  )
}

// ──────────── 用此模板生成 ────────────

const generateDialogVisible = ref(false)
const generateKind = ref<'character-profile' | 'outline' | 'chapter-outline' | 'chapter' | 'material'>(
  'character-profile',
)
const generateTargetId = ref<number | null>(null)
const generatePresetSkill = ref<string>('')

function openGenerate(t: TemplateItem) {
  // 根据模板 category 推断生成类型
  switch (t.category) {
    case 'character-profile':
      generateKind.value = 'character-profile'
      break
    case 'worldview':
      // 世界观素材：用 material 生成
      generateKind.value = 'material'
      break
    case 'project':
      generateKind.value = 'outline'
      break
  }
  // 这里需要一个真实的 targetId；演示用 0 触发占位提示
  generateTargetId.value = 0
  generatePresetSkill.value = '' // 由用户选择
  generateDialogVisible.value = true
  ElMessage.info(`已为你预选模板：${t.code}（请选择 Skill + 输入主题后开始生成）`)
}

function onGenerateSuccess(payload: { content: string; meta?: Record<string, unknown> }) {
  // 把生成结果落到 localStorage（或后端），便于后续在其他页面看到
  const cache = JSON.parse(localStorage.getItem('__template_gen_history') ?? '[]')
  cache.unshift({
    at: new Date().toISOString(),
    kind: generateKind.value,
    template: activeTemplate.value?.code,
    content: payload.content,
    meta: payload.meta,
  })
  localStorage.setItem('__template_gen_history', JSON.stringify(cache.slice(0, 20)))
}
</script>

<style scoped>
.tpl-page {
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
}
.toolbar-right {
  display: flex;
  gap: 12px;
  align-items: center;
}
.preview {
  color: #909399;
  font-family: 'Courier New', monospace;
  font-size: 12px;
}
.footer-hint {
  margin-top: 12px;
}
.drawer-body h4 {
  margin: 12px 0 6px;
}
.json-viewer :deep(textarea) {
  font-family: 'Courier New', monospace;
  font-size: 12px;
  background: #f5f7fa;
}
</style>
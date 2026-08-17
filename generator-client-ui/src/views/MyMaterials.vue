<template>
  <div class="my-materials-page">
    <LoginGuide v-if="!isLoggedIn" />
    <template v-else>
    <MyEntityList
      ref="listRef"
      title="素材库（我的素材）"
      :fetcher="listMyMaterials"
      :columns="[
        { prop: 'title', label: '素材名', width: 220, tooltip: true },
        { prop: 'type', label: '类型', width: 120 },
        { prop: 'projectId', label: '所属项目', width: 100 },
        { prop: 'keywords', label: '关键词', tooltip: true },
        { prop: 'visibility', label: '可见性', width: 90 },
        { prop: 'status', label: '状态', width: 80 },
      ]"
      :generatable="true"
      :addable="true"
      :editable="true"
      :deletable="true"
      @view="onView"
      @add="openCreate"
      @edit="openEdit"
      @delete="onDelete"
      @generate="onGenerate"
    />

    <MyEntityEditDialog
      ref="dialogRef"
      v-model="dialogVisible"
      :title="dialogTitle"
      :mode="dialogMode"
      :fields="fields"
      :initial="dialogInitial"
      :width="'760px'"
      @submit="onSubmit"
    />

    <MyEntityDetailDialog
      v-model="detailVisible"
      title="素材详情"
      :row="detailRow"
    />

    <TemplateGenerateDialog
      v-if="genVisible"
      v-model="genVisible"
      kind="material"
      :target-id="genTargetId"
      @success="onGenerateSuccess"
    />
    </template>
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useUserStore } from '@/stores/user'
import MyEntityList from '@/components/MyEntityList.vue'
import MyEntityEditDialog, { type FieldSchema } from '@/components/MyEntityEditDialog.vue'
import MyEntityDetailDialog from '@/components/MyEntityDetailDialog.vue'
import TemplateGenerateDialog from '@/components/TemplateGenerateDialog.vue'
import LoginGuide from '@/components/LoginGuide.vue'
import {
  listMyMaterials,
  createMyMaterial,
  updateMyMaterial,
  deleteMyMaterial,
} from '@/api/my-novel'

const userStore = useUserStore()
// 5 库依赖个人历史数据，匿名展示登录引导
const isLoggedIn = computed(() => userStore.isLoggedIn())

const listRef = ref<InstanceType<typeof MyEntityList>>()
const dialogRef = ref<InstanceType<typeof MyEntityEditDialog>>()
const dialogVisible = ref(false)
const dialogMode = ref<'create' | 'edit'>('create')
const editingId = ref<number | null>(null)
const dialogInitial = ref<Record<string, any>>({})

// 详情弹窗（B-2 修复：append-to-body 已确保居中）
const detailVisible = ref(false)
const detailRow = ref<Record<string, any> | null>(null)

const genVisible = ref(false)
const genTargetId = ref<number | null>(null)

// 后端 NovelMaterialDO.type 枚举（与 init-200-material-tables.sql 对齐）：
// CHARACTER/SCENE/PLOT/FORESHADOW/WORLDBUILDING/DIALOGUE/QUOTE/SETTING/ITEM/MAGIC_SCROLL/WEAPON
// 之前前端用 CATEGORY_OPTIONS（SETTING/WORLDBUILDING/PLOT/DIALOGUE/ITEM/REFERENCE/NOTE）
// 是错误的：① 字段名后端叫 type 不是 category ② 枚举值错配（REFERENCE/NOTE 不在 DO 中）
const TYPE_OPTIONS = [
  { value: 'CHARACTER', label: '角色档案' },
  { value: 'SCENE', label: '场景' },
  { value: 'PLOT', label: '剧情片段' },
  { value: 'FORESHADOW', label: '伏笔' },
  { value: 'WORLDBUILDING', label: '世界观' },
  { value: 'DIALOGUE', label: '对白' },
  { value: 'QUOTE', label: '引用' },
  { value: 'SETTING', label: '设定' },
  { value: 'ITEM', label: '物品' },
  { value: 'MAGIC_SCROLL', label: '魔法卷轴' },
  { value: 'WEAPON', label: '武器' },
]

const SOURCE_TYPE_OPTIONS = [
  { value: 'MANUAL', label: '手动录入' },
  { value: 'AI_GENERATE', label: 'AI 生成' },
  { value: 'NOVEL_PARSE', label: '小说解析' },
  { value: 'IMPORT', label: '外部导入' },
]

const VISIBILITY_OPTIONS = [
  { value: 0, label: '私有' },
  { value: 1, label: '项目内可见' },
  { value: 2, label: '公开' },
]

// 自动生成业务 code：MAT- + 13 位时间戳（与后端 partial unique index WHERE deleted=0 兼容）
function generateCode(): string {
  const ts = Date.now().toString(36).toUpperCase()
  const rand = Math.floor(Math.random() * 1296).toString(36).toUpperCase().padStart(3, '0')
  return `MAT-${ts}${rand}`
}

// Bug 3 修复：payload / keywords 改为 textarea 控件（普通文本），
// 后端 NovelMaterialService 会自动做 JSON 包装：自然文本 → `{"text": "..."}`，
// 多关键词（逗号分隔）→ `JSON.stringify(["k1", "k2"])`。
const fields = [
  { name: 'code', label: '素材编码', type: 'input', required: true, maxLength: 64, placeholder: '留空将自动生成（MAT-XXXXX）', tooltip: '业务唯一编码，不可重复' },
  { name: 'title', label: '素材名', type: 'input', required: true, maxLength: 256 },
  { name: 'type', label: '素材类型', type: 'select', options: TYPE_OPTIONS, required: true },
  { name: 'projectId', label: '所属项目 ID', type: 'number', min: 1, placeholder: '可选' },
  { name: 'summary', label: '简短描述', type: 'textarea', maxLength: 500, rows: 2, placeholder: '一句话说明这个素材的用途（可选）' },
  { name: 'sourceType', label: '来源类型', type: 'select', options: SOURCE_TYPE_OPTIONS, defaultValue: 'MANUAL' },
  { name: 'sourceRef', label: '来源引用', type: 'input', maxLength: 256, placeholder: '如：本地路径 / URL / 解析任务 ID' },
  { name: 'visibility', label: '可见性', type: 'select', options: VISIBILITY_OPTIONS, defaultValue: 1 },
  { name: 'keywords', label: '关键词（逗号分隔）', type: 'textarea', maxLength: 1000, rows: 2, placeholder: '如：奇幻, 主角, 主线（自动转 JSON 数组）' },
  { name: 'payload', label: '素材内容（自然文本）', type: 'textarea', maxLength: 20000, rows: 8, placeholder: '直接写文字即可，后端自动包成 JSON' },
] satisfies FieldSchema[]

const dialogTitle = computed(() =>
  dialogMode.value === 'create' ? '新建素材' : `编辑素材 #${editingId.value}`
)

function onView(row: any) {
  detailRow.value = { ...row }
  detailVisible.value = true
}

function onGenerate(row: any) {
  genTargetId.value = row.id
  genVisible.value = true
}

function onGenerateSuccess(payload: { content: string }) {
  ElMessage.success(`素材生成成功（${payload.content.length} 字符）`)
  listRef.value?.reload?.()
}

function openCreate() {
  dialogMode.value = 'create'
  editingId.value = null
  dialogInitial.value = {
    code: generateCode(),
    title: '',
    type: 'SETTING',
    projectId: null,
    sourceType: 'MANUAL',
    visibility: 1,
  }
  dialogVisible.value = true
}

function openEdit(row: any) {
  dialogMode.value = 'edit'
  editingId.value = row.id
  const initial: Record<string, any> = { ...row }
  if (initial.payload && typeof initial.payload !== 'string') {
    initial.payload = JSON.stringify(initial.payload, null, 2)
  }
  if (initial.keywords && typeof initial.keywords !== 'string') {
    initial.keywords = JSON.stringify(initial.keywords, null, 2)
  }
  dialogInitial.value = initial
  dialogVisible.value = true
}

async function onDelete(row: any) {
  try {
    await ElMessageBox.confirm(
      `确定删除素材「${row.title}」？`,
      '删除确认',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await deleteMyMaterial(row.id)
    ElMessage.success('素材已删除')
    listRef.value?.reload?.()
  } catch (e: any) {
    ElMessage.error(`删除失败：${e?.message ?? '未知错误'}`)
  }
}

async function onSubmit(form: Record<string, any>) {
  dialogRef.value?.setSubmitting(true)
  try {
    const payload: Record<string, any> = { ...form }
    // code 留空时自动生成（编辑模式下保留原值即可）
    if (!payload.code) {
      payload.code = generateCode()
    }
    if (typeof payload.payload === 'string' && payload.payload.trim()) {
      try { payload.payload = JSON.parse(payload.payload) }
      catch { /* 校验已兜底 */ }
    }
    if (typeof payload.keywords === 'string' && payload.keywords.trim()) {
      try { payload.keywords = JSON.parse(payload.keywords) }
      catch { /* 校验已兜底 */ }
    }
    // projectId 留空字符串转 null
    if (payload.projectId === '' || payload.projectId === undefined) {
      payload.projectId = null
    }
    if (dialogMode.value === 'create') {
      await createMyMaterial(payload)
      ElMessage.success('素材创建成功')
    } else if (editingId.value != null) {
      await updateMyMaterial(editingId.value, payload)
      ElMessage.success('素材保存成功')
    }
    dialogRef.value?.close()
    listRef.value?.reload?.()
  } catch (e: any) {
    ElMessage.error(`操作失败：${e?.message ?? '未知错误'}`)
    dialogRef.value?.setSubmitting(false)
  }
}
</script>

<style scoped>
.my-materials-page {
  padding: 16px;
}
</style>
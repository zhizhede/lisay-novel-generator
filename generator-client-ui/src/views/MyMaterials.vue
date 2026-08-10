<template>
  <div class="my-materials-page">
    <MyEntityList
      ref="listRef"
      title="素材库（我的素材）"
      :fetcher="listMyMaterials"
      :columns="[
        { prop: 'title', label: '素材名', width: 220, tooltip: true },
        { prop: 'category', label: '分类', width: 140 },
        { prop: 'mime', label: '类型', width: 120 },
        { prop: 'projectId', label: '所属项目', width: 100 },
        { prop: 'keywords', label: '关键词', tooltip: true },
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
      :width="'720px'"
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
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import MyEntityList from '@/components/MyEntityList.vue'
import MyEntityEditDialog, { type FieldSchema } from '@/components/MyEntityEditDialog.vue'
import MyEntityDetailDialog from '@/components/MyEntityDetailDialog.vue'
import TemplateGenerateDialog from '@/components/TemplateGenerateDialog.vue'
import {
  listMyMaterials,
  createMyMaterial,
  updateMyMaterial,
  deleteMyMaterial,
} from '@/api/my-novel'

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

const CATEGORY_OPTIONS = [
  { value: 'SETTING', label: '设定' },
  { value: 'WORLDBUILDING', label: '世界观' },
  { value: 'PLOT', label: '剧情' },
  { value: 'DIALOGUE', label: '对白' },
  { value: 'ITEM', label: '物品' },
  { value: 'REFERENCE', label: '参考资料' },
  { value: 'NOTE', label: '笔记' },
]

// Bug 3 修复：payload / keywords 改为 textarea 控件（普通文本），
// 后端 NovelMaterialService 会自动做 JSON 包装：自然文本 → `{"text": "..."}`，
// 多关键词（逗号分隔）→ `JSON.stringify(["k1", "k2"])`。
const fields = [
  { name: 'title', label: '素材名', type: 'input', required: true, maxLength: 256 },
  { name: 'category', label: '分类', type: 'select', options: CATEGORY_OPTIONS, required: true },
  { name: 'projectId', label: '所属项目 ID', type: 'number', min: 1, placeholder: '可选' },
  { name: 'mime', label: 'MIME 类型', type: 'input', maxLength: 64, placeholder: '如：text/plain、application/json' },
  { name: 'sourceUrl', label: '来源 URL', type: 'input', maxLength: 512, placeholder: '可选' },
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
    title: '',
    category: 'NOTE',
    projectId: null,
    mime: 'text/plain',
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
    if (typeof payload.payload === 'string' && payload.payload.trim()) {
      try { payload.payload = JSON.parse(payload.payload) }
      catch { /* 校验已兜底 */ }
    }
    if (typeof payload.keywords === 'string' && payload.keywords.trim()) {
      try { payload.keywords = JSON.parse(payload.keywords) }
      catch { /* 校验已兜底 */ }
    }
    if (dialogMode.value === 'create') {
      await createMyMaterial(payload)
      ElMessage.success('素材创建成功')
    } else if (editingId.value != null) {
      await updateMyMaterial(editingId.value, { ...form })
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
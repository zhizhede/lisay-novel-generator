<template>
  <div class="my-outlines-page">
    <MyEntityList
      ref="listRef"
      title="大纲库（我的大纲）"
      :fetcher="listMyOutlines"
      :columns="[
        { prop: 'title', label: '大纲标题', width: 220, tooltip: true },
        { prop: 'projectId', label: '所属项目', width: 100 },
        { prop: 'volumeId', label: '所属卷', width: 100 },
        { prop: 'structureType', label: '结构类型', width: 120 },
        { prop: 'summary', label: '概述', tooltip: true },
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

    <TemplateGenerateDialog
      v-if="genVisible"
      v-model="genVisible"
      kind="outline"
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
import TemplateGenerateDialog from '@/components/TemplateGenerateDialog.vue'
import {
  listMyOutlines,
  createMyOutline,
  updateMyOutline,
  deleteMyOutline,
} from '@/api/my-novel'

const listRef = ref<InstanceType<typeof MyEntityList>>()
const dialogRef = ref<InstanceType<typeof MyEntityEditDialog>>()
const dialogVisible = ref(false)
const dialogMode = ref<'create' | 'edit'>('create')
const editingId = ref<number | null>(null)
const dialogInitial = ref<Record<string, any>>({})

// 详情弹窗（B-2 修复）
const detailVisible = ref(false)
const detailRow = ref<Record<string, any> | null>(null)

const genVisible = ref(false)
const genTargetId = ref<number | null>(null)

const STRUCTURE_TYPES = [
  { value: 'THREE_ACT', label: '三幕结构' },
  { value: 'HERO_JOURNEY', label: '英雄之旅' },
  { value: 'FOUR_BEAT', label: '四拍结构' },
  { value: 'BEAT_SHEET', label: '节拍表' },
  { value: 'CHAPTER_OUTLINE', label: '章节细纲' },
  { value: 'FREE', label: '自由结构' },
]

const fields = [
  { name: 'title', label: '大纲标题', type: 'input', required: true, maxLength: 256, placeholder: '请输入大纲标题' },
  { name: 'projectId', label: '所属项目 ID', type: 'number', min: 1, required: true },
  { name: 'volumeId', label: '所属卷 ID', type: 'number', min: 1, placeholder: '可选：所属卷 ID' },
  { name: 'parentOutlineId', label: '父大纲 ID', type: 'number', min: 1, placeholder: '可选：树形结构父节点' },
  { name: 'structureType', label: '结构类型', type: 'select', options: STRUCTURE_TYPES, required: true },
  { name: 'summary', label: '大纲概述', type: 'textarea', maxLength: 4000, rows: 4 },
  { name: 'plotBeats', label: '关键节拍（JSON）', type: 'json', rows: 6, placeholder: '[{"beat":"开端","note":"..."}, ...]' },
  { name: 'keyNodes', label: '关键节点（JSON）', type: 'json', rows: 4, placeholder: '[{"name":"高潮","chapter":50}]' },
] satisfies FieldSchema[]

const dialogTitle = computed(() =>
  dialogMode.value === 'create' ? '新建大纲' : `编辑大纲 #${editingId.value}`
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
  ElMessage.success(`大纲生成成功（${payload.content.length} 字符）`)
  listRef.value?.reload?.()
}

function openCreate() {
  dialogMode.value = 'create'
  editingId.value = null
  dialogInitial.value = {
    title: '',
    projectId: null,
    structureType: 'FREE',
    summary: '',
  }
  dialogVisible.value = true
}

function openEdit(row: any) {
  dialogMode.value = 'edit'
  editingId.value = row.id
  // JSONB 字段要 stringify 以便 JSON 控件回填
  const initial: Record<string, any> = { ...row }
  if (initial.plotBeats && typeof initial.plotBeats !== 'string') {
    initial.plotBeats = JSON.stringify(initial.plotBeats, null, 2)
  }
  if (initial.keyNodes && typeof initial.keyNodes !== 'string') {
    initial.keyNodes = JSON.stringify(initial.keyNodes, null, 2)
  }
  dialogInitial.value = initial
  dialogVisible.value = true
}

async function onDelete(row: any) {
  try {
    await ElMessageBox.confirm(
      `确定删除大纲「${row.title}」？此操作不可恢复。`,
      '删除确认',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await deleteMyOutline(row.id)
    ElMessage.success(`已删除大纲「${row.title}」`)
    listRef.value?.reload?.()
  } catch (e: any) {
    ElMessage.error(`删除失败：${e?.message ?? '未知错误'}`)
  }
}

async function onSubmit(form: Record<string, any>) {
  dialogRef.value?.setSubmitting(true)
  try {
    // JSON 字段反序列化
    const payload: Record<string, any> = { ...form }
    if (typeof payload.plotBeats === 'string' && payload.plotBeats.trim()) {
      try { payload.plotBeats = JSON.parse(payload.plotBeats) }
      catch { /* form 校验已拦截，仅兜底 */ }
    }
    if (typeof payload.keyNodes === 'string' && payload.keyNodes.trim()) {
      try { payload.keyNodes = JSON.parse(payload.keyNodes) }
      catch { /* form 校验已拦截，仅兜底 */ }
    }
    if (dialogMode.value === 'create') {
      await createMyOutline(payload)
      ElMessage.success('大纲创建成功')
    } else if (editingId.value != null) {
      await updateMyOutline(editingId.value, payload)
      ElMessage.success('大纲保存成功')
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
.my-outlines-page {
  padding: 16px;
}
</style>
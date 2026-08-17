<template>
  <div class="my-outlines-page">
    <LoginGuide v-if="!isLoggedIn" />
    <template v-else>
    <MyEntityList
      ref="listRef"
      title="大纲库（我的大纲）"
      :fetcher="listMyOutlines"
      :columns="[
        { prop: 'title', label: '大纲标题', width: 220, tooltip: true },
        { prop: 'projectId', label: '所属项目', width: 100 },
        { prop: 'structureType', label: '结构类型', width: 100 },
        { prop: 'totalChapters', label: '总章节数', width: 100 },
        { prop: 'totalVolumes', label: '总卷数', width: 90 },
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
    </template>
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useUserStore } from '@/stores/user'
import MyEntityList from '@/components/MyEntityList.vue'
import MyEntityEditDialog, { type FieldSchema } from '@/components/MyEntityEditDialog.vue'
import TemplateGenerateDialog from '@/components/TemplateGenerateDialog.vue'
import LoginGuide from '@/components/LoginGuide.vue'
import {
  listMyOutlines,
  createMyOutline,
  updateMyOutline,
  deleteMyOutline,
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

const genVisible = ref(false)
const genTargetId = ref<number | null>(null)

// 修复：与后端 NovelOutlineCreateFormReq@Pattern(regexp = "tree|flat") 对齐
// 旧值（THREE_ACT/HERO_JOURNEY/...）提交后会被 jakarta.validation 拦截报 400
const STRUCTURE_TYPES = [
  { value: 'tree', label: '树形（卷 → 章）' },
  { value: 'flat', label: '平铺（章节直挂大纲）' },
]

// 与 NovelOutlineCreateFormReq 完全对齐：
//   projectId(NotNull), title(NotBlank,max=256),
//   summary(opt,max=4096), structureType(opt,regex=tree|flat),
//   totalChapters(opt,1~9999), totalVolumes(opt,0~999)
//
// 旧字段 volumeId / parentOutlineId / plotBeats / keyNodes 后端 FormReq 没有，
// 提交时被 Jackson 静默丢弃，导致后端用错误默认值落库。
const fields = [
  { name: 'title', label: '大纲标题', type: 'input', required: true, maxLength: 256, placeholder: '请输入大纲标题' },
  { name: 'projectId', label: '所属项目 ID', type: 'number', min: 1, required: true },
  { name: 'structureType', label: '结构类型', type: 'select', options: STRUCTURE_TYPES, defaultValue: 'flat' },
  { name: 'totalVolumes', label: '总卷数', type: 'number', min: 0, max: 999, placeholder: '树形结构必填，0 = 不分卷' },
  { name: 'totalChapters', label: '总章节数', type: 'number', min: 1, max: 9999, placeholder: '1~9999' },
  { name: 'summary', label: '大纲概述', type: 'textarea', maxLength: 4000, rows: 5, placeholder: '一句话说明大纲的主线与走向' },
] satisfies FieldSchema[]

const dialogTitle = computed(() =>
  dialogMode.value === 'create' ? '新建大纲' : `编辑大纲 #${editingId.value}`
)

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
    structureType: 'flat',
    totalVolumes: 0,
    totalChapters: 30,
    summary: '',
  }
  dialogVisible.value = true
}

function openEdit(row: any) {
  dialogMode.value = 'edit'
  editingId.value = row.id
  dialogInitial.value = { ...row }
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
    // 空字符串 → null（避免后端 Long/Integer 反序列化失败）
    const payload: Record<string, any> = { ...form }
    if (payload.projectId === '' || payload.projectId === undefined) payload.projectId = null
    if (payload.totalChapters === '' || payload.totalChapters === undefined) payload.totalChapters = null
    if (payload.totalVolumes === '' || payload.totalVolumes === undefined) payload.totalVolumes = null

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
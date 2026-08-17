<template>
  <div class="my-chapters-page">
    <LoginGuide v-if="!isLoggedIn" />
    <template v-else>
    <MyEntityList
      ref="listRef"
      title="成品库（我的章节）"
      :fetcher="listMyChapters"
      :columns="[
        { prop: 'chapterNo', label: '章号', width: 80 },
        { prop: 'title', label: '章节标题', width: 240, tooltip: true },
        { prop: 'projectId', label: '所属项目', width: 100 },
        { prop: 'wordCount', label: '字数', width: 100 },
        { prop: 'currentVersionTag', label: '版本', width: 100 },
        { prop: 'status', label: '状态', width: 100 },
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
      title="章节详情"
      :row="detailRow"
    />

    <TemplateGenerateDialog
      v-if="genVisible"
      v-model="genVisible"
      kind="chapter"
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
  listMyChapters,
  createMyChapter,
  updateMyChapter,
  deleteMyChapter,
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

const detailVisible = ref(false)
const detailRow = ref<Record<string, any> | null>(null)

const genVisible = ref(false)
const genTargetId = ref<number | null>(null)

const STATUS_OPTIONS = [
  { value: '0', label: '0 草稿' },
  { value: '3', label: '3 已校对' },
]

const fields = [
  { name: 'projectId', label: '所属项目 ID', type: 'number', min: 1, required: true },
  { name: 'chapterNo', label: '章号', type: 'number', min: 1, required: true },
  { name: 'title', label: '章节标题', type: 'input', required: true, maxLength: 256 },
  { name: 'volumeId', label: '所属卷 ID', type: 'number', min: 1, placeholder: '可选' },
  { name: 'chapterOutlineId', label: '细纲 ID', type: 'number', min: 1, placeholder: '可选' },
  { name: 'content', label: '正文（草稿）', type: 'textarea', maxLength: 100000, rows: 12 },
  { name: 'currentVersionTag', label: '当前版本 Tag', type: 'input', maxLength: 32, placeholder: '如：v1.0、draft-20260808' },
  { name: 'status', label: '状态（编辑用）', type: 'select', options: STATUS_OPTIONS },
] satisfies FieldSchema[]

const dialogTitle = computed(() =>
  dialogMode.value === 'create' ? '新建章节' : `编辑章节 #${editingId.value}`
)

function onView(row: any) {
  ElMessage.info(`查看章节「${row.title}」（正文渲染待 P4 补）`)
}

function onGenerate(row: any) {
  genTargetId.value = row.id
  genVisible.value = true
}

function onGenerateSuccess(payload: { content: string }) {
  ElMessage.success(`章节正文生成成功（${payload.content.length} 字符）`)
  listRef.value?.reload?.()
}

function openCreate() {
  dialogMode.value = 'create'
  editingId.value = null
  dialogInitial.value = {
    projectId: null,
    chapterNo: 1,
    title: '',
    content: '',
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
      `确定删除章节 #${row.chapterNo}「${row.title}」？已发布章节将被拒绝删除。`,
      '删除确认',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await deleteMyChapter(row.id)
    ElMessage.success('章节已删除')
    listRef.value?.reload?.()
  } catch (e: any) {
    ElMessage.error(`删除失败：${e?.message ?? '未知错误'}`)
  }
}

async function onSubmit(form: Record<string, any>) {
  dialogRef.value?.setSubmitting(true)
  try {
    if (dialogMode.value === 'create') {
      await createMyChapter(form)
      ElMessage.success('章节创建成功')
    } else if (editingId.value != null) {
      await updateMyChapter(editingId.value, form)
      ElMessage.success('章节保存成功')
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
.my-chapters-page {
  padding: 16px;
}
</style>
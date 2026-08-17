<template>
  <div class="my-projects-page">
    <LoginGuide v-if="!isLoggedIn" />
    <template v-else>
    <MyEntityList
      ref="listRef"
      title="项目库（我的项目）"
      :fetcher="listMyProjects"
      :columns="[
        { prop: 'title', label: '项目名', width: 200, tooltip: true },
        { prop: 'code', label: 'Code', width: 160 },
        { prop: 'genre', label: '题材', width: 100 },
        { prop: 'description', label: '简介', tooltip: true },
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
    />

    <!-- 新建 / 编辑弹窗（共享 schema） -->
    <MyEntityEditDialog
      ref="dialogRef"
      v-model="dialogVisible"
      :title="dialogTitle"
      :mode="dialogMode"
      :fields="fields"
      :initial="dialogInitial"
      @submit="onSubmit"
    />

    <!-- 详情弹窗（Bug 2 修复：之前 onView 只显示 toast，没真正打开弹窗） -->
    <MyEntityDetailDialog
      v-model="detailVisible"
      title="项目详情"
      :row="detailRow"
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
import LoginGuide from '@/components/LoginGuide.vue'
import {
  listMyProjects,
  createMyProject,
  updateMyProject,
  deleteMyProject,
} from '@/api/my-novel'

const userStore = useUserStore()
// 5 库依赖个人历史数据，匿名展示登录引导
const isLoggedIn = computed(() => userStore.isLoggedIn())

const dialogRef = ref<InstanceType<typeof MyEntityEditDialog>>()
const dialogVisible = ref(false)
const dialogMode = ref<'create' | 'edit'>('create')
const editingId = ref<number | null>(null)
const dialogInitial = ref<Record<string, any>>({})

// 详情弹窗（B-2 修复：append-to-body 已确保居中）
const detailVisible = ref(false)
const detailRow = ref<Record<string, any> | null>(null)

/** 字段 schema（按 §3.2.4 强约束：FormReq 字段要保持一致） */
const fields = [
  { name: 'title', label: '项目名', type: 'input', required: true, maxLength: 128, placeholder: '请输入项目名' },
  { name: 'code', label: '项目 Code', type: 'input', required: true, maxLength: 64, placeholder: '英文/数字短代码，唯一' },
  { name: 'genre', label: '题材', type: 'input', maxLength: 64, placeholder: '如：玄幻、都市、言情' },
  { name: 'description', label: '简介', type: 'textarea', maxLength: 2000, rows: 4 },
  { name: 'targetChapterCount', label: '目标章节数', type: 'number', min: 1, max: 9999 },
  { name: 'targetWordCount', label: '目标字数', type: 'number', min: 1000, max: 9_999_999, step: 1000 },
] satisfies FieldSchema[]

const dialogTitle = computed(() =>
  dialogMode.value === 'create' ? '新建项目' : `编辑项目 #${editingId.value}`
)

function onView(row: any) {
  detailRow.value = { ...row }
  detailVisible.value = true
}

function openCreate() {
  dialogMode.value = 'create'
  editingId.value = null
  dialogInitial.value = {
    title: '',
    code: '',
    genre: '',
    description: '',
    targetChapterCount: 100,
    targetWordCount: 200_000,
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
      `确定删除项目「${row.title}」？此操作不可恢复。`,
      '删除确认',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await deleteMyProject(row.id)
    ElMessage.success(`已删除项目「${row.title}」`)
    // 触发列表刷新：通过 v-model:modelValue hack 不优雅，调用 MyEntityList 暴露方法
    listRef.value?.reload?.()
  } catch (e: any) {
    ElMessage.error(`删除失败：${e?.message ?? '未知错误'}`)
  }
}

async function onSubmit(form: Record<string, any>) {
  dialogRef.value?.setSubmitting(true)
  try {
    if (dialogMode.value === 'create') {
      await createMyProject(form)
      ElMessage.success('项目创建成功')
    } else if (editingId.value != null) {
      await updateMyProject(editingId.value, form)
      ElMessage.success('项目保存成功')
    }
    dialogRef.value?.close()
    listRef.value?.reload?.()
  } catch (e: any) {
    ElMessage.error(`操作失败：${e?.message ?? '未知错误'}`)
    dialogRef.value?.setSubmitting(false)
  }
}

/** MyEntityList 实例引用，用于 reload */
const listRef = ref<InstanceType<typeof MyEntityList>>()
</script>

<style scoped>
.my-projects-page {
  padding: 16px;
}
</style>
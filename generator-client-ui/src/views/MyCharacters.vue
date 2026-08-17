<template>
  <div class="my-characters-page">
    <LoginGuide v-if="!isLoggedIn" />
    <template v-else>
    <MyEntityList
      ref="listRef"
      title="角色档案（我的角色）"
      :fetcher="listMyCharacters"
      :columns="[
        { prop: 'name', label: '角色名', width: 160, tooltip: true },
        { prop: 'characterType', label: '类型', width: 100 },
        { prop: 'projectId', label: '所属项目', width: 100 },
        { prop: 'personalities', label: '性格关键词', tooltip: true },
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
      title="角色详情"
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
  listMyCharacters,
  createMyCharacter,
  updateMyCharacter,
  deleteMyCharacter,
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

// 详情弹窗（B-2 修复）
const detailVisible = ref(false)
const detailRow = ref<Record<string, any> | null>(null)

// 角色类型编码：与 NovelCharacterDO.characterType Short 严格对齐
//   1=主角 2=配角 3=反派 4=工具人（DO Javadoc 已固化，不可改）
const CHARACTER_TYPES = [
  { value: 1, label: '1 · 主角' },
  { value: 2, label: '2 · 配角' },
  { value: 3, label: '3 · 反派' },
  { value: 4, label: '4 · 工具人' },
]

const fields = [
  { name: 'name', label: '角色名', type: 'input', required: true, maxLength: 128, placeholder: '请输入角色名' },
  { name: 'characterType', label: '角色类型', type: 'select', options: CHARACTER_TYPES, required: true },
  { name: 'projectId', label: '所属项目 ID', type: 'number', min: 1, required: true, placeholder: '可选：关联到项目库' },
  { name: 'personalities', label: '性格关键词', type: 'input', maxLength: 512, placeholder: '逗号分隔：冷静,内敛,温柔' },
  { name: 'speechStyle', label: '说话风格', type: 'input', maxLength: 256, placeholder: '如：冷淡简短/热情直白' },
  { name: 'description', label: '简介', type: 'textarea', maxLength: 2000, rows: 4 },
  { name: 'backgroundStory', label: '背景故事', type: 'textarea', maxLength: 8000, rows: 6 },
] satisfies FieldSchema[]

const dialogTitle = computed(() =>
  dialogMode.value === 'create' ? '新建角色' : `编辑角色 #${editingId.value}`
)

function onView(row: any) {
  detailRow.value = { ...row }
  detailVisible.value = true
}

function openCreate() {
  dialogMode.value = 'create'
  editingId.value = null
  dialogInitial.value = {
    name: '',
    characterType: 2,
    projectId: null,
    nickname: '',
    personality: '',
    appearance: '',
    speechStyle: '',
    background: '',
    motivation: '',
    arcSummary: '',
  }
  dialogVisible.value = true
}

function openEdit(row: any) {
  dialogMode.value = 'edit'
  editingId.value = row.id
  // 列表里 characterType 可能是字符串（后端 list VO），需要规范化成数字给 select 显示
  const normalized = { ...row }
  if (typeof normalized.characterType === 'string') {
    const n = Number(normalized.characterType)
    if (!Number.isNaN(n)) normalized.characterType = n
  }
  dialogInitial.value = normalized
  dialogVisible.value = true
}

async function onDelete(row: any) {
  try {
    await ElMessageBox.confirm(
      `确定删除角色「${row.name}」？此操作不可恢复。`,
      '删除确认',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await deleteMyCharacter(row.id)
    ElMessage.success(`已删除角色「${row.name}」`)
    listRef.value?.reload?.()
  } catch (e: any) {
    ElMessage.error(`删除失败：${e?.message ?? '未知错误'}`)
  }
}

async function onSubmit(form: Record<string, any>) {
  dialogRef.value?.setSubmitting(true)
  try {
    if (dialogMode.value === 'create') {
      await createMyCharacter(form)
      ElMessage.success('角色创建成功')
    } else if (editingId.value != null) {
      await updateMyCharacter(editingId.value, form)
      ElMessage.success('角色保存成功')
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
.my-characters-page {
  padding: 16px;
}
</style>
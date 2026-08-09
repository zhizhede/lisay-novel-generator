<!--
  Client 端通用"我的 5 库"列表组件（P4 D-14）。
-->
<template>
  <div class="my-list">
    <el-card>
      <template #header>
        <div class="header">
          <span class="title">{{ title }}</span>
          <div>
            <slot name="actions" />
            <el-button type="primary" :icon="Plus" @click="onAdd" v-if="addable">新建</el-button>
          </div>
        </div>
      </template>
      <el-table :data="pageData.records || []" stripe v-loading="loading" empty-text="暂无数据">
        <el-table-column prop="id" label="ID" width="80" />
        <el-table-column v-for="col in columns" :key="col.prop" :prop="col.prop" :label="col.label" :width="col.width" :show-overflow-tooltip="col.tooltip" />
        <el-table-column label="操作" width="280" fixed="right">
          <template #default="{ row }">
            <slot name="row-actions" :row="row" />
            <el-button v-if="generatable" type="success" link :icon="MagicStick" @click="onGenerate(row)">AI 生成</el-button>
            <el-button type="primary" link :icon="View" @click="onView(row)">查看</el-button>
            <el-button v-if="editable" type="warning" link :icon="Edit" @click="onEdit(row)">编辑</el-button>
            <el-button v-if="deletable" type="danger" link :icon="Delete" @click="onDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-pagination
        style="margin-top: 12px; text-align: right;"
        :current-page="pageData.current"
        :page-size="pageData.size"
        :total="pageData.total"
        layout="total, prev, pager, next"
        @current-change="onPageChange"
      />
    </el-card>

    <slot name="dialogs" />
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { MagicStick, Plus, Edit, Delete, View } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'

interface Column { prop: string; label: string; width?: number; tooltip?: boolean }

const props = withDefaults(defineProps<{
  title: string
  /** 拉数据函数（page, size） => Promise<PageResp> */
  fetcher: (current: number, size: number) => Promise<any>
  columns: Column[]
  addable?: boolean
  editable?: boolean
  deletable?: boolean
  generatable?: boolean
}>(), { addable: false, editable: false, deletable: false, generatable: false })

const emit = defineEmits<{
  add: []
  generate: [row: any]
  view: [row: any]
  edit: [row: any]
  delete: [row: any]
}>()

const loading = ref(false)
const pageData = reactive<any>({ records: [], total: 0, current: 1, size: 20 })
const filter = reactive({ current: 1, size: 20 })

async function reload() {
  loading.value = true
  try {
    const resp: any = await props.fetcher(filter.current, filter.size)
    const data = resp?.data ?? resp ?? {}
    pageData.records = data.records || []
    pageData.total = data.total || 0
    pageData.current = data.current || filter.current
    pageData.size = data.size || filter.size
  } catch (e: any) {
    ElMessage.error('加载失败：' + (e?.message ?? e))
    pageData.records = []
  } finally {
    loading.value = false
  }
}

function onPageChange(p: number) { filter.current = p; reload() }
function onAdd() { emit('add') }
function onGenerate(row: any) { emit('generate', row) }
function onView(row: any) { emit('view', row) }
function onEdit(row: any) { emit('edit', row) }
function onDelete(row: any) { emit('delete', row) }

onMounted(reload)

defineExpose({ reload })
</script>

<style scoped>
.my-list { max-width: 1280px; margin: 0 auto; }
.header { display: flex; justify-content: space-between; align-items: center; }
.title { font-size: 16px; font-weight: 600; }
</style>
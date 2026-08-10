<!--
  Client 端通用"5 库"详情弹窗（Bug 2 修复）。
  显示一行数据的所有字段（key-value 列表）。
-->
<template>
  <el-dialog
    v-model="visible"
    class="nsg-dialog"
    :title="`详情 · ${title}`"
    width="640px"
    :close-on-click-modal="true"
    align-center
    append-to-body
    destroy-on-close
  >
    <el-descriptions v-if="row" :column="1" border>
      <el-descriptions-item v-for="(v, k) in displayFields" :key="k" :label="k">
        <span :class="{ 'text-block': isLongField(v) }">{{ formatValue(v) }}</span>
      </el-descriptions-item>
    </el-descriptions>
    <el-empty v-else description="无数据" />
  </el-dialog>
</template>

<script setup lang="ts">
import { computed } from 'vue'

const props = defineProps<{
  modelValue: boolean
  title: string
  row: Record<string, any> | null
}>()
const emit = defineEmits<{ 'update:modelValue': [v: boolean] }>()
const visible = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v),
})

const SKIP_KEYS = new Set(['createBy', 'updateBy', 'version', 'cacheVersion', 'deleted'])

const displayFields = computed(() => {
  if (!props.row) return {}
  const out: Record<string, unknown> = {}
  for (const [k, v] of Object.entries(props.row)) {
    if (SKIP_KEYS.has(k)) continue
    if (v === null || v === undefined || v === '') continue
    out[k] = v
  }
  return out
})

function formatValue(v: unknown): string {
  if (v === null || v === undefined) return '—'
  if (typeof v === 'object') return JSON.stringify(v, null, 2)
  return String(v)
}

function isLongField(v: unknown): boolean {
  if (typeof v !== 'string') return false
  return v.length > 50 || v.includes('\n')
}
</script>

<style scoped>
.text-block {
  display: block;
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 240px;
  overflow: auto;
  font-family: 'Courier New', monospace;
  font-size: 12px;
  background: #f5f7fa;
  padding: 6px 8px;
  border-radius: 4px;
}
</style>
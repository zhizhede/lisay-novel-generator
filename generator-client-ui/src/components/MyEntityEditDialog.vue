<template>
  <el-dialog
    :model-value="modelValue"
    class="nsg-dialog"
    :title="title"
    :width="width"
    :close-on-click-modal="false"
    append-to-body
    @update:model-value="$emit('update:modelValue', $event)"
    @close="reset"
  >
    <el-form
      ref="formRef"
      :model="form"
      :rules="rules"
      label-width="100px"
      label-position="right"
    >
      <el-form-item
        v-for="field in visibleFields"
        :key="field.name"
        :label="field.label"
        :prop="field.name"
      >
        <!-- input 文本 -->
        <el-input
          v-if="field.type === 'input'"
          v-model="form[field.name]"
          :placeholder="field.placeholder || ''"
          :maxlength="field.maxLength || 255"
          show-word-limit
          clearable
        />
        <!-- textarea -->
        <el-input
          v-else-if="field.type === 'textarea'"
          v-model="form[field.name]"
          type="textarea"
          :rows="field.rows || 4"
          :placeholder="field.placeholder || ''"
          :maxlength="field.maxLength || 5000"
          show-word-limit
        />
        <!-- number -->
        <el-input-number
          v-else-if="field.type === 'number'"
          v-model.number="form[field.name]"
          :min="field.min"
          :max="field.max"
          :step="field.step ?? 1"
          :step-strictly="true"
          :precision="field.precision ?? 0"
          :controls-position="'right'"
          style="width: 100%"
        />
        <!-- select -->
        <el-select
          v-else-if="field.type === 'select'"
          v-model="form[field.name]"
          :placeholder="field.placeholder || '请选择'"
          style="width: 100%"
          clearable
        >
          <el-option
            v-for="opt in field.options"
            :key="opt.value"
            :label="opt.label"
            :value="opt.value"
          />
        </el-select>
        <!-- json（代码风格，校验格式） -->
        <el-input
          v-else-if="field.type === 'json'"
          v-model="form[field.name]"
          type="textarea"
          :rows="field.rows || 6"
          :placeholder='field.placeholder || `{"key": "value"}`'
        />
      </el-form-item>
    </el-form>

    <template #footer>
      <el-button @click="$emit('update:modelValue', false)">取消</el-button>
      <el-button type="primary" :loading="submitting" @click="onSubmit">
        {{ mode === 'create' ? '创建' : '保存' }}
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'

interface FieldOption {
  value: string | number
  label: string
}

export interface FieldSchema {
  /** 字段名（与 form 对象的 key 对应） */
  name: string
  /** 中文标签 */
  label: string
  /** 控件类型 */
  type: 'input' | 'textarea' | 'number' | 'select' | 'json'
  placeholder?: string
  required?: boolean
  /** input/textarea 字符上限 */
  maxLength?: number
  /** number 范围 */
  min?: number
  max?: number
  /** 步长 */
  step?: number
  /** 小数位数（默认 0，整数） */
  precision?: number
  rows?: number
  /** select 选项 */
  options?: FieldOption[]
  /** 自定义校验消息 */
  message?: string
  /**
   * 是否启用数字范围校验（默认 false）。
   * 启用后会同时与 el-input-number 的 min/max prop 校验，
   * 适合"必须严格卡范围"的场景。
   */
  numericRule?: boolean
}

const props = withDefaults(
  defineProps<{
    /** v-model: 弹窗显示 */
    modelValue: boolean
    /** 弹窗标题 */
    title: string
    /** 模式：create 创建 / edit 编辑 */
    mode: 'create' | 'edit'
    /** 字段定义数组（顺序渲染） */
    fields: FieldSchema[]
    /** 编辑时的预填值；创建时为空对象 */
    initial?: Record<string, any>
    /** 宽度 */
    width?: string
  }>(),
  {
    initial: () => ({}),
    width: '600px',
  }
)

const emit = defineEmits<{
  (e: 'update:modelValue', v: boolean): void
  (e: 'submit', form: Record<string, any>): void
}>()

const formRef = ref()
const submitting = ref(false)
const form = reactive<Record<string, any>>({})

/** 编辑模式下可隐藏的字段（如 status 不允许 create 直写） */
const visibleFields = computed(() => {
  if (props.mode === 'create') {
    return props.fields.filter((f) => f.name !== 'version')
  }
  return props.fields
})

/**
 * 由 schema 自动生成表单校验规则
 *
 * <p>设计原则：
 * <ul>
 *   <li><b>必填校验</b>：required → 必填提示</li>
 *   <li><b>JSON 格式校验</b>：type=json → 解析合法性</li>
 *   <li><b>数字范围校验</b>：仅当 type=number 且提供 {@code numericRule: true} 才 push min/max；
 *       默认 false，避免与 el-input-number 自身的 min/max prop 重复触发
 *       （async-validator 在 blur 时拿到的可能仍是上一次的 null，会误报"不能小于 1"）</li>
 *   <li><b>字符串长度</b>：input/textarea 由 maxlength prop 自动控制，不重复校验</li>
 * </ul>
 */
const rules = computed(() => {
  const r: Record<string, any[]> = {}
  for (const f of visibleFields.value) {
    const validators: any[] = []
    if (f.required) {
      validators.push({
        required: true,
        message: f.message || `${f.label} 必填`,
        trigger: f.type === 'select' ? 'change' : 'blur',
      })
    }
    if (f.type === 'json') {
      validators.push({
        validator: (_: any, v: any, cb: any) => {
          if (v == null || v === '') return cb()
          try {
            JSON.parse(v)
            cb()
          } catch (e) {
            cb(new Error(`${f.label} 必须是合法 JSON`))
          }
        },
        trigger: 'blur',
      })
    }
    // 数字范围校验仅作为可选增强（默认关闭，避免与 el-input-number prop 冲突）
    if (f.type === 'number' && f.numericRule === true) {
      if (f.min !== undefined) {
        validators.push({
          min: f.min,
          type: 'number',
          message: `${f.label} 不能小于 ${f.min}`,
          trigger: 'blur',
        })
      }
      if (f.max !== undefined) {
        validators.push({
          max: f.max,
          type: 'number',
          message: `${f.label} 不能大于 ${f.max}`,
          trigger: 'blur',
        })
      }
    }
    if (validators.length) r[f.name] = validators
  }
  return r
})

/** 打开时重置表单 */
watch(
  () => props.modelValue,
  (open) => {
    if (open) {
      reset()
    }
  },
  { immediate: true }
)

function reset() {
  Object.keys(form).forEach((k) => delete form[k])
  for (const f of props.fields) {
    const raw = props.initial && props.initial[f.name] !== undefined ? props.initial[f.name] : null
    if (f.type === 'number') {
      // number 字段强制转 number，避免 el-input-number 看到 string 误钳制
      // 同时确保 undefined → null（让 el-input-number 显式空白，而不是显示 0）
      form[f.name] = raw === null || raw === undefined ? null : Number(raw)
    } else {
      form[f.name] = raw
    }
  }
}

async function onSubmit() {
  if (!formRef.value) return
  try {
    await formRef.value.validate()
  } catch {
    ElMessage.warning('请检查表单填写')
    return
  }
  submitting.value = true
  try {
    // number 字段防御性 sanitize：空字符串/字符串 → null，
    // 其余强制转 Number(防止 v-model.number 在空值时输出 '')
    const payload: Record<string, any> = { ...form }
    for (const f of props.fields) {
      if (f.type === 'number') {
        const v = payload[f.name]
        if (v === '' || v === undefined) {
          payload[f.name] = null
        } else {
          payload[f.name] = Number(v)
        }
      }
    }
    emit('submit', payload)
  } finally {
    submitting.value = false
  }
}

/** 供父组件在 submit 成功后关闭弹窗用 */
defineExpose({
  setSubmitting: (v: boolean) => {
    submitting.value = v
  },
  close: () => emit('update:modelValue', false),
})
</script>
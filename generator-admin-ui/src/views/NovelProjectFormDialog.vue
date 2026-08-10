<script setup lang="ts">
/**
 * 小说项目表单弹窗（新建 + 编辑共用）。
 *
 * <p>字段对齐后端 {@code NovelProjectCreateFormReq} / {@code NovelProjectUpdateFormReq}：
 * <ul>
 *   <li>code：业务主键（创建必填，编辑禁止修改）</li>
 *   <li>title：项目名（必填）</li>
 *   <li>genre / styleGuideId / targetChapterCount / targetWordCount / description：可选</li>
 *   <li>status：编辑时可改（带状态机校验）</li>
 * </ul>
 */
import { ref, reactive, watch, computed } from 'vue'
import {
  NOVEL_STATUS_OPTIONS,
  type NovelProjectDetailVO,
  type NovelProjectCreateForm,
  type NovelProjectUpdateForm,
} from '@/api/novel'

const props = defineProps<{
  modelValue: boolean
  /** 编辑模式传入详情；新建模式为 null */
  editing: NovelProjectDetailVO | null
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', v: boolean): void
  (e: 'create', form: NovelProjectCreateForm): void
  (e: 'update', id: number, form: NovelProjectUpdateForm): void
}>()

const visible = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v),
})

const isEdit = computed(() => !!props.editing)

/** 创建表单 */
const createForm = reactive<NovelProjectCreateForm>({
  code: '',
  title: '',
  genre: '',
  styleGuideId: undefined,
  targetChapterCount: undefined,
  targetWordCount: undefined,
  description: '',
})

/** 编辑表单（包含状态 + 乐观锁 version） */
const editForm = reactive<NovelProjectUpdateForm & { code: string }>({
  code: '',
  title: '',
  genre: '',
  styleGuideId: undefined,
  targetChapterCount: undefined,
  targetWordCount: undefined,
  description: '',
  status: 0,
  version: 0,
})

const formRef = ref()

const rules = {
  code: [
    { required: true, message: '请输入项目编码', trigger: 'blur' },
    { pattern: /^[a-zA-Z0-9_-]{2,64}$/, message: '2-64 字符，仅允许字母数字下划线连字符', trigger: 'blur' },
  ],
  title: [{ required: true, message: '请输入项目名', trigger: 'blur' }],
  targetChapterCount: [
    { type: 'number' as const, min: 1, max: 10000, message: '1-10000', trigger: 'blur' },
  ],
  targetWordCount: [
    { type: 'number' as const, min: 1000, max: 10000000, message: '1000-10000000', trigger: 'blur' },
  ],
}

watch(
  () => props.modelValue,
  (v) => {
    if (!v) return
    if (props.editing) {
      const e = props.editing
      editForm.code = e.code
      editForm.title = e.title
      editForm.genre = e.genre ?? ''
      editForm.styleGuideId = e.styleGuideId ?? undefined
      editForm.targetChapterCount = e.targetChapterCount ?? undefined
      editForm.targetWordCount = e.targetWordCount ?? undefined
      editForm.description = e.description ?? ''
      // status 字段：详情接口当前未返回 status（业务侧 §3 ① 状态机 0=草稿 1=生成中 ...）
      // 编辑时默认显示当前状态，由后端 update 校验流转
      editForm.status = (e as any).status ?? 0
      // 乐观锁 version：调用方在打开弹窗前从分页/详情获取
      editForm.version = (e as any).version
    } else {
      createForm.code = ''
      createForm.title = ''
      createForm.genre = ''
      createForm.styleGuideId = undefined
      createForm.targetChapterCount = undefined
      createForm.targetWordCount = undefined
      createForm.description = ''
    }
  },
)

async function handleSubmit() {
  if (!formRef.value) return
  try {
    await formRef.value.validate()
  } catch {
    // validate failed：el-form 已经把红色错误提示渲染到字段上，直接 return
    return
  }
  if (isEdit.value && props.editing) {
    // 编辑：去掉 code（code 禁止修改）+ 保留 version
    const { code: _omit, ...rest } = editForm
    emit('update', props.editing.id, rest as NovelProjectUpdateForm)
  } else {
    emit('create', { ...createForm })
  }
}
</script>

<template>
  <el-dialog
    v-model="visible"
    class="nsg-dialog"
    :title="isEdit ? `编辑项目 #${editing?.id}` : '新建项目'"
    width="640px"
    :close-on-click-modal="false"
    append-to-body
  >
    <!-- 新建模式 -->
    <el-form
      v-if="!isEdit"
      ref="formRef"
      :model="createForm"
      :rules="rules"
      label-width="120px"
      @submit.prevent
    >
      <div class="nsg-dialog-section">
        <div class="nsg-dialog-section__title">项目元数据</div>
        <el-form-item label="项目编码" prop="code">
          <el-input v-model="createForm.code" placeholder="2-64 字符，字母数字下划线连字符" />
        </el-form-item>
        <el-form-item label="项目名" prop="title">
          <el-input v-model="createForm.title" />
        </el-form-item>
        <el-form-item label="题材">
          <el-input v-model="createForm.genre" placeholder="如：玄幻 / 都市 / 科幻" />
        </el-form-item>
      </div>

      <div class="nsg-dialog-section">
        <div class="nsg-dialog-section__title">目标设定</div>
        <el-form-item label="目标章节数">
          <el-input-number v-model="createForm.targetChapterCount" :min="1" :max="10000" />
        </el-form-item>
        <el-form-item label="目标字数">
          <el-input-number v-model="createForm.targetWordCount" :min="1000" :max="10000000" :step="10000" />
        </el-form-item>
        <el-form-item label="风格指南 ID">
          <el-input-number v-model="createForm.styleGuideId" :min="0" />
        </el-form-item>
      </div>

      <div class="nsg-dialog-section">
        <div class="nsg-dialog-section__title">项目简介</div>
        <el-form-item>
          <el-input v-model="createForm.description" type="textarea" :rows="3" />
        </el-form-item>
      </div>
    </el-form>

    <!-- 编辑模式 -->
    <el-form
      v-else
      ref="formRef"
      :model="editForm"
      :rules="rules"
      label-width="120px"
      @submit.prevent
    >
      <div class="nsg-dialog-section">
        <div class="nsg-dialog-section__title">项目元数据</div>
        <el-form-item label="项目编码">
          <el-input v-model="editForm.code" disabled />
        </el-form-item>
        <el-form-item label="项目名" prop="title">
          <el-input v-model="editForm.title" />
        </el-form-item>
        <el-form-item label="题材">
          <el-input v-model="editForm.genre" />
        </el-form-item>
      </div>

      <div class="nsg-dialog-section">
        <div class="nsg-dialog-section__title">目标设定</div>
        <el-form-item label="目标章节数">
          <el-input-number v-model="editForm.targetChapterCount" :min="1" :max="10000" />
        </el-form-item>
        <el-form-item label="目标字数">
          <el-input-number v-model="editForm.targetWordCount" :min="1000" :max="10000000" :step="10000" />
        </el-form-item>
        <el-form-item label="风格指南 ID">
          <el-input-number v-model="editForm.styleGuideId" :min="0" />
        </el-form-item>
      </div>

      <div class="nsg-dialog-section">
        <div class="nsg-dialog-section__title">项目简介</div>
        <el-form-item>
          <el-input v-model="editForm.description" type="textarea" :rows="3" />
        </el-form-item>
      </div>

      <div class="nsg-dialog-section">
        <div class="nsg-dialog-section__title">状态</div>
        <el-form-item label="状态">
          <el-select v-model="editForm.status" style="width: 100%">
            <el-option
              v-for="s in NOVEL_STATUS_OPTIONS"
              :key="s.value"
              :label="s.label"
              :value="s.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item v-if="editForm.version !== undefined" label="乐观锁版本">
          <el-tag>v{{ editForm.version }}</el-tag>
          <span style="margin-left: 8px; color: var(--nsg-text-secondary); font-size: 12px">
            每次更新自动 +1
          </span>
        </el-form-item>
      </div>
    </el-form>

    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="submitting" @click="handleSubmit">
        {{ isEdit ? '保存' : '创建' }}
      </el-button>
    </template>
  </el-dialog>
</template>

<script lang="ts">
import { defineComponent } from 'vue'
export default defineComponent({ name: 'NovelProjectFormDialog' })
</script>

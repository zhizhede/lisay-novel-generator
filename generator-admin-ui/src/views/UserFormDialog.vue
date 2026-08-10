<script setup lang="ts">
import { ref, reactive, watch, computed } from 'vue'
import { listRoles, type UserType, type UserInfo, type UserFormReq } from '@/api/admin'

const props = defineProps<{
  modelValue: boolean
  /** 编辑模式传入；新建模式为 null */
  editing: UserInfo | null
  /** 当前 tab 选中的端类型，作为创建时的默认 userType */
  defaultUserType: UserType
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', v: boolean): void
  (e: 'submit', data: UserFormReq): void
}>()

const visible = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v),
})

const isEdit = computed(() => !!props.editing)
const userTypeLocked = computed(() => isEdit.value) // 编辑模式锁定 userType

const form = reactive<UserFormReq>({
  userType: props.defaultUserType,
  username: '',
  password: '',
  nickname: '',
  email: '',
  phone: '',
  status: 1,
  roleIds: [],
})

const roleOptions = ref<{ id: number; name: string; code: string }[]>([])
const loadingRoles = ref(false)

const rules = {
  userType: [{ required: true, message: '请选择端类型', trigger: 'change' }],
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { min: 3, max: 50, message: '长度 3-50 字符', trigger: 'blur' },
  ],
  password: [
    {
      validator: (_: unknown, value: string, cb: (err?: Error) => void) => {
        if (!isEdit.value && (!value || value.length < 6)) {
          cb(new Error('创建时密码至少 6 位'))
        } else cb()
      },
      trigger: 'blur',
    },
  ],
  nickname: [{ required: true, message: '请输入昵称', trigger: 'blur' }],
  email: [{ type: 'email' as const, message: '邮箱格式不正确', trigger: 'blur' }],
}

const formRef = ref()

async function loadRoles(userType: UserType) {
  loadingRoles.value = true
  try {
    const resp = await listRoles({ userType, current: 1, size: 100 })
    roleOptions.value = resp.records.map((r) => ({ id: r.id, name: r.name, code: r.code }))
  } finally {
    loadingRoles.value = false
  }
}

watch(
  () => props.modelValue,
  async (v) => {
    if (v) {
      if (props.editing) {
        // 编辑模式
        form.userType = props.editing.userType
        form.username = props.editing.username
        form.password = ''  // 编辑时密码为空表示不改
        form.nickname = props.editing.nickname
        form.email = props.editing.email
        form.phone = props.editing.phone
        form.status = props.editing.status
        form.roleIds = [...(props.editing.roleIds || [])]
      } else {
        // 新建模式
        form.userType = props.defaultUserType
        form.username = ''
        form.password = ''
        form.nickname = ''
        form.email = ''
        form.phone = ''
        form.status = 1
        form.roleIds = []
      }
      await loadRoles(form.userType)
    }
  },
)

// 切换 userType 时重新加载角色选项
watch(
  () => form.userType,
  async (newType) => {
    if (!newType) return
    form.roleIds = [] // 切端要清掉已选角色（避免 id 错位）
    await loadRoles(newType)
  },
)

async function handleSubmit() {
  if (!formRef.value) return
  await formRef.value.validate((valid: boolean) => {
    if (!valid) return
    // 创建时 userType 必须设置；编辑时 password 为空 → 后端忽略
    emit('submit', { ...form })
  })
}
</script>

<template>
  <el-dialog
    v-model="visible"
    class="nsg-dialog"
    :title="isEdit ? `编辑用户 #${editing?.id}` : '新建用户'"
    width="560px"
    :close-on-click-modal="false"
    append-to-body
  >
    <el-form ref="formRef" :model="form" :rules="rules" label-width="100px">
      <!-- 分区：基础信息 -->
      <div class="nsg-dialog-section">
        <div class="nsg-dialog-section__title">基础信息</div>
        <el-form-item label="端类型" prop="userType">
          <el-radio-group v-model="form.userType" :disabled="userTypeLocked">
            <el-radio value="ADMIN">管理员端</el-radio>
            <el-radio value="CLIENT">客户端</el-radio>
          </el-radio-group>
        </el-form-item>

        <el-form-item label="用户名" prop="username">
          <el-input
            v-model="form.username"
            :disabled="isEdit"
            placeholder="3-50 字符"
          />
        </el-form-item>

        <el-form-item label="密码" prop="password">
          <el-input
            v-model="form.password"
            type="password"
            show-password
            :placeholder="isEdit ? '留空表示不修改' : '至少 6 位'"
          />
        </el-form-item>

        <el-form-item label="昵称" prop="nickname">
          <el-input v-model="form.nickname" />
        </el-form-item>
      </div>

      <!-- 分区：联系方式 -->
      <div class="nsg-dialog-section">
        <div class="nsg-dialog-section__title">联系方式</div>
        <el-form-item label="邮箱" prop="email">
          <el-input v-model="form.email" />
        </el-form-item>

        <el-form-item label="手机">
          <el-input v-model="form.phone" />
        </el-form-item>
      </div>

      <!-- 分区：权限与状态 -->
      <div class="nsg-dialog-section">
        <div class="nsg-dialog-section__title">权限与状态</div>
        <el-form-item label="状态">
          <el-switch
            v-model="form.status"
            :active-value="1"
            :inactive-value="0"
          />
        </el-form-item>

        <el-form-item label="分配角色">
          <el-select
            v-model="form.roleIds"
            multiple
            collapse-tags
            collapse-tags-tooltip
            :loading="loadingRoles"
            placeholder="选择角色（可多选）"
            style="width: 100%"
          >
            <el-option
              v-for="r in roleOptions"
              :key="r.id"
              :label="`${r.name} (${r.code})`"
              :value="r.id"
            />
          </el-select>
        </el-form-item>
      </div>
    </el-form>

    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" @click="handleSubmit">
        {{ isEdit ? '保存' : '创建' }}
      </el-button>
    </template>
  </el-dialog>
</template>

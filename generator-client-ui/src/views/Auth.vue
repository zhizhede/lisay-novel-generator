<script setup lang="ts">
import { nextTick, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import type { FormInstance, FormRules } from 'element-plus'
import { ElMessage } from 'element-plus'
import { useUserStore } from '../stores/user'

const router = useRouter()
const route = useRoute()
const userStore = useUserStore()

/** 当前 Tab：login | register */
const activeTab = ref<'login' | 'register'>('login')

/** 把后端 / 拦截器抛出的 Error 转成可读提示字符串。 */
function extractError(e: unknown, fallback: string): string {
  if (e instanceof Error && e.message) return e.message
  if (typeof e === 'string') return e
  return fallback
}

// ====== 登录表单 ======
const loginForm = reactive({
  username: '',
  password: '',
})
const loginFormRef = ref<FormInstance>()
const loginPasswordRef = ref()
const loginLoading = ref(false)
/** 登录失败时内嵌显示的错误信息（红色 alert）。 */
const loginErrorMsg = ref('')

const loginRules: FormRules = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { pattern: /^[a-zA-Z0-9_]{4,20}$/, message: '用户名必须是 4-20 位字母、数字或下划线', trigger: 'blur' },
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 6, max: 20, message: '密码长度必须是 6-20 位', trigger: 'blur' },
  ],
}

async function onLogin() {
  if (!loginFormRef.value) return
  loginErrorMsg.value = ''
  const valid = await loginFormRef.value.validate().catch(() => false)
  if (!valid) return
  loginLoading.value = true
  try {
    await userStore.login(loginForm.username, loginForm.password)
    ElMessage.success('登录成功')
    const redirect = (route.query.redirect as string) || '/'
    router.replace(redirect)
  } catch (e) {
    // 把后端 message（如"用户名或密码错误"）内嵌展示，不靠一闪而过的 toast
    loginErrorMsg.value = extractError(e, '登录失败，请稍后重试')
    // 清掉密码、保留用户名、聚焦密码框
    loginForm.password = ''
    await nextTick()
    loginPasswordRef.value?.focus?.()
  } finally {
    loginLoading.value = false
  }
}

// 切换 Tab 时清掉残留错误（避免登录错信息带到注册 tab）
function clearLoginError() {
  loginErrorMsg.value = ''
}

// ====== 注册表单 ======
const registerForm = reactive({
  username: '',
  password: '',
  confirmPassword: '',
})
const registerFormRef = ref<FormInstance>()
const registerPasswordRef = ref()
const registerLoading = ref(false)
const registerErrorMsg = ref('')

const registerRules: FormRules = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { pattern: /^[a-zA-Z0-9_]{4,20}$/, message: '用户名必须是 4-20 位字母、数字或下划线', trigger: 'blur' },
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 6, max: 20, message: '密码长度必须是 6-20 位', trigger: 'blur' },
  ],
  confirmPassword: [
    { required: true, message: '请再次输入密码', trigger: 'blur' },
    {
      validator: (_rule, value, callback) => {
        if (value !== registerForm.password) {
          callback(new Error('两次密码输入不一致'))
        } else {
          callback()
        }
      },
      trigger: 'blur',
    },
  ],
}

async function onRegister() {
  if (!registerFormRef.value) return
  registerErrorMsg.value = ''
  const valid = await registerFormRef.value.validate().catch(() => false)
  if (!valid) return
  registerLoading.value = true
  try {
    await userStore.register(registerForm.username, registerForm.password, registerForm.confirmPassword)
    ElMessage.success('注册成功，请登录')
    // 注册成功后切换到登录 Tab，预填用户名，让用户直接输密码
    loginForm.username = registerForm.username
    loginForm.password = ''
    activeTab.value = 'login'
    // 清空注册表单的密码字段
    registerForm.password = ''
    registerForm.confirmPassword = ''
    loginErrorMsg.value = ''
    // 切回登录 Tab 后聚焦密码框
    await nextTick()
    loginPasswordRef.value?.focus?.()
  } catch (e) {
    // 内嵌 alert 提示，例如"用户名已被占用"
    registerErrorMsg.value = extractError(e, '注册失败，请稍后重试')
    registerForm.password = ''
    registerForm.confirmPassword = ''
    await nextTick()
    registerPasswordRef.value?.focus?.()
  } finally {
    registerLoading.value = false
  }
}

function clearRegisterError() {
  registerErrorMsg.value = ''
}
</script>

<template>
  <div class="auth-page">
    <div class="auth-card">
      <h1 class="auth-title">小说生成器</h1>
      <p class="auth-subtitle">用户中心</p>

      <el-tabs v-model="activeTab" class="auth-tabs" stretch @tab-change="(tab) => tab === 'login' ? clearRegisterError() : clearLoginError()">
        <!-- 登录 -->
        <el-tab-pane label="登录" name="login">
          <el-alert
            v-if="loginErrorMsg"
            :title="loginErrorMsg"
            type="error"
            show-icon
            :closable="false"
            class="form-error"
          />
          <el-form
            ref="loginFormRef"
            :model="loginForm"
            :rules="loginRules"
            label-position="top"
            @submit.prevent="onLogin"
          >
            <el-form-item label="用户名" prop="username">
              <el-input
                v-model="loginForm.username"
                placeholder="4-20 位字母/数字/下划线"
                autocomplete="username"
                clearable
              />
            </el-form-item>
            <el-form-item label="密码" prop="password">
              <el-input
                ref="loginPasswordRef"
                v-model="loginForm.password"
                type="password"
                placeholder="6-20 位任意字符"
                show-password
                autocomplete="current-password"
                @keyup.enter="onLogin"
              />
            </el-form-item>
            <el-form-item>
              <el-button
                type="primary"
                :loading="loginLoading"
                class="submit-btn"
                @click="onLogin"
              >
                登录
              </el-button>
            </el-form-item>
          </el-form>
          <div class="auth-foot">
            还没有账号？
            <el-link type="primary" :underline="false" @click="activeTab = 'register'">立即注册</el-link>
          </div>
        </el-tab-pane>

        <!-- 注册 -->
        <el-tab-pane label="注册" name="register">
          <el-alert
            v-if="registerErrorMsg"
            :title="registerErrorMsg"
            type="error"
            show-icon
            :closable="false"
            class="form-error"
          />
          <el-form
            ref="registerFormRef"
            :model="registerForm"
            :rules="registerRules"
            label-position="top"
            @submit.prevent="onRegister"
          >
            <el-form-item label="用户名" prop="username">
              <el-input
                v-model="registerForm.username"
                placeholder="4-20 位字母/数字/下划线"
                autocomplete="username"
                clearable
              />
            </el-form-item>
            <el-form-item label="密码" prop="password">
              <el-input
                ref="registerPasswordRef"
                v-model="registerForm.password"
                type="password"
                placeholder="6-20 位任意字符（纯数字也行）"
                show-password
                autocomplete="new-password"
              />
            </el-form-item>
            <el-form-item label="确认密码" prop="confirmPassword">
              <el-input
                v-model="registerForm.confirmPassword"
                type="password"
                placeholder="再次输入密码"
                show-password
                autocomplete="new-password"
                @keyup.enter="onRegister"
              />
            </el-form-item>
            <el-form-item>
              <el-button
                type="primary"
                :loading="registerLoading"
                class="submit-btn"
                @click="onRegister"
              >
                注册
              </el-button>
            </el-form-item>
          </el-form>
          <div class="auth-foot">
            已有账号？
            <el-link type="primary" :underline="false" @click="activeTab = 'login'">前往登录</el-link>
          </div>
        </el-tab-pane>
      </el-tabs>
    </div>
  </div>
</template>

<style scoped>
.auth-page {
  position: fixed;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(135deg, #667eea 0%, #764ba2 100%);
  padding: 16px;
}

.auth-card {
  width: 100%;
  max-width: 420px;
  background: #fff;
  border-radius: 12px;
  box-shadow: 0 12px 40px rgba(0, 0, 0, 0.18);
  padding: 32px 32px 20px;
}

.auth-title {
  margin: 0;
  text-align: center;
  font-size: 24px;
  font-weight: 600;
  color: #303133;
}

.auth-subtitle {
  margin: 4px 0 20px;
  text-align: center;
  font-size: 13px;
  color: #909399;
}

.auth-tabs {
  --el-tabs-header-height: 44px;
}

.form-error {
  margin-bottom: 16px;
}

.submit-btn {
  width: 100%;
}

.auth-foot {
  margin-top: 4px;
  text-align: center;
  font-size: 13px;
  color: #909399;
}
</style>
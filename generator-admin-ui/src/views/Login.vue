<script setup lang="ts">
import { ref, reactive } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { User, Lock } from '@element-plus/icons-vue'
import { adminLogin } from '@/api/admin'
import { loadAuthContext } from '@/api/auth'
import { encryptPassword } from '@/utils/password'

const router = useRouter()
const route = useRoute()
const formRef = ref()
const loading = ref(false)

const form = reactive({
  username: '',
  password: '',
})

const rules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }],
}

/**
 * 登录成功后跳转目标：优先使用 ?redirect= 参数（token 失效时携带），
 * 否则落回默认首页。限制为站内相对路径，避免开放重定向漏洞。
 */
function resolveRedirectTarget(): string {
  const raw = route.query.redirect
  const target = Array.isArray(raw) ? raw[0] : raw
  if (typeof target !== 'string' || !target) return '/users'
  // 只接受站内绝对路径（以 / 开头，且非 // 开头避免协议相对 URL）
  if (!target.startsWith('/') || target.startsWith('//')) return '/users'
  return target
}

async function onSubmit() {
  if (!formRef.value) return
  await formRef.value.validate(async (valid: boolean) => {
    if (!valid) return
    loading.value = true
    try {
      const resp = await adminLogin({
        username: form.username,
        password: await encryptPassword(form.password),
      })
      localStorage.setItem('token', resp.token)
      localStorage.setItem('adminName', resp.adminName || '管理员')
      // 缓存 refresh token：token 过期后由 request.ts 拦截器自动续期，避免强制重新登录
      if (resp.refreshToken) {
        localStorage.setItem('refreshToken', resp.refreshToken)
      }
      await loadAuthContext()
      ElMessage.success('登录成功')
      router.push(resolveRedirectTarget())
    } finally {
      loading.value = false
    }
  })
}
</script>

<template>
  <div class="login-bg">
    <div class="login-card">
      <div class="login-header">
        <div class="login-icon">⚙️</div>
        <h2 class="login-title">Admin Console</h2>
        <p class="login-subtitle">Novel Generator 管理后台</p>
      </div>

      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
        size="large"
        @keyup.enter="onSubmit"
      >
        <el-form-item prop="username">
          <el-input
            v-model="form.username"
            placeholder="管理员账号"
            :prefix-icon="User"
          />
        </el-form-item>

        <el-form-item prop="password">
          <el-input
            v-model="form.password"
            type="password"
            placeholder="密码"
            show-password
            :prefix-icon="Lock"
          />
        </el-form-item>

        <el-button
          type="primary"
          :loading="loading"
          class="login-btn"
          @click="onSubmit"
        >
          登 录
        </el-button>
      </el-form>

      <div class="login-tip">
        默认管理员：admin / 123456
      </div>
    </div>
  </div>
</template>

<style scoped>
.login-bg {
  height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(135deg, #667eea 0%, #764ba2 100%);
}

.login-card {
  width: 400px;
  padding: 40px;
  background: #fff;
  border-radius: 12px;
  box-shadow: 0 10px 40px rgba(0, 0, 0, 0.15);
}

.login-header {
  text-align: center;
  margin-bottom: 32px;
}

.login-icon {
  font-size: 48px;
  margin-bottom: 8px;
}

.login-title {
  margin: 0;
  font-size: 24px;
  color: #303133;
}

.login-subtitle {
  margin: 8px 0 0;
  font-size: 14px;
  color: #909399;
}

.login-btn {
  width: 100%;
  height: 44px;
  font-size: 16px;
}

.login-tip {
  margin-top: 20px;
  text-align: center;
  font-size: 12px;
  color: #909399;
}
</style>

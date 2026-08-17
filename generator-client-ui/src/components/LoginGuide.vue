<template>
  <div class="login-guide">
    <el-card class="guide-card" shadow="never">
      <div class="guide-icon">🔒</div>
      <h3 class="guide-title">登录后使用此功能</h3>
      <p class="guide-desc">此页面依赖个人历史数据（项目 / 角色 / 大纲等），登录后才能查看与保存。</p>
      <el-button type="primary" @click="router.push('/auth')">去登录 / 注册</el-button>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { useRouter } from 'vue-router'

const router = useRouter()
</script>

<style scoped>
.login-guide {
  display: flex;
  justify-content: center;
  align-items: center;
  min-height: 60vh;
}
.guide-card {
  width: 420px;
  text-align: center;
  padding: 32px 24px;
  border-radius: 8px;
}
.guide-icon {
  font-size: 40px;
}
.guide-title {
  margin: 12px 0 8px;
  color: #303133;
}
.guide-desc {
  color: #909399;
  font-size: 14px;
  margin-bottom: 20px;
  line-height: 1.6;
}
</style>

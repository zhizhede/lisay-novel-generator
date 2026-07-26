<script setup lang="ts">
import { computed, ref, onMounted } from 'vue'
import { healthCheck } from '@/api/novel'
import { useUserStore } from '@/stores/user'

const userStore = useUserStore()

/** 欢迎语使用的显示名（昵称优先） */
const displayName = computed(() => {
  const u = userStore.userInfo
  if (!u) return '游客'
  return u.nickname || u.username || '游客'
})

const backendStatus = ref<'unknown' | 'ok' | 'fail'>('unknown')
const statusText = ref('未检测')

async function checkBackend() {
  try {
    await healthCheck()
    backendStatus.value = 'ok'
    statusText.value = '后端连通正常 ✅'
  } catch {
    backendStatus.value = 'fail'
    statusText.value = '后端不可达 ❌（请检查 Spring Boot 是否启动）'
  }
}

onMounted(() => {
  checkBackend()
})
</script>

<template>
  <div class="home">
    <el-card class="welcome-card">
      <template #header>
        <div class="card-header">
          <span>欢迎回来，{{ displayName }}</span>
        </div>
      </template>
      <p class="lead">
        Vue3 + TypeScript + Element Plus + Vue Router + Axios 已就绪。
      </p>
      <el-space wrap>
        <el-tag type="success">Vue 3.5</el-tag>
        <el-tag type="success">TypeScript</el-tag>
        <el-tag type="success">Vite 8</el-tag>
        <el-tag type="success">Element Plus</el-tag>
        <el-tag type="success">Vue Router 4</el-tag>
        <el-tag type="success">Axios</el-tag>
      </el-space>

      <el-divider />

      <div class="status-row">
        <span>后端健康检查：</span>
        <el-tag :type="backendStatus === 'ok' ? 'success' : backendStatus === 'fail' ? 'danger' : 'info'">
          {{ statusText }}
        </el-tag>
        <el-button size="small" @click="checkBackend">重新检测</el-button>
      </div>
    </el-card>

    <el-card class="quickstart">
      <template #header><span>快速开始</span></template>
      <ol>
        <li>确保 Spring Boot 后端运行在 <code>http://localhost:8080</code></li>
        <li>在 <code>src/api/</code> 目录下添加你的业务接口</li>
        <li>在 <code>src/views/</code> 下新建页面并在 <code>src/router/index.ts</code> 注册路由</li>
      </ol>
    </el-card>
  </div>
</template>

<style scoped>
.home {
  max-width: 960px;
  margin: 0 auto;
}
.welcome-card,
.quickstart {
  margin-bottom: 16px;
}
.card-header {
  font-weight: 600;
}
.lead {
  margin: 0 0 12px;
  color: #606266;
}
.status-row {
  display: flex;
  align-items: center;
  gap: 12px;
}
ol {
  padding-left: 20px;
  line-height: 1.9;
  color: #606266;
}
code {
  background: #f4f4f5;
  padding: 2px 6px;
  border-radius: 4px;
  font-size: 13px;
}
</style>
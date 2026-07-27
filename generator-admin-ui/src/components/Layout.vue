<script setup lang="ts">
import { useRouter, useRoute } from 'vue-router'
import {
  User,
  Lock,
  Connection,
  Cpu,
  InfoFilled,
  SwitchButton,
  Reading,
} from '@element-plus/icons-vue'
import { ElMessageBox, ElMessage } from 'element-plus'

const router = useRouter()
const route = useRoute()

const menus = [
  { path: '/users',                title: '用户管理',          icon: User },
  { path: '/roles',                title: '角色管理',          icon: Lock },
  { path: '/admin/ai/provider',    title: 'AI Provider',     icon: Connection },
  { path: '/admin/ai/model',       title: 'AI Model',        icon: Cpu },
  { path: '/admin/novel/projects', title: '小说项目管理',     icon: Reading },
  { path: '/about',                title: '关于',              icon: InfoFilled },
]

const adminName = localStorage.getItem('adminName') || '管理员'

function handleLogout() {
  ElMessageBox.confirm('确定要退出登录吗？', '提示', {
    type: 'warning',
    confirmButtonText: '退出',
    cancelButtonText: '取消',
  }).then(() => {
    localStorage.removeItem('token')
    localStorage.removeItem('adminName')
    ElMessage.success('已退出登录')
    router.push('/login')
  }).catch(() => {})
}
</script>

<template>
  <el-container class="layout-container">
    <el-aside width="220px" class="aside">
      <div class="logo">
        <span class="logo-icon">⚙️</span>
        <span class="logo-text">Admin Console</span>
      </div>
      <el-menu
        :default-active="route.path"
        router
        class="menu"
        background-color="#001529"
        text-color="#bfcbd9"
        active-text-color="#409eff"
      >
        <el-menu-item
          v-for="m in menus"
          :key="m.path"
          :index="m.path"
        >
          <el-icon><component :is="m.icon" /></el-icon>
          <template #title>{{ m.title }}</template>
        </el-menu-item>
      </el-menu>
    </el-aside>

    <el-container>
      <el-header class="header">
        <span class="page-title">{{ route.meta.title || 'Admin' }}</span>
        <div class="header-right">
          <span class="admin-name">{{ adminName }}</span>
          <el-button
            type="primary"
            link
            :icon="SwitchButton"
            @click="handleLogout"
          >
            退出
          </el-button>
        </div>
      </el-header>
      <el-main class="main">
        <slot />
      </el-main>
    </el-container>
  </el-container>
</template>

<style scoped>
.layout-container {
  height: 100vh;
}

.aside {
  background-color: #001529;
  color: #fff;
}

.logo {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 60px;
  padding: 0 16px;
  font-size: 16px;
  font-weight: 600;
  border-bottom: 1px solid #1f2d3d;
}

.logo-icon {
  font-size: 22px;
}

.menu {
  border-right: none;
}

.header {
  background-color: #fff;
  border-bottom: 1px solid #e6e6e6;
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.page-title {
  font-size: 18px;
  font-weight: 500;
  color: #303133;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 12px;
}

.admin-name {
  font-size: 14px;
  color: #606266;
}

.main {
  padding: 20px;
  background-color: #f5f7fa;
}
</style>

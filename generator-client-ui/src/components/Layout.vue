<script setup lang="ts">
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import {
  House,
  EditPen,
  Tools,
  InfoFilled,
  ArrowDown,
  ChatDotRound,
} from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { useUserStore } from '@/stores/user'

const router = useRouter()
const userStore = useUserStore()

const menus = [
  { path: '/', title: '首页', icon: House },
  { path: '/ai-chat-lab', title: 'AI 对话实验室', icon: ChatDotRound },
  { path: '/generate', title: '小说生成', icon: EditPen },
  { path: '/my-ai-config', title: '我的 AI 配置', icon: Tools },
  { path: '/about', title: '关于', icon: InfoFilled },
]

/** 显示用的用户名（昵称优先，缺省回退 username） */
const displayName = computed(() => {
  const u = userStore.userInfo
  if (!u) return '未登录'
  return u.nickname || u.username || '用户'
})

/** 头像 fallback 字符（昵称首字符） */
const avatarText = computed(() => {
  const name = displayName.value
  return name ? name.charAt(0).toUpperCase() : 'U'
})

/**
 * 登出处理。
 *
 * <p>用 {@code window.confirm} 而非 {@code ElMessageBox.confirm}：
 * <ul>
 *   <li>不受 Element Plus 按需 CSS 加载影响（弹窗 CSS 可能未注入）</li>
 *   <li>不受 z-index 覆盖影响</li>
 *   <li>同步 API，逻辑更简单</li>
 * </ul>
 */
function onLogout() {
  if (!window.confirm('确定要退出登录吗？')) return
  userStore.logout().then(() => {
    ElMessage.success('已退出登录')
    router.replace('/auth')
  }).catch((e) => {
    // clearLocal 已经在 userStore.logout 的 finally 里执行了，这里只提示
    ElMessage.error('退出登录时发生错误：' + (e?.message || '未知'))
    router.replace('/auth')
  })
}
</script>

<template>
  <el-container class="layout-container">
    <el-aside width="220px" class="aside">
      <div class="logo">
        <span class="logo-icon">📖</span>
        <span class="logo-text">Novel Generator</span>
      </div>
      <el-menu
        :default-active="$route.path"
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
        <span class="page-title">{{ $route.meta.title || 'Novel Generator' }}</span>
        <div class="header-right">
          <el-dropdown trigger="click">
            <div class="user-trigger">
              <el-avatar :size="32" class="avatar">{{ avatarText }}</el-avatar>
              <span class="user-name">{{ displayName }}</span>
              <el-icon class="caret"><ArrowDown /></el-icon>
            </div>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item disabled>
                  {{ userStore.userInfo?.username || '' }}
                </el-dropdown-item>
                <el-dropdown-item divided @click="onLogout">
                  退出登录
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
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
  padding: 0 20px;
}

.page-title {
  font-size: 18px;
  font-weight: 500;
  color: #303133;
}

.header-right {
  display: flex;
  align-items: center;
}

.user-trigger {
  display: flex;
  align-items: center;
  gap: 8px;
  cursor: pointer;
  padding: 4px 8px;
  border-radius: 4px;
  transition: background-color 0.2s;
}

.user-trigger:hover {
  background-color: #f5f7fa;
}

.avatar {
  background: #409eff;
  color: #fff;
  font-weight: 600;
}

.user-name {
  font-size: 14px;
  color: #303133;
  max-width: 120px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.caret {
  color: #909399;
}

.main {
  padding: 20px;
  background-color: #f5f7fa;
}
</style>
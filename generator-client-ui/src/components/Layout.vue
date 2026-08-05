<script setup lang="ts">
import { computed, ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import {
  House,
  EditPen,
  Tools,
  InfoFilled,
  ArrowDown,
  ChatDotRound,
  Reading,
  UserFilled,
  Compass,
  List,
  Tickets,
  Document,
  Coin,
  MagicStick,
} from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { useUserStore } from '@/stores/user'
import { hasPermission, getCachedPermissions, getCachedMe, fetchMyPermissions, type ClientMeVO } from '@/api/auth'

const router = useRouter()
const userStore = useUserStore()

// ──────────── 全部菜单（按 group 分组） ────────────

interface MenuItem {
  path: string
  title: string
  icon: any
  permission?: string
  group: string
}

const ALL_MENUS: MenuItem[] = [
  // 基础
  { path: '/', title: '首页', icon: House, group: '基础' },
  { path: '/ai-chat-lab', title: 'AI 对话实验室', icon: ChatDotRound, group: '基础' },
  { path: '/my-ai-config', title: '我的 AI 配置', icon: Tools, group: '基础' },

  // 5 库
  { path: '/my/projects', title: '项目库', icon: Reading,   permission: 'novel:my-project:list',          group: '5 库' },
  { path: '/my/characters', title: '角色档案', icon: UserFilled, permission: 'novel:my-character:list',        group: '5 库' },
  { path: '/my/worldbuilding', title: '世界观', icon: Compass, permission: 'novel:my-worldbuilding:list',    group: '5 库' },
  { path: '/my/outlines', title: '大纲库', icon: List,       permission: 'novel:my-outline:list',          group: '5 库' },
  { path: '/my/chapter-outlines', title: '细纲库', icon: Tickets, permission: 'novel:my-chapter-outline:list',  group: '5 库' },
  { path: '/my/chapters', title: '成品库（章节）', icon: Document, permission: 'novel:my-chapter:list',        group: '5 库' },
  { path: '/my/materials', title: '素材库', icon: Coin,     permission: 'novel:my-material:list',         group: '5 库' },
  { path: '/my/skill', title: 'Skill 库', icon: MagicStick, permission: 'novel:my-skill:list',            group: '5 库' },

  { path: '/about', title: '关于', icon: InfoFilled, group: '其他' },
]

// ──────────── 启动时拉权限 ────────────

const perms = ref<string[]>([])
const me = ref<ClientMeVO | null>(null)

async function refreshAuth() {
  try {
    // perms 走新端点 /api/client/me/permissions
    perms.value = await fetchMyPermissions()
    // me 走 userStore.fetchMe()（调 /api/me，由 ClientController 处理）
    if (userStore.isLoggedIn() && !userStore.userInfo) {
      try { await userStore.fetchMe() } catch { /* ignore */ }
    }
    // 把 userInfo 转成 ClientMeVO
    const u: any = userStore.userInfo
    if (u) {
      me.value = {
        userId: u.id,
        username: u.username,
        userType: 'USER',
        roles: u.roles || [],
      }
      localStorage.setItem('client_me', JSON.stringify(me.value))
    } else {
      me.value = getCachedMe()
    }
  } catch {
    perms.value = getCachedPermissions()
    me.value = getCachedMe()
  }
}

onMounted(refreshAuth)

// ──────────── 按权限过滤菜单 ────────────

const visibleMenus = computed(() =>
  ALL_MENUS.filter((m) => !m.permission || hasPermission(perms.value, m.permission))
)

// 把 5 库拆出单独展示
const fiveLibraryMenus = computed(() => visibleMenus.value.filter((m) => m.group === '5 库'))

interface MenuGroup {
  name: string
  icon: any
  items: MenuItem[]
}

const groupedMenus = computed<MenuGroup[]>(() => {
  const groups: Record<string, MenuItem[]> = {}
  for (const m of visibleMenus.value) {
    if (m.group === '5 库') continue
    if (!groups[m.group]) groups[m.group] = []
    groups[m.group].push(m)
  }
  return Object.entries(groups).map(([name, items]) => {
    const icon = items[0]?.icon || InfoFilled
    return { name, icon, items }
  })
})

// 5 库默认展开
const fiveLibraryOpen = ref(true)

// ──────────── 用户展示 ────────────

const displayName = computed(() => {
  const u = userStore.userInfo || me.value
  if (!u) return '未登录'
  return (u as any).nickname || (u as any).username || '用户'
})
const avatarText = computed(() => displayName.value.charAt(0).toUpperCase())

function onLogout() {
  if (!window.confirm('确定要退出登录吗？')) return
  userStore.logout().then(() => {
    ElMessage.success('已退出登录')
    router.replace('/auth')
  }).catch((e) => {
    ElMessage.error('退出登录时发生错误：' + (e?.message || '未知'))
    router.replace('/auth')
  })
}
</script>

<template>
  <el-container class="layout-container">
    <el-aside width="240px" class="aside">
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
        :default-openeds="['5 库']"
      >
        <el-sub-menu v-for="g in groupedMenus" :key="g.name" :index="g.name">
          <template #title>
            <el-icon><component :is="g.icon" /></el-icon>
            <span>{{ g.name }}</span>
          </template>
          <el-menu-item v-for="m in g.items" :key="m.path" :index="m.path">
            <el-icon><component :is="m.icon" /></el-icon>
            <template #title>{{ m.title }}</template>
          </el-menu-item>
        </el-sub-menu>

        <el-sub-menu index="5 库" v-if="fiveLibraryMenus.length">
          <template #title>
            <el-icon><MagicStick /></el-icon>
            <span>5 库（写小说）</span>
          </template>
          <el-menu-item v-for="m in fiveLibraryMenus" :key="m.path" :index="m.path">
            <el-icon><component :is="m.icon" /></el-icon>
            <template #title>{{ m.title }}</template>
          </el-menu-item>
        </el-sub-menu>
      </el-menu>
    </el-aside>

    <el-container>
      <el-header class="header">
        <span class="page-title">{{ $route.meta.title || 'Novel Generator' }}</span>
        <div class="header-right">
          <el-tag v-if="perms.length" type="success" size="small">
            {{ perms.length }} 权限
          </el-tag>
          <el-dropdown trigger="click">
            <div class="user-trigger">
              <el-avatar :size="32" class="avatar">{{ avatarText }}</el-avatar>
              <span class="user-name">{{ displayName }}</span>
              <el-icon class="caret"><ArrowDown /></el-icon>
            </div>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item disabled>{{ userStore.userInfo?.username || me?.username || '' }}</el-dropdown-item>
                <el-dropdown-item divided @click="onLogout">退出登录</el-dropdown-item>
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
.layout-container { height: 100vh; }
.aside { background-color: #001529; color: #fff; }
.logo { display: flex; align-items: center; gap: 8px; height: 60px; padding: 0 16px; font-size: 16px; font-weight: 600; border-bottom: 1px solid #1f2d3d; }
.logo-icon { font-size: 22px; }
.menu { border-right: none; }
.header { background-color: #fff; border-bottom: 1px solid #e6e6e6; display: flex; align-items: center; justify-content: space-between; padding: 0 20px; }
.page-title { font-size: 18px; font-weight: 500; color: #303133; }
.header-right { display: flex; align-items: center; gap: 12px; }
.user-trigger { display: flex; align-items: center; gap: 8px; cursor: pointer; padding: 4px 8px; border-radius: 4px; }
.user-trigger:hover { background-color: #f5f7fa; }
.avatar { background: #409eff; color: #fff; font-weight: 600; }
.user-name { font-size: 14px; color: #303133; max-width: 120px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.caret { color: #909399; }
.main { padding: 20px; background-color: #f5f7fa; }
</style>
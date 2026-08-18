<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import {
  User,
  Lock,
  Connection,
  Cpu,
  CollectionTag,
  Files,
  InfoFilled,
  SwitchButton,
  Reading,
  UserFilled,
  Compass,
  List,
  Tickets,
  Document,
  Coin,
  MagicStick,
} from '@element-plus/icons-vue'
import { ElMessageBox, ElMessage } from 'element-plus'
import { hasPermission, getCachedPermissions, getCachedMe, type AdminMeVO } from '@/api/auth'
import NsgFlowStepper, { type FlowStep } from './NsgFlowStepper.vue'

// 5 库创作链（NSG 设计系统核心 UX）
const flowSteps = computed<FlowStep[]>(() => {
  const path = route.path
  const isFiveLib = path.startsWith('/admin/novel/')

  // 根据当前路由判定当前步骤（粗略，后续接真实项目进度）
  const steps: FlowStep[] = [
    { key: 'project',     label: '立项', icon: Reading,    status: 'done',    href: '/admin/novel/projects' },
    { key: 'worldview',   label: '设定', icon: Compass,    status: isFiveLib ? 'done' : 'pending', href: '/admin/novel/worldbuilding' },
    { key: 'character',   label: '人物', icon: UserFilled, status: 'done',    href: '/admin/novel/characters' },
    { key: 'outline',     label: '剧情', icon: List,       status: 'pending', href: '/admin/novel/outlines' },
    { key: 'chapter-outline', label: '场景', icon: Tickets, status: 'pending', href: '/admin/novel/chapter-outlines' },
    { key: 'chapter',     label: '章节', icon: Document,   status: 'pending', href: '/admin/novel/chapters' },
    { key: 'material',    label: '扩展', icon: Coin,       status: 'pending', href: '/admin/novel/material' },
  ]

  // 简单高亮匹配
  const matchMap: Record<string, string> = {
    '/admin/novel/projects': 'project',
    '/admin/novel/worldbuilding': 'worldview',
    '/admin/novel/characters': 'character',
    '/admin/novel/outlines': 'outline',
    '/admin/novel/chapter-outlines': 'chapter-outline',
    '/admin/novel/chapters': 'chapter',
    '/admin/novel/material': 'material',
  }
  const currentKey = matchMap[path]
  if (currentKey) {
    let foundCurrent = false
    for (const s of steps) {
      if (foundCurrent) {
        s.status = 'pending'
      } else if (s.key === currentKey) {
        s.status = 'current'
        foundCurrent = true
      }
    }
  }
  return steps
})

const router = useRouter()
const route = useRoute()

// ──────────── 全部菜单（按 group 分组） ────────────

interface MenuItem {
  path: string
  title: string
  icon: any
  permission?: string
  group: string
}

const ALL_MENUS: MenuItem[] = [
  // 基础管理
  { path: '/users',                title: '用户管理',          icon: User,         permission: 'admin:user:list',      group: '基础管理' },
  { path: '/roles',                title: '角色管理',          icon: Lock,         permission: 'admin:role:list',      group: '基础管理' },

  // AI 配置
  { path: '/admin/ai/provider',    title: 'AI Provider',     icon: Connection,   permission: 'ai:provider:list', group: 'AI 配置' },
  { path: '/admin/ai/model',       title: 'AI Model',        icon: Cpu,          permission: 'ai:model:list',  group: 'AI 配置' },
  { path: '/admin/ai/skill',       title: 'Skill 库',          icon: CollectionTag,permission: 'ai:skill:list',        group: 'AI 配置' },
  { path: '/admin/template',       title: '模板库',            icon: Files,        permission: 'novel:template:list',  group: 'AI 配置' },

  // 5 库（小说）
  { path: '/admin/novel/projects',         title: '项目库',     icon: Reading,   permission: 'novel:project:list',        group: '5 库' },
  { path: '/admin/novel/characters',       title: '角色档案',   icon: UserFilled,permission: 'novel:character:list',      group: '5 库' },
  { path: '/admin/novel/worldbuilding',    title: '世界观',     icon: Compass,  permission: 'novel:worldbuilding:list',  group: '5 库' },
  { path: '/admin/novel/outlines',         title: '大纲库',     icon: List,     permission: 'novel:outline:list',        group: '5 库' },
  { path: '/admin/novel/chapter-outlines', title: '细纲库',     icon: Tickets,  permission: 'novel:chapter-outline:list',group: '5 库' },
  { path: '/admin/novel/chapters',         title: '成品库',     icon: Document, permission: 'novel:chapter:list',        group: '5 库' },
  { path: '/admin/novel/material',         title: '素材库',     icon: Coin,     permission: 'novel:material:list',      group: '5 库' },

  // 其他
  { path: '/about',                title: '关于',              icon: InfoFilled,  group: '其他' },
]

// ──────────── 启动时拉权限 + 缓存 ────────────

const adminPermissions = ref<string[]>([])
const adminMe = ref<AdminMeVO | null>(null)
const adminName = ref('管理员')

async function refreshAuth() {
  // 启动时一次性拉完
  const { loadAuthContext } = await import('@/api/auth')
  try {
    const { me, perms } = await loadAuthContext()
    adminMe.value = me
    adminPermissions.value = perms
    adminName.value = me.username || '管理员'
  } catch (e: any) {
    // 401 等会由全局拦截器处理；这里仅 fallback
    adminPermissions.value = getCachedPermissions()
    adminMe.value = getCachedMe()
    adminName.value = adminMe.value?.username || localStorage.getItem('adminName') || '管理员'
  }
}

// ──────────── 按权限过滤的菜单（5 库分组） ────────────

const visibleMenus = computed(() =>
  ALL_MENUS.filter((m) => !m.permission || hasPermission(adminPermissions.value, m.permission))
)

// 把 5 库的 7 个菜单单独拆出（用户高亮要求）
const fiveLibraryMenus = computed(() =>
  visibleMenus.value.filter((m) => m.group === '5 库')
)

interface MenuGroup {
  name: string
  icon: any
  items: MenuItem[]
}

const groupedMenus = computed<MenuGroup[]>(() => {
  const groups: Record<string, MenuItem[]> = {}
  for (const m of visibleMenus.value) {
    if (m.group === '5 库') continue // 5 库单独展示
    if (!groups[m.group]) groups[m.group] = []
    groups[m.group].push(m)
  }
  return Object.entries(groups).map(([name, items]) => {
    const icon = items[0]?.icon || InfoFilled
    return { name, icon, items }
  })
})

// 5 库高亮：默认收起
const fiveLibraryOpen = ref(true)

onMounted(refreshAuth)

// ──────────── 退出登录 ────────────

function handleLogout() {
  ElMessageBox.confirm('确定要退出登录吗？', '提示', {
    type: 'warning',
    confirmButtonText: '退出',
    cancelButtonText: '取消',
  }).then(() => {
    localStorage.removeItem('token')
    localStorage.removeItem('adminName')
    localStorage.removeItem('refreshToken')
    const { clearAuthCache } = require('@/api/auth')
    clearAuthCache()
    ElMessage.success('已退出登录')
    router.push('/login')
  }).catch(() => {})
}
</script>

<template>
  <el-container class="layout-container">
    <el-aside width="240px" class="aside">
      <div class="logo">
        <span class="logo-icon">⚙️</span>
        <span class="logo-text">Novel Admin</span>
      </div>
      <el-menu
        :default-active="route.path"
        router
        class="menu"
        background-color="#001529"
        text-color="#bfcbd9"
        active-text-color="#409eff"
        :collapse-transition="false"
      >
        <!-- 分组菜单：基础管理 / AI 配置 / 其他 -->
        <el-sub-menu
          v-for="g in groupedMenus"
          :key="g.name"
          :index="g.name"
        >
          <template #title>
            <el-icon><component :is="g.icon" /></el-icon>
            <span>{{ g.name }}</span>
          </template>
          <el-menu-item
            v-for="m in g.items"
            :key="m.path"
            :index="m.path"
          >
            <el-icon><component :is="m.icon" /></el-icon>
            <template #title>{{ m.title }}</template>
          </el-menu-item>
        </el-sub-menu>

        <!-- 5 库（高亮：单独分组，魔法棒图标） -->
        <el-sub-menu index="5 库" v-if="fiveLibraryMenus.length" v-model:default-openeds="fiveLibraryOpen">
          <template #title>
            <el-icon><MagicStick /></el-icon>
            <span>5 库（模板化生成）</span>
          </template>
          <el-menu-item
            v-for="m in fiveLibraryMenus"
            :key="m.path"
            :index="m.path"
          >
            <el-icon><component :is="m.icon" /></el-icon>
            <template #title>{{ m.title }}</template>
          </el-menu-item>
        </el-sub-menu>
      </el-menu>
    </el-aside>

    <el-container>
      <el-header class="header">
        <span class="page-title">{{ route.meta.title || 'Admin' }}</span>
        <div class="header-right">
          <el-tag v-if="adminPermissions.length" type="success" size="small">
            {{ adminPermissions.length }} 权限
          </el-tag>
          <span class="admin-name">{{ adminName }}</span>
          <el-button type="primary" link :icon="SwitchButton" @click="handleLogout">退出</el-button>
        </div>
      </el-header>
      <el-main class="main">
        <NsgFlowStepper
          v-if="route.path.startsWith('/admin/novel/')"
          :steps="flowSteps"
          :current="flowSteps.findIndex((s) => s.status === 'current')"
        />
        <slot />
      </el-main>
    </el-container>
  </el-container>
</template>

<style scoped>
.layout-container { height: 100vh; }
.aside { background-color: #001529; color: #fff; }
.logo {
  display: flex; align-items: center; gap: 8px;
  height: 60px; padding: 0 16px;
  font-size: 16px; font-weight: 600;
  border-bottom: 1px solid #1f2d3d;
}
.logo-icon { font-size: 22px; }
.menu { border-right: none; }
.header {
  background-color: #fff; border-bottom: 1px solid #e6e6e6;
  display: flex; align-items: center; justify-content: space-between;
}
.page-title { font-size: 18px; font-weight: 500; color: #303133; }
.header-right { display: flex; align-items: center; gap: 12px; }
.admin-name { font-size: 14px; color: #606266; }
.main { padding: 20px; background-color: #f5f7fa; }
</style>
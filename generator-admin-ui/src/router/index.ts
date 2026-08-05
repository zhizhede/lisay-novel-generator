import { createRouter, createWebHistory } from 'vue-router'
import type { RouteRecordRaw } from 'vue-router'
import { hasPermission } from '@/api/auth'

const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/Login.vue'),
    meta: { title: '管理员登录', withoutLayout: true },
  },
  {
    path: '/forbidden',
    name: 'Forbidden',
    component: () => import('@/views/Forbidden.vue'),
    meta: { title: '无权限', withoutLayout: true },
  },
  {
    path: '/',
    redirect: '/users',
  },

  // ───── 基础管理 ─────
  {
    path: '/users',
    name: 'UserManagement',
    component: () => import('@/views/UserManagement.vue'),
    meta: { title: '用户管理', icon: 'User', permission: 'admin:user:list', group: '基础管理' },
  },
  {
    path: '/roles',
    name: 'RoleManagement',
    component: () => import('@/views/RoleManagement.vue'),
    meta: { title: '角色管理', icon: 'Lock', permission: 'admin:role:list', group: '基础管理' },
  },

  // ───── AI 配置 ─────
  {
    path: '/admin/ai/provider',
    name: 'AiProviderManagement',
    component: () => import('@/views/AiProviderManagement.vue'),
    meta: { title: 'AI Provider', icon: 'Connection', permission: 'admin:ai:provider:list', group: 'AI 配置' },
  },
  {
    path: '/admin/ai/model',
    name: 'AiModelManagement',
    component: () => import('@/views/AiModelManagement.vue'),
    meta: { title: 'AI Model', icon: 'Cpu', permission: 'admin:ai:model:list', group: 'AI 配置' },
  },
  {
    path: '/admin/ai/skill',
    name: 'AiSkillManagement',
    component: () => import('@/views/AiSkillManagement.vue'),
    meta: { title: 'Skill 库（系统提示词）', icon: 'CollectionTag', permission: 'ai:skill:list', group: 'AI 配置' },
  },
  {
    path: '/admin/template',
    name: 'TemplateLibrary',
    component: () => import('@/views/TemplateLibrary.vue'),
    meta: { title: '模板库（Skeleton）', icon: 'Files', permission: 'novel:template:list', group: 'AI 配置' },
  },

  // ───── 5 库 ─────
  {
    path: '/admin/novel/projects',
    name: 'NovelProjectManagement',
    component: () => import('@/views/NovelProjectManagement.vue'),
    meta: { title: '小说项目管理', icon: 'Reading', permission: 'novel:project:list', group: '小说' },
  },
  {
    path: '/admin/novel/characters',
    name: 'NovelCharacterManagement',
    component: () => import('@/views/NovelCharacterManagement.vue'),
    meta: { title: '角色档案（5 层结构）', icon: 'UserFilled', permission: 'novel:character:list', group: '小说' },
  },
  {
    path: '/admin/novel/worldbuilding',
    name: 'NovelWorldbuildingManagement',
    component: () => import('@/views/NovelWorldbuildingManagement.vue'),
    meta: { title: '世界观（7 维度）', icon: 'Compass', permission: 'novel:worldbuilding:list', group: '小说' },
  },
  {
    path: '/admin/novel/outlines',
    name: 'NovelOutlineManagement',
    component: () => import('@/views/NovelOutlineManagement.vue'),
    meta: { title: '大纲库（卷+情节点）', icon: 'List', permission: 'novel:outline:list', group: '小说' },
  },
  {
    path: '/admin/novel/chapter-outlines',
    name: 'NovelChapterOutlineManagement',
    component: () => import('@/views/NovelChapterOutlineManagement.vue'),
    meta: { title: '细纲库（场景级 JSON）', icon: 'Tickets', permission: 'novel:chapter-outline:list', group: '小说' },
  },
  {
    path: '/admin/novel/chapters',
    name: 'NovelChapterManagement',
    component: () => import('@/views/NovelChapterManagement.vue'),
    meta: { title: '成品库 · 章节（SPI）', icon: 'Document', permission: 'novel:chapter:list', group: '小说' },
  },
  {
    path: '/admin/novel/material',
    name: 'NovelMaterialManagement',
    component: () => import('@/views/NovelMaterialManagement.vue'),
    meta: { title: '素材库（11 类目）', icon: 'Coin', permission: 'novel:material:list', group: '小说' },
  },

  // ───── 其他 ─────
  {
    path: '/about',
    name: 'About',
    component: () => import('@/views/About.vue'),
    meta: { title: '关于', icon: 'InfoFilled' },
  },
  {
    path: '/:pathMatch(.*)*',
    redirect: '/users',
  },
]

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes,
})

/** 路由守卫：登录态 + 权限码双重校验。 */
router.beforeEach((to, _from, next) => {
  const token = localStorage.getItem('token')

  // 1. 登录页直通
  if (to.path === '/login') {
    if (token) return next('/users')
    return next()
  }

  // 2. 未登录强制跳登录页
  if (!token) {
    return next('/login')
  }

  // 3. 公开页（403 / 404）放行
  if (to.meta?.withoutLayout) {
    return next()
  }

  // 4. 权限校验：未声明 permission 的页面放行；有声明则查缓存的权限码
  const required = to.meta?.permission as string | undefined
  if (!required) {
    return next()
  }

  // 从缓存取权限（启动时已拉一次）
  const cached: string[] = (() => {
    try {
      return JSON.parse(localStorage.getItem('admin_permissions') || '[]')
    } catch {
      return []
    }
  })()

  if (hasPermission(cached, required)) {
    return next()
  }
  console.warn(`[Router] 拒绝访问 ${to.path}，缺少权限: ${required}`)
  return next('/forbidden')
})

router.afterEach((to) => {
  const title = to.meta.title as string | undefined
  document.title = title ? `${title} - Admin Console` : 'Admin Console'
})

export default router
import { createRouter, createWebHistory } from 'vue-router'
import type { RouteRecordRaw } from 'vue-router'
import { TOKEN_KEY } from '@/stores/user'

declare module 'vue-router' {
  interface RouteMeta {
    /** 页面标题（浏览器标题栏） */
    title?: string
    /** 侧边栏菜单图标名（element-plus 图标） */
    icon?: string
    /**
     * 是否跳过主 Layout（用于登录/注册等独立全屏页）。
     * 设置后 App.vue 将不会包裹 Layout 组件。
     */
    withoutLayout?: boolean
    /**
     * 是否需要登录才能访问。
     * - true（默认）：未登录跳转 /auth?redirect=当前路径
     * - false：公开路由（如登录/注册）
     */
    requiresAuth?: boolean
  }
}

const routes: RouteRecordRaw[] = [
  // 登录 / 注册（独立全屏页，无需登录）
  {
    path: '/auth',
    name: 'Auth',
    component: () => import('@/views/Auth.vue'),
    meta: { title: '登录注册', withoutLayout: true, requiresAuth: false },
  },
  // 业务路由（默认需要登录）
  {
    path: '/',
    name: 'Home',
    component: () => import('@/views/Home.vue'),
    meta: { title: '首页', icon: 'House', requiresAuth: true },
  },
  {
    path: '/generate',
    name: 'NovelGenerate',
    component: () => import('@/views/NovelGenerate.vue'),
    meta: { title: '小说生成', icon: 'EditPen', requiresAuth: true },
  },
  {
    path: '/ai-chat-lab',
    name: 'AiChatLab',
    component: () => import('@/views/AiChatLab.vue'),
    meta: { title: 'AI 对话实验室', icon: 'ChatDotRound', requiresAuth: true },
  },
  {
    path: '/my-ai-config',
    name: 'MyAiConfig',
    component: () => import('@/views/MyAiConfig.vue'),
    meta: { title: '我的 AI 配置', icon: 'Tools', requiresAuth: true },
  },
  {
    path: '/about',
    name: 'About',
    component: () => import('@/views/About.vue'),
    meta: { title: '关于', icon: 'InfoFilled', requiresAuth: true },
  },
  // P4 角色档案 SSE 流式生成
  {
    path: '/character-profile',
    name: 'CharacterProfile',
    component: () => import('@/views/CharacterProfile.vue'),
    meta: { title: '角色档案生成 (P4 SSE)', icon: 'User', requiresAuth: true },
  },
  // 兜底：未知路径重定向到首页（让路由守卫处理登录态）
  {
    path: '/:pathMatch(.*)*',
    redirect: '/',
  },
]

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes,
})

// ====== 全局路由守卫：登录态校验 ======
router.beforeEach((to) => {
  const hasToken = !!localStorage.getItem(TOKEN_KEY)

  // /auth 是登录/注册页：未登录可访问，已登录跳走
  if (to.name === 'Auth') {
    return hasToken ? { path: '/' } : true
  }

  // 业务路由（requiresAuth 默认 true）：未登录 → 重定向 /auth?redirect=...
  if (!hasToken) {
    return {
      path: '/auth',
      query: to.fullPath !== '/' ? { redirect: to.fullPath } : undefined,
    }
  }

  return true
})

// 路由切换后更新页面标题
router.afterEach((to) => {
  const title = to.meta.title as string | undefined
  document.title = title ? `${title} - Novel Generator` : 'Novel Generator'
})

export default router
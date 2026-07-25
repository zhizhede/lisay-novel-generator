import { createRouter, createWebHistory } from 'vue-router'
import type { RouteRecordRaw } from 'vue-router'

const routes: RouteRecordRaw[] = [
  {
    path: '/',
    name: 'Home',
    component: () => import('@/views/Home.vue'),
    meta: { title: '首页', icon: 'House' },
  },
  {
    path: '/generate',
    name: 'NovelGenerate',
    component: () => import('@/views/NovelGenerate.vue'),
    meta: { title: '小说生成', icon: 'EditPen' },
  },
  {
    path: '/my-ai-config',
    name: 'MyAiConfig',
    component: () => import('@/views/MyAiConfig.vue'),
    meta: { title: '我的 AI 配置', icon: 'Tools' },
  },
  {
    path: '/about',
    name: 'About',
    component: () => import('@/views/About.vue'),
    meta: { title: '关于', icon: 'InfoFilled' },
  },
]

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes,
})

// 路由切换后更新页面标题
router.afterEach((to) => {
  const title = to.meta.title as string | undefined
  document.title = title ? `${title} - Novel Generator` : 'Novel Generator'
})

export default router
import { createRouter, createWebHistory } from 'vue-router'
import type { RouteRecordRaw } from 'vue-router'
import { hasPermission } from '@/api/auth'

const routes: RouteRecordRaw[] = [
  { path: '/auth', name: 'Auth', component: () => import('@/views/Auth.vue'), meta: { title: '用户登录', withoutLayout: true } },
  { path: '/forbidden', name: 'Forbidden', component: () => import('@/views/Forbidden.vue'), meta: { title: '无权限', withoutLayout: true } },
  { path: '/', name: 'Home', component: () => import('@/views/Home.vue'), meta: { title: '首页' } },

  // 基础
  { path: '/ai-chat-lab', name: 'AiChatLab', component: () => import('@/views/AiChatLab.vue'), meta: { title: 'AI 对话实验室', permission: 'novel:my-ai-chat:invoke' } },
  { path: '/my-ai-config', name: 'MyAiConfig', component: () => import('@/views/MyAiConfig.vue'), meta: { title: '我的 AI 配置' } },

  // 5 库
  { path: '/my/projects',         name: 'MyProjects',          component: () => import('@/views/MyProjects.vue'),         meta: { title: '项目库',     permission: 'novel:my-project:list' } },
  { path: '/my/characters',       name: 'MyCharacters',        component: () => import('@/views/MyCharacters.vue'),       meta: { title: '角色档案',   permission: 'novel:my-character:list' } },
  { path: '/my/outlines',         name: 'MyOutlines',          component: () => import('@/views/MyOutlines.vue'),         meta: { title: '大纲库',     permission: 'novel:my-outline:list' } },
  { path: '/my/chapter-outlines', name: 'MyChapterOutlines',   component: () => import('@/views/MyChapterOutlines.vue'), meta: { title: '细纲库',     permission: 'novel:my-chapter-outline:list' } },
  { path: '/my/chapters',         name: 'MyChapters',          component: () => import('@/views/MyChapters.vue'),         meta: { title: '成品库',     permission: 'novel:my-chapter:list' } },
  { path: '/my/materials',        name: 'MyMaterials',         component: () => import('@/views/MyMaterials.vue'),        meta: { title: '素材库',     permission: 'novel:my-material:list' } },
  { path: '/my/skill',            name: 'MySkill',             component: () => import('@/views/CharacterProfile.vue'),  meta: { title: '角色档案 5 层流式', permission: 'novel:my-character:generate-stream' } },

  // 其他
  { path: '/generate', name: 'NovelGenerate', component: () => import('@/views/NovelGenerate.vue'), meta: { title: '小说生成' } },

  // P4 小说解析（M2.8）
  { path: '/client/parse/upload',          name: 'ParseUpload',          component: () => import('@/views/ParseUpload.vue'),  meta: { title: '小说解析 · 上传',     permission: 'novel:parser:list' } },
  { path: '/client/parse/progress/:jobId', name: 'ParseProgress',        component: () => import('@/views/ParseProgress.vue'), meta: { title: '小说解析 · 进度',     permission: 'novel:parser:stream' } },
  { path: '/client/parse/result/:jobId',   name: 'ParseResult',          component: () => import('@/views/ParseResult.vue'),   meta: { title: '小说解析 · 结果',     permission: 'novel:parser:get' } },

  { path: '/about', name: 'About', component: () => import('@/views/About.vue'), meta: { title: '关于' } },
  { path: '/:pathMatch(.*)*', redirect: '/' },
]

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes,
})

router.beforeEach((to, _from, next) => {
  const token = localStorage.getItem('token') || localStorage.getItem('client_token')
  if (to.path === '/auth') {
    if (token) return next('/')
    return next()
  }
  if (!token) return next('/auth')
  if (to.meta?.withoutLayout) return next()
  const required = to.meta?.permission as string | undefined
  if (!required) return next()
  const cached: string[] = (() => {
    try { return JSON.parse(localStorage.getItem('client_permissions') || '[]') } catch { return [] }
  })()
  if (hasPermission(cached, required)) return next()
  console.warn(`[Router] 拒绝访问 ${to.path}，缺少权限: ${required}`)
  return next('/forbidden')
})

router.afterEach((to) => {
  const title = to.meta.title as string | undefined
  document.title = title ? `${title} - Novel Generator` : 'Novel Generator'
})

export default router
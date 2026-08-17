import { createRouter, createWebHistory } from 'vue-router'
import type { RouteRecordRaw } from 'vue-router'
import { hasPermission } from '@/api/auth'
import { usePermissionStore } from '@/stores/permission'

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
  { path: '/my/skill',            name: 'MySkill',             component: () => import('@/views/MySkill.vue'),           meta: { title: 'Skill 库（只读）', permission: 'novel:my-skill:list' } },

  // 其他
  { path: '/generate', name: 'NovelGenerate', component: () => import('@/views/NovelGenerate.vue'), meta: { title: '小说生成' } },

  // P4 小说解析（M2.8）—— 三个页面互相独立、随时可跳：
  //   上传：永远从 0 步开始
  //   进度：不带 :jobId 时进入"任务选择器"；带 :jobId 时进入指定任务的实时进度
  //   结果：不带 :jobId 时进入"任务选择器"；带 :jobId 时进入指定任务的解析结果
  { path: '/client/parse/upload',          name: 'ParseUpload',          component: () => import('@/views/ParseUpload.vue'),   meta: { title: '小说解析 · 上传',  permission: 'novel:parser:list' } },
  { path: '/client/parse/progress',        name: 'ParseProgressIndex',   component: () => import('@/views/ParseProgress.vue'), meta: { title: '小说解析 · 进度',  permission: 'novel:parser:stream' } },
  { path: '/client/parse/progress/:jobId', name: 'ParseProgress',        component: () => import('@/views/ParseProgress.vue'), meta: { title: '小说解析 · 进度',  permission: 'novel:parser:stream' } },
  { path: '/client/parse/result',          name: 'ParseResultIndex',     component: () => import('@/views/ParseResult.vue'),   meta: { title: '小说解析 · 结果',  permission: 'novel:parser:get' } },
  { path: '/client/parse/result/:jobId',   name: 'ParseResult',          component: () => import('@/views/ParseResult.vue'),   meta: { title: '小说解析 · 结果',  permission: 'novel:parser:get' } },

  { path: '/about', name: 'About', component: () => import('@/views/About.vue'), meta: { title: '关于' } },
  { path: '/:pathMatch(.*)*', redirect: '/' },
]

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes,
})

/**
 * 路由守卫（async）。
 *
 * <p>权限判断顺序：
 * <ol>
 *   <li>白名单（/auth、/forbidden）</li>
 *   <li>token 缺失 → /auth</li>
 *   <li>withoutLayout 标记 → 跳过 layout 检查</li>
 *   <li>无 meta.permission → 放行</li>
 *   <li><b>await {@code permissionStore.ensureLoaded()} → 读 store.perms</b>（彻底解决
 *       "Layout 异步 onMounted 写 localStorage、守卫同步读 localStorage" 的竞态）</li>
 *   <li>命中放行；未命中 / fetch 失败且无 cache → /forbidden</li>
 * </ol>
 *
 * <p>注意：守卫返回 Promise<NavigationFailure | undefined | void>，所以可以 async。
 */
router.beforeEach(async (to, _from, next) => {
  // 1) 白名单
  if (to.path === '/auth' || to.path === '/forbidden') return next()

  // 2) 登录态：无 token 匿名放行
  //    匿名访客可直接访问 client 端页面（AI 对话等无状态能力匿名可用）；
  //    5 库等依赖历史数据的页面内部渲染 LoginGuide 引导，不在此处拦截。
  //    注意：匿名时不能进权限校验分支（ensureLoaded 会发请求 → 401 → 误跳登录）。
  const token = localStorage.getItem('token') || localStorage.getItem('client_token')
  if (!token) return next()

  // 3) 不需要 layout 的页面（如权限被踢后还能用）
  if (to.meta?.withoutLayout) return next()

  // 4) 没声明权限的页面 → 直接放行
  const required = to.meta?.permission as string | undefined
  if (!required) return next()

  // 5) 等权限加载完（store 首次访问会触发 fetch；并发安全）
  const permStore = usePermissionStore()
  const perms = await permStore.ensureLoaded()

  // 6) 命中放行
  if (hasPermission(perms, required)) return next()

  // 7) 未命中：fetch 失败且 cache 为空 → 跳 /forbidden；否则提示也跳
  console.warn(`[Router] 拒绝访问 ${to.path}，缺少权限: ${required}`)
  return next('/forbidden')
})

router.afterEach((to) => {
  const title = to.meta.title as string | undefined
  document.title = title ? `${title} - Novel Generator` : 'Novel Generator'
})

export default router
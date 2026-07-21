import { createRouter, createWebHistory } from 'vue-router'
import type { RouteRecordRaw } from 'vue-router'

const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/Login.vue'),
    meta: { title: '管理员登录', withoutLayout: true },
  },
  {
    path: '/',
    redirect: '/users',
  },
  {
    path: '/users',
    name: 'UserManagement',
    component: () => import('@/views/UserManagement.vue'),
    meta: { title: '用户管理', icon: 'User' },
  },
  {
    path: '/roles',
    name: 'RoleManagement',
    component: () => import('@/views/RoleManagement.vue'),
    meta: { title: '角色管理', icon: 'Lock' },
  },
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

// 路由守卫：未登录强制跳登录页
router.beforeEach((to, _from, next) => {
  const token = localStorage.getItem('token')
  if (!token && to.path !== '/login') {
    next('/login')
  } else if (token && to.path === '/login') {
    next('/users')
  } else {
    next()
  }
})

router.afterEach((to) => {
  const title = to.meta.title as string | undefined
  document.title = title ? `${title} - Admin Console` : 'Admin Console'
})

export default router

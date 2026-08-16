import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'
import App from './App.vue'
import router from './router'
import { usePermissionStore } from './stores/permission'

// NSG 设计系统：先 Tokens，再 Element Plus 覆写，再弹窗规范，最后业务样式
import './assets/theme/tokens.css'
import './assets/theme/element-overrides.css'
import './assets/theme/dialog.css'
import './assets/main.css'

const app = createApp(App)
const pinia = createPinia()
app.use(pinia)
// Element Plus 全量注册：所有 <el-*> 组件由这里提供，不再走按需 import，
// 避免首次访问新组件时触发 vite "optimized dependencies changed. reloading"。
app.use(ElementPlus)
app.use(router)
app.mount('#app')

/**
 * 启动时触发权限预加载（异步，不 await）。
 *
 * <p>守卫是同步的，但能通过 {@code usePermissionStore().ensureLoaded()} 在守卫内
 * await 拉取。这里在 mount 后立刻 fire-and-forget 一次，目的是让用户第一次路由
 * 守卫检查时大概率已完成（如慢，守卫会再 await 一次，不会出现"守卫读完空 cache → 跳
 * /forbidden"的竞态）。
 *
 * <p>同步预读 localStorage cache 是为了 store 初始化时就有值（覆盖已登录后刷新页面的场景）。
 */
usePermissionStore().ensureLoaded().catch(() => {
  /* 守卫会在 ensureLoaded 里再处理 */
})
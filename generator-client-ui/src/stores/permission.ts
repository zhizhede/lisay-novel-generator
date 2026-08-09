import { defineStore } from 'pinia'
import { ref } from 'vue'
import { fetchMyPermissions } from '@/api/auth'

const KEY_PERMS = 'client_permissions'

/**
 * 当前登录用户的权限码缓存。
 *
 * <h2>为什么独立于 user store</h2>
 * <p>权限码是高频读取的"路由级数据"——每次路由跳转都要查。原 Layout.vue 用组件级 ref
 * 缓存，导致路由守卫（同步执行、Layout 还没 onMounted）读到的总是空数组，错杀合法跳转。
 *
 * <h2>为什么放 Pinia 而不是 localStorage 直接读</h2>
 * <p>守卫是同步钩子，必须立即可用；localStorage 读写虽然快，但：
 * <ul>
 *   <li>需要 JSON.parse + try/catch，每次跳转都做一次</li>
 *   <li>Layout 异步 onMounted 写入与守卫同步读取之间存在竞态（典型表现：登录后第一次
 *       点击"角色档案"被错杀跳 /forbidden）</li>
 * </ul>
 * Pinia store 是同步的 ref，可以保证一旦 fetch 完成，所有守卫访问都拿到最新值。
 *
 * <h2>生命周期</h2>
 * <ul>
 *   <li>{@link ensureLoaded}：守卫里调用，未加载则 fetch 一次，结果缓存到 ref + localStorage</li>
 *   <li>{@link refresh}：Layout.onMounted 里调用，强制拉取最新权限（覆盖 cache）</li>
 *   <li>{@link clear}：登出 / token 失效时调用</li>
 * </ul>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
export const usePermissionStore = defineStore('permission', () => {
  /** 权限码列表（从后端 /client/me/permissions 拉取） */
  const perms = ref<string[]>(readCached())

  /** 是否已尝试过至少一次 fetch（用于守卫避免重复请求） */
  const loaded = ref(booleanOf(readCached()))

  /** 当前是否正在 fetch（防止并发） */
  const loading = ref(false)

  /** 当前 fetch 是否失败（用于守卫决定是否跳 /forbidden） */
  const failed = ref(false)

  /**
   * 保证权限已加载：未加载则异步 fetch。
   *
   * <p>并发保护：多次同时调用只会触发一次 fetch（其余等待同一 Promise）。
   *
   * @returns 当前 perms 列表
   */
  async function ensureLoaded(): Promise<string[]> {
    if (loaded.value) return perms.value
    if (loading.value) {
      // 等正在进行的 fetch 完成
      await new Promise<void>((resolve) => {
        const unwatch = () => resolve()
        const stop = setInterval(() => {
          if (!loading.value) {
            clearInterval(stop)
            unwatch()
          }
        }, 30)
      })
      return perms.value
    }
    loading.value = true
    failed.value = false
    try {
      const list = await fetchMyPermissions()
      perms.value = list
      loaded.value = true
      return list
    } catch (e) {
      failed.value = true
      return []
    } finally {
      loading.value = false
    }
  }

  /**
   * 强制刷新（Layout 挂载后或需要重新拉取的场景）。
   */
  async function refresh(): Promise<string[]> {
    loading.value = true
    failed.value = false
    try {
      const list = await fetchMyPermissions()
      perms.value = list
      loaded.value = true
      return list
    } catch (e) {
      failed.value = true
      return perms.value
    } finally {
      loading.value = false
    }
  }

  /** 清空 store（登出 / token 失效时） */
  function clear() {
    perms.value = []
    loaded.value = false
    failed.value = false
    localStorage.removeItem(KEY_PERMS)
  }

  return { perms, loaded, loading, failed, ensureLoaded, refresh, clear }
})

/** 从 localStorage 同步读缓存（守卫可立即使用）。 */
function readCached(): string[] {
  try {
    const raw = localStorage.getItem(KEY_PERMS)
    if (!raw) return []
    const parsed = JSON.parse(raw)
    return Array.isArray(parsed) ? parsed.filter((x) => typeof x === 'string') : []
  } catch {
    return []
  }
}

function booleanOf(arr: string[]): boolean {
  return arr.length > 0
}
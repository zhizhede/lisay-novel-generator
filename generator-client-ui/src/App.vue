<script setup lang="ts">
import { computed, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import Layout from '@/components/Layout.vue'
import { useUserStore } from '@/stores/user'

const route = useRoute()
const userStore = useUserStore()

/** 是否跳过主 Layout（登录/注册等独立全屏页） */
const withoutLayout = computed(() => Boolean(route.meta.withoutLayout))

// 应用启动时若已登录 token，主动拉一次用户信息，Layout header 显示用户名/头像
onMounted(async () => {
  if (userStore.isLoggedIn() && !userStore.userInfo) {
    try {
      await userStore.fetchMe()
    } catch (e) {
      // 拉取失败（token 过期等）由拦截器统一处理跳转登录页
      console.warn('[App] 初始化拉取用户信息失败', e)
    }
  }
})
</script>

<template>
  <Layout v-if="!withoutLayout">
    <router-view />
  </Layout>
  <router-view v-else />
</template>

<style scoped>
</style>
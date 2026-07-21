<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import Layout from '@/components/Layout.vue'

const route = useRoute()
// 登录页等不需要 Layout → 必须用 computed 才有响应式
const withoutLayout = computed(
  () => (route.meta?.withoutLayout as boolean) ?? false,
)
</script>

<template>
  <Layout v-if="!withoutLayout">
    <router-view />
  </Layout>
  <router-view v-else />
</template>

<style scoped></style>

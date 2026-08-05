<!--
  403 无权限页。
-->
<template>
  <el-result icon="warning" title="403" sub-title="抱歉，您没有访问此页面的权限">
    <template #extra>
      <el-button type="primary" @click="goBack">返回首页</el-button>
      <el-button @click="goBackToPrev">返回上一页</el-button>
    </template>
  </el-result>
</template>

<script setup lang="ts">
import { useRouter } from 'vue-router'
const router = useRouter()
function goBack() { router.push('/users') }
function goBackToPrev() { router.back() }
</script>

<style scoped>
.el-result { padding-top: 80px; }
</style>
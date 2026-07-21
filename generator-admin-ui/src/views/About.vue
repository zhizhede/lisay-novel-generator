<script setup lang="ts">
</script>

<template>
  <el-card shadow="hover" class="about-card">
    <template #header>
      <span class="title">关于 Admin Console</span>
    </template>

    <h3>Novel Generator 管理后台</h3>
    <p class="version">版本：v0.1.0</p>

    <el-divider />

    <h4>三大件</h4>
    <ul>
      <li><strong>登录状态</strong>：基于 JWT + Refresh Token，Access Token 存 localStorage，刷新由拦截器统一处理</li>
      <li><strong>网关</strong>：所有 <code>/admin-api/admin/**</code> 接口（除白名单）必须带 Bearer Token，由后端 <code>AuthInterceptor</code> 校验</li>
      <li><strong>数据隔离</strong>：管理端全部用 <code>@DataScope(skip=true)</code>，不受用户级数据隔离限制</li>
    </ul>

    <h4>技术栈</h4>
    <el-descriptions :column="2" border>
      <el-descriptions-item label="前端">Vue 3.5 + TS 5.9 + Vite 7 + Element Plus 2.11</el-descriptions-item>
      <el-descriptions-item label="后端">Spring Boot 3 + MyBatis-Plus + JJWT + Redis</el-descriptions-item>
      <el-descriptions-item label="前端端口">5174（与 client-ui 5173 区分）</el-descriptions-item>
      <el-descriptions-item label="后端端口">8080</el-descriptions-item>
    </el-descriptions>

    <h4>路径对照</h4>
    <el-table :data="pathRows" border size="small">
      <el-table-column prop="frontend" label="前端调用" />
      <el-table-column prop="backend" label="实际后端" />
    </el-table>

    <h4>默认账号</h4>
    <p>用户名 <code>admin</code>　密码 <code>123456</code>（来自 init.sql 的 BCrypt 哈希）</p>
  </el-card>
</template>

<script lang="ts">
const pathRows = [
  { frontend: '/admin-api/admin/login', backend: 'http://localhost:8080/api/admin/login' },
  { frontend: '/admin-api/admin/users', backend: 'http://localhost:8080/api/admin/users' },
  { frontend: '/admin-api/admin/chapters', backend: 'http://localhost:8080/api/admin/chapters' },
  { frontend: '/admin-api/admin/settings', backend: 'http://localhost:8080/api/admin/settings' },
]
export default { name: 'About' }
</script>

<style scoped>
.title {
  font-size: 16px;
  font-weight: 600;
}
.version {
  color: #909399;
}
h4 {
  margin-top: 20px;
  margin-bottom: 12px;
  color: #303133;
}
code {
  background: #f5f7fa;
  padding: 2px 6px;
  border-radius: 3px;
  color: #e6a23c;
}
ul {
  line-height: 1.8;
  color: #606266;
}
</style>

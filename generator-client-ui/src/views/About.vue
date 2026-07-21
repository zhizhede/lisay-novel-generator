<script setup lang="ts">
const stack = [
  { name: 'Vue', desc: '3.5.x（组合式 API + script setup）' },
  { name: 'TypeScript', desc: '类型安全' },
  { name: 'Vite', desc: '8.x（极速冷启动 + HMR）' },
  { name: 'Vue Router', desc: '4.x（History 模式 + 懒加载）' },
  { name: 'Element Plus', desc: '按需引入，体积最小化' },
  { name: 'Axios', desc: '统一拦截器 + Token + 错误处理' },
]
</script>

<template>
  <div class="about">
    <el-card>
      <template #header><span>关于本项目</span></template>
      <p class="lead">
        这是一个小说生成器的管理后台前端，对接 Spring Boot 后端。
      </p>

      <el-descriptions title="技术栈" :column="1" border>
        <el-descriptions-item
          v-for="s in stack"
          :key="s.name"
          :label="s.name"
        >
          {{ s.desc }}
        </el-descriptions-item>
      </el-descriptions>

      <el-divider />

      <h4>目录结构</h4>
      <pre class="tree">
src/
├── api/         # 接口封装（request.ts 为 Axios 实例）
├── assets/      # 全局样式
├── components/  # 通用组件（Layout 等）
├── router/      # Vue Router 配置
├── views/       # 页面组件
├── App.vue
└── main.ts
      </pre>
    </el-card>
  </div>
</template>

<style scoped>
.about {
  max-width: 960px;
  margin: 0 auto;
}
.lead {
  color: #606266;
  margin: 0 0 16px;
}
.tree {
  background: #fafafa;
  padding: 12px 16px;
  border-radius: 6px;
  font-size: 13px;
  line-height: 1.7;
  color: #303133;
}
h4 {
  margin: 12px 0 8px;
  color: #303133;
}
</style>
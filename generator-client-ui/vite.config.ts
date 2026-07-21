import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import AutoImport from 'unplugin-auto-import/vite'
import Components from 'unplugin-vue-components/vite'
import { ElementPlusResolver } from 'unplugin-vue-components/resolvers'
import path from 'node:path'

// https://vite.dev/config/
export default defineConfig({
  plugins: [
    vue(),
    // Element Plus 按需引入：自动导入组件 + 自动导入 API（如 ElMessage）
    AutoImport({
      imports: ['vue', 'vue-router'],
      resolvers: [ElementPlusResolver()],
      dts: 'src/auto-imports.d.ts',
    }),
    Components({
      resolvers: [ElementPlusResolver()],
      dts: 'src/components.d.ts',
    }),
  ],
  resolve: {
    alias: {
      '@': path.resolve(__dirname, 'src'),
    },
  },
  server: {
    port: 5173,
    open: false,
    // 减少 stdout 输出，避免 IDE 抢焦点
    logLevel: 'silent',
    // HMR：禁用客户端 overlay（错误时不再强制弹出）
    hmr: { overlay: false },
    // 关键修复：忽略 unplugin 自动生成的 d.ts 文件，避免无限 HMR 循环
    watch: {
      ignored: [
        '**/auto-imports.d.ts',
        '**/components.d.ts',
      ],
    },
    // 后端 Spring Boot 代理：避免跨域
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
    },
  },
})
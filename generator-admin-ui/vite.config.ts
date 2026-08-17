import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import AutoImport from 'unplugin-auto-import/vite'
import Components from 'unplugin-vue-components/vite'
import { ElementPlusResolver } from 'unplugin-vue-components/resolvers'
import { fileURLToPath, URL } from 'node:url'

// https://vite.dev/config/
export default defineConfig({
  // 全量预声明依赖：启动时一次性 prebundle，避免运行时"新发现依赖"触发
  // deps_temp 清理（与 IDE 的 safe-delete shim 冲突导致 vite 崩溃）
  optimizeDeps: {
    include: [
      'vue',
      'vue-router',
      'axios',
      'element-plus',
      '@element-plus/icons-vue',
      'jsencrypt',
    ],
  },
  plugins: [
    vue(),
    AutoImport({
      resolvers: [ElementPlusResolver()],
    }),
    Components({
      resolvers: [ElementPlusResolver()],
    }),
  ],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url)),
    },
  },
  server: {
    port: 5174,  // 管理后台端口（与 client-ui 的 5173 区分）
    strictPort: true,  // 端口被占时直接报错，不自动飘移到 5175/5176
    open: false,
    // 减少 stdout 输出，避免 IDE 抢焦点
    logLevel: 'silent',
    // HMR：禁用客户端 overlay（错误时不再强制弹出）
    hmr: { overlay: false },
    // 关键修复：忽略 unplugin 自动生成的 d.ts 文件，避免无限 HMR 循环
    // （auto-import 和 components 插件会持续写这两个文件，导致浏览器一直 reload）
    watch: {
      ignored: [
        '**/auto-imports.d.ts',
        '**/components.d.ts',
      ],
    },
    // 后端 Spring Boot 代理：/admin-api/* → http://localhost:8080/api/*
    proxy: {
      '/admin-api': {
        target: 'http://localhost:8080',
        changeOrigin: true,
        rewrite: (path) => path.replace(/^\/admin-api/, '/api'),
      },
    },
  },
})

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
    // Element Plus: API 自动导入（ElMessage / ElMessageBox / ElNotification）走
    // unplugin-auto-import 的 ElementPlusResolver；**组件走 main.ts 全量注册**，
    // 关闭 unplugin-vue-components 的按需解析，避免运行时触发
    // "optimized dependencies changed. reloading"。
    AutoImport({
      imports: ['vue', 'vue-router'],
      resolvers: [ElementPlusResolver()],
      dts: 'src/auto-imports.d.ts',
    }),
    // 不再按需解析 element-plus 组件标签；<el-button> 等直接由
    // main.ts 中的 app.use(ElementPlus) 全量挂载提供。
    Components({
      dts: 'src/components.d.ts',
    }),
  ],
  resolve: {
    alias: {
      '@': path.resolve(__dirname, 'src'),
    },
  },
  // 注: 曾尝试 optimizeDeps.include 预构建 element-plus 组件以避免运行中
// "optimized dependencies changed. reloading"。但每次改 config 后,Windows 上
// vite Re-optimize 阶段会卡住(进程退出但 server.listen 没调用,5173 拒绝连接)。
// 现回退到按需加载方案。reload 触发罕见(只在用户首次访问新组件时),登录场景
// 重现概率低;若再次触发,Ctrl+C 杀掉 vite 重启即可。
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
# Playwright 端到端测试

## 方案

- **playwright-mcp** 的核心是 Playwright + 真实 Chromium；本脚本绕开 MCP 中间件直接用 Node Playwright API 驱动浏览器
- **目标**：替代 `vue-tsc` + `curl` 这套假测试（只查类型 + 绕开 axios 拦截器），用真实浏览器交互暴露所有运行时 bug

## 启动

```bash
# 1. 后端 Spring Boot 在 8080
java -jar target/lisay-govel-generator.jar --spring.profiles.active=dev

# 2. 前端 vite dev server 在 5173
cd generator-client-ui && npx vite --port 5173 --host 127.0.0.1

# 3. 跑测试
cd scripts && node pw-e2e.cjs
```

## 覆盖场景

注册 → 登录 → 创建项目 → 进入 /generate → 选项目 → 选 kind=章节 → 下一步 → 输入主题 → 开始生成（自动建大纲+细纲+章节）→ 弹出"模板化生成"对话框 → 填章节标题 → 弹窗内开始生成（流式 SSE）

## 历史发现的问题（已被此脚本暴露并修掉）

1. **NovelGenerate.vue 文件被截断** — 之前的修改留下文件没有 `</style>` 闭合（Vite 报"Element is missing end tag"，整个路由加载失败 → /generate 显示空白）
2. **import 漏 `createMyChapterOutline`** — `ReferenceError: createMyChapterOutline is not defined`（用户截图1）
3. **`<el-option :label="`${p.name}...`">` 用不存在字段** — 下拉显示 `undefined [玄幻]`（用户截图2）
4. **`o.projectId === pid` 比较 string vs number** 永远 false → 下拉空 → 用户手敲 id 触发 6004（用户截图3）
5. **`Number("19 位 snowflake id")` 精度截断** — 末位丢精度 → 后端 selectById 找不到 → 6004
6. **`.el-radio:visible` 应该是 `.el-radio-button:visible`** — Element Plus radio-group 渲染的是 radio-button

## 截图证据

`pw-shots/` 目录下每步一张 PNG。
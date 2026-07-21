# generator-client-ui

Novel Generator **用户端**前端，基于 **Vue 3 + TypeScript + Vite + Element Plus**。

> 当前版本作为 auth 框架的演示客户端（占位页 + 通用脚手架）。
> 后续会接入小说业务模块（生成 / 阅读 / 评论）。

## 技术栈

| 类别 | 选型 |
|------|------|
| 框架 | Vue 3.5 + Composition API |
| 语言 | TypeScript |
| 构建工具 | Vite 8 |
| UI 组件库 | Element Plus（自动按需引入） |
| 路由 | **Vue Router 4.2.5**（⚠️ 不要升 4.3+，见"已知坑"） |
| HTTP | Axios |
| 包管理 | npm |

## 快速开始

```bash
npm install
npm run dev      # 默认 http://localhost:5173
npm run build    # 生产构建
npm run preview  # 本地预览
```

## 端口与代理

| 前端 | 后端 |
|------|------|
| `http://localhost:5173` | `http://localhost:8080` |
| `/api/**` | 直接代理 → `http://localhost:8080/api/**` |

## 目录结构

```
src/
├── api/
│   └── request.ts      # Axios 实例 + 拦截器（baseURL=/api）
├── components/
│   └── Layout.vue
├── router/
│   └── index.ts
├── views/
│   ├── Home.vue            # 首页
│   ├── NovelGenerate.vue   # 小说生成（占位）
│   └── About.vue           # 关于
├── App.vue
└── main.ts
```

## 后端对接

后端走 `/api/auth/login` 登录（注意：admin 端是 `/api/admin/login`，**这两个端点完全物理隔离**）。

```bash
# client 端登录示例
curl -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"user","password":"123456"}'
```

返回：

```json
{
  "code": 0,
  "data": {
    "token": "eyJhbGciOi...",
    "refreshToken": "xxx",
    "userId": 1,
    "username": "user",
    "nickname": "测试用户",
    "userType": "CLIENT",
    "roles": ["USER"]
  }
}
```

随后 `request.ts` 自动加 `Authorization: Bearer xxx`。

## 三大件（与后端对齐）

1. **登录状态**：JWT 存 `localStorage.token`，前端拦截器自动附加
2. **网关**：所有 `/api/**`（白名单 `/api/auth/login`、`/api/auth/refresh`、`/api/public/password-config` 等除外）由后端 `AuthInterceptor` 校验，必须 `userType=CLIENT`
3. **数据隔离**：`@DataScope` 注解生效，自动按 `user_id` 过滤

## RSA 加密开关

前端无需手动配置。第一次加载时调 `GET /api/public/password-config` 拉取开关：

- `encryptEnabled = false`：明文密码（默认）
- `encryptEnabled = true`：用返回的 `publicKey` 加密后再传

切换开关请改后端 `application.yml` 的 `password.encrypt.enabled`。

## 已知坑

### ⚠️ Vue Router 必须 ≤ 4.2.5

> 4.3.0+ 在 Edge 浏览器有 BUG：`visibilitychange` 回调里调用 `history.replaceState()` 会触发 Edge 内核错误激活窗口 → **最小化浏览器立刻弹回顶层**。

如果你执行了 `npm install vue-router@latest`，需要重新降到：

```bash
npm install vue-router@4.2.5
```

## 常用命令

| 命令 | 作用 |
|------|------|
| `npm run dev` | 启动 dev server（http://localhost:5173） |
| `npm run build` | 生产构建（含类型检查） |
| `npm run preview` | 本地预览 dist/ |

## 路径别名

`@` 指向 `src/`，所有 `.vue` / `.ts` 都可用。
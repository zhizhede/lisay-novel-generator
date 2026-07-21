# generator-admin-ui

Novel Generator **管理后台**前端，基于 **Vue 3 + TypeScript + Vite + Element Plus**。

> 管理后台可对 **admin 端用户**、**client 端用户**、**两端角色**、**角色权限** 做完整的增删改查。

## 技术栈

| 类别 | 选型 |
|------|------|
| 框架 | Vue 3.5 + Composition API |
| 语言 | TypeScript |
| 构建工具 | Vite 8 |
| UI 组件库 | Element Plus（`unplugin-auto-import` / `unplugin-vue-components` 自动按需引入） |
| 路由 | **Vue Router 4.2.5**（⚠️ 不要升 4.3+，见"已知坑"） |
| HTTP | Axios（统一拦截器） |
| 加密 | jsencrypt（仅当后端 RSA 开关为 true 时启用） |
| 包管理 | npm |

## 快速开始

```bash
npm install
npm run dev      # 默认 http://localhost:5174
npm run build    # 生产构建
npm run preview  # 本地预览构建产物
```

## 端口与代理

| 前端 | 后端 |
|------|------|
| `http://localhost:5174` | `http://localhost:8080` |
| `/admin-api/admin/**` | rewrite → `/api/admin/**` |
| `/admin-api/auth/**` | rewrite → `/api/auth/**` |
| `/admin-api/public/**` | rewrite → `/api/public/**` |

Vite 通过 `proxy.rewrite` 自动剥掉 `/admin-api` 前缀，转交给后端的 `/api/...` Controller。

## 目录结构

```
src/
├── api/
│   ├── admin.ts        # 16 个管理端接口 + TS 类型
│   └── request.ts      # Axios 实例 + 拦截器 + 401 自动跳登录
├── components/
│   └── Layout.vue      # 后台布局（菜单 / 退出登录）
├── router/
│   └── index.ts        # 路由 + 守卫（未登录强制 /login）
├── views/
│   ├── Login.vue          # 登录页
│   ├── UserManagement.vue # 用户管理（Admin / Client tab + CRUD + 角色分配）
│   ├── UserFormDialog.vue # 用户表单对话框（含角色多选）
│   ├── RoleManagement.vue # 角色管理（Admin / Client tab + CRUD + 权限分配）
│   └── About.vue          # 关于
├── utils/
│   └── password.ts     # 密码加密工具（按后端开关决定走 jsencrypt 还是明文）
├── App.vue
└── main.ts
```

## 模块

### 用户管理
- **顶部 Tab** 切换 `Admin / Client` 端用户
- 搜索（用户名/昵称）、按状态过滤、分页
- 行操作：编辑、启停、重置密码（明文回显一次）、删除
- **创建/编辑对话框**：选择角色（自动加载对应端的角色列表）
- 新建必须填密码；编辑不填密码 = 不改密码

### 角色管理
- **顶部 Tab** 切换 `Admin / Client` 端角色
- 角色 CRUD：`code`（不可重复）/ `name` / `description` / `sort` / `status`
- **分配权限对话框**：列出该端全部权限，复选框批量勾选，覆盖式保存

### 登录
- 默认账号 `admin / 123456`（详见后端 README 的"测试账号"章节）
- 登录成功后 `token / adminName / userType / roles` 写入 localStorage

## 三大件（与后端对齐）

1. **登录状态**：JWT 存 `localStorage.token`，`request.ts` 自动加 `Authorization: Bearer xxx`
2. **网关**：所有 `/admin-api/admin/**`（白名单 `/api/admin/login`、`/api/admin/health`、`/api/public/password-config` 除外）由后端 `AuthInterceptor` 校验，必须 `userType=ADMIN`
3. **数据隔离**：管理端全部 `@DataScope(skip=true)`，不受 user_id 过滤限制

## RSA 加密开关

前端无需手动配置。第一次登录时自动请求：

```
GET /api/public/password-config
→ { encryptEnabled: false, publicKey: null }   // 当前默认
```

- `encryptEnabled = false`：密码直接明文传给后端（开发期）
- `encryptEnabled = true`：前端用 `publicKey` 加密后再提交（生产期）

切换开关请改后端 `application.yml` 的 `password.encrypt.enabled`。

## 已知坑

### ⚠️ Vue Router 必须 ≤ 4.2.5

> 4.3.0+ 在 Edge 浏览器有 BUG：`visibilitychange` 回调里调用 `history.replaceState()` 会触发 Edge 内核错误激活窗口 → **最小化浏览器立刻弹回顶层**。

如果你执行了 `npm install vue-router@latest`，需要重新降到：

```bash
npm install vue-router@4.2.5
```

### ⚠️ Vite watch 必须忽略自动生成的 d.ts

`unplugin-auto-import` / `unplugin-vue-components` 会持续写 `auto-imports.d.ts` 和 `components.d.ts`，导致 HMR 死循环。

`vite.config.ts` 已配置：

```ts
server: {
  watch: {
    ignored: ['**/auto-imports.d.ts', '**/components.d.ts'],
  },
  logLevel: 'silent',     // 减少 stdout 输出
  hmr: { overlay: false },// 关闭错误浮层
  open: false,            // 不自动开浏览器（避免焦点抢回）
}
```

不要删这些配置。

## 常用命令

| 命令 | 作用 |
|------|------|
| `npm run dev` | 启动 dev server（http://localhost:5174） |
| `npm run build` | 生产构建（含类型检查） |
| `npm run preview` | 本地预览 dist/ |

## 路径别名

`@` 指向 `src/`：

```ts
import { adminLogin } from '@/api/admin'
import Layout from '@/components/Layout.vue'
import { encryptPassword } from '@/utils/password'
```
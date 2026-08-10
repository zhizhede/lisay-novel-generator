# 06 · Figma 落地步骤（设计师 / AI Agent 操作手册）

> **目标**：让设计师（或 Figma AI 助手）能在 30 分钟内把这套规范变成可交付的 Figma 文件。

---

## 1. 准备阶段

### 1.1 安装 Figma 插件

| 插件名 | 用途 |
|--------|------|
| **Tokens Studio** | Design Token 同步（必装） |
| **Iconify** | 图标库（推荐） |
| **Auto Layout** | Figma 自带 |
| **Figma to Code** | 代码生成（可选） |

### 1.2 创建文件结构

```
▢ Novel Studio Generator · Design System
├── ▤ 00 · Cover（封面 + 版本信息）
├── ▤ 01 · Tokens（设计变量总览）
├── ▤ 02 · Colors（色板 + 渐变）
├── ▤ 03 · Typography（字体系统）
├── ▦ 04 · Components（组件库）
│   ├── � 4.1 通用组件
│   ├── ▤ 4.2 业务组件
│   └── ▤ 4.3 布局组件
├── ▤ 05 · Patterns（设计模式）
│   ├── ▤ 5.1 业务流转
│   ├── ▤ 5.2 卡片模式
│   └── ▤ 5.3 表单模式
└── ▤ 06 · Pages（关键页面线框图）
    ├── � 6.1 Admin
    ├── ▤ 6.2 Client
    └── � 6.3 公共页
```

---

## 2. 导入 Design Tokens

### 2.1 Tokens Studio 操作步骤

1. 打开 Tokens Studio 插件
2. 点击 `Sync tokens` → `Export to JSON`
3. 复制本仓库 `docs/design-system/tokens.json` 全部内容
4. 在 Figma 文件中点 Tokens Studio → `Add new set` → 粘贴 JSON
5. 命名：`NSG Tokens`
6. 点 `Create/Sync Variables`，Figma 自动生成 Variables

### 2.2 Variables 分类

Tokens Studio 会自动归类：
- `nsg.color.brand.*` → **Color** Variables
- `nsg.space.*` → **Float** Variables
- `nsg.radius.*` → **Float** Variables
- `nsg.font.size.*` → **Float** Variables
- `nsg.shadow.*` → **String** Variables（CSS shadow 字符串）
- `nsg.gradient.*` → 暂时用 String Variables 存 `linear-gradient(...)`，等后续手动转 Fill

### 2.3 渐变处理

渐变在 Tokens Studio 中无法直接导入，需要在 Figma 中手动创建：

1. 在 Color 调色板创建以下颜色 swatches：
   - `gradient-brand-blue` `#2563EB`
   - `gradient-brand-violet` `#8B5CF6`
   - `gradient-brand-red` `#EC4899`
   - 浅色版各对应 50 色阶
2. 创建 5 个 **Gradient Styles**（命名按 `01-color-palette.md` §2）：
   - `Gradient/Brand`
   - `Gradient/Brand Soft`
   - `Gradient/Flow`
   - `Gradient/State`
   - `Gradient/Brand Reverse`
3. 角度和 Stop 按 `01-color-palette.md` §2 精确配置

---

## 3. 创建组件库

### 3.1 通用组件（先做基础原子）

按 `04-component-library.md` §1 依次创建：

1. `NsgButton`（6 variant × 3 size = 18 个变体）
2. `NsgCard`（4 variant × 4 padding × 5 shadow = 80 个变体）
3. `NsgTag`（7 color × 2 size = 14 个）
4. `NsgAvatar`（4 size × 2 shape = 8 个）
5. `NsgBadge`（4 color × dot/num = 8 个）

每个组件都设：
- **Auto Layout**：Hug × Hug
- **Component Properties**：Props / Variants / Slots
- **Description**：组件说明

### 3.2 业务组件

按 `04-component-library.md` §2 创建，重点：
- `NsgFlowStepper`：**最重要**，先把 7 步骤横向版做出来
- `NsgFlowStepCard`：4 种典型态（首步 / 中间 / 末步 / 完成）
- `NsgEntityLink`：3 种长度（短 / 中 / 长）
- `NsgGenerationFlow`：4 种状态（pending / running / done / failed）
- `NsgEmptyState`：4 种典型空态

### 3.3 布局组件

按 `04-component-library.md` §3 创建。

---

## 4. 创建关键页面

按 `05-page-layouts.md` 的 ASCII 线框在 Figma 中搭建：

| 页面 | 关键 Frame | 尺寸 |
|------|-----------|------|
| Admin · 项目空间 | 1440 × 900 | 标准桌面 |
| Admin · 角色详情 | 1440 × 1100 | 详情页高度自适应 |
| Admin · 世界观编辑器 | 1440 × 900 | 双栏 |
| Admin · AI 配置 | 1440 × 900 | 标准列表 |
| Client · AI 对话实验室 | 1440 × 900 | 三栏 |
| Client · 我的 AI 配置 | 1024 × 800 | 表单为主 |
| Client · 小说解析 | 1024 × 700 | 单栏 |

### 4.1 搭建步骤

1. **Frame**：建一个 Frame，命名 `<页面名> · 桌面`
2. **Auto Layout**：横向 Hug，竖向 Fixed
3. **填充**：背景用 `surface-raised`
4. **Layout 组件**：从组件库拖入 `NsgLayout` / `NsgDetailLayout`
5. **顶部**：加 `NsgFlowStepper` + `NsgPageHeader`
6. **主内容**：按页面类型拖入对应业务组件
7. **填充数据**：用示例数据填入（参考真实业务文档 `docs/业务侧要求文档/`）
8. **样式应用**：所有颜色 / 间距 / 圆角 / 阴影都用 Variables

### 4.2 设计稿交付前自检

每个页面截图前必过：

- [ ] 所有颜色都来自 Variables，无硬编码
- [ ] 所有间距都是 4 的倍数
- [ ] 所有圆角都用 `radius-*` 变量
- [ ] 顶部有 `NsgFlowStepper`
- [ ] 详情页有 `NsgEntityLink` 侧栏
- [ ] 列表页用 `NsgListPage` 骨架
- [ ] 文字层级清晰（标题 / 正文 / 辅助）
- [ ] hover / focus / disabled 三态都有
- [ ] 空状态 / loading / error 三态都有

---

## 5. 与前端代码同步

### 5.1 Tokens Studio ↔ 代码同步

1. 在 Figma 中点 Tokens Studio → `Push to GitHub/GitLab`（Pro 功能）或手动导出
2. 把生成的 JSON 同步到 `docs/design-system/tokens.json`
3. 代码侧 `assets/theme/tokens.css` 由脚本从 JSON 自动生成（参考 `scripts/` 已有约定）
4. PR 检查：改 Token 必须同时改 Figma + tokens.json + tokens.css 三处

### 5.2 组件命名一致性

| Figma 组件名 | 代码组件名 |
|-------------|----------|
| `NsgButton` | `<NsgButton>` |
| `NsgFlowStepper` | `<NsgFlowStepper>` |
| ... | ... |

### 5.3 Storybook 集成（推荐）

未来可建 Storybook（`generator-ui-storybook/`）展示所有组件，每个 Story 对应 Figma 一个 Component Variant。

---

## 6. 给 Figma AI 的 Prompt 模板

如果你用 Figma AI / Figma Make，可以用以下 prompt：

```
你是一个 UI 设计师。基于以下 Design Tokens 和布局规范，在当前 Figma 文件中搭建页面。

【Design Tokens】
主色：白 #FFFFFF
复色渐变：linear-gradient(135deg, #2563EB 0%, #8B5CF6 50%, #EC4899 100%)
中性灰：8 级 (#FAFBFC / #F4F6F9 / #E5E9F0 / #CBD2DB / #94A0B0 / #647386 / #475569 / #1E293B)
间距：4 的倍数 (4 / 8 / 12 / 16 / 24 / 32 / 48)
圆角：4 / 8 / 12 / 16 px
字体：-apple-system, 14px 基准

【业务】
这是一个小说生成系统的管理后台 (Admin)。核心是 5 库创作链：项目 → 世界观 → 角色 → 大纲 → 细纲 → 正文。
当前页面：项目空间列表页。

【布局】
- 顶部：Logo + 主导航 (项目空间/角色库/世界观/AI配置/系统管理)
- 第二行：创作链进度条 (7 节点，当前在第 1 节点"立项")
- 左侧：项目分类 (全部/进行中/已完结/草稿)
- 主体：搜索栏 + 表格 (项目名/状态/角色数/章节数/更新人/操作)
- 主 CTA "+ 新建项目" 用品牌渐变

【风格】
- 白底白卡，主色留白
- 关键操作（新建/AI 生成）用蓝紫红渐变
- 业务流转元素（进度条/步骤卡）必须始终可见
- 表格行悬停轻微高亮
- 所有交互组件必须用 Variables 引用，不允许硬编码
```

---

## 7. 维护与版本

### 7.1 版本记录

每次重大修改在 `00 · Cover` 页加 changelog：

```markdown
## v1.0 · 2026-08-10
- 初始设计系统建立
- 5 库创作链流转设计
- 蓝红 3 段式渐变色板
- 13 个核心组件

## v1.1 · TBD
- ...
```

### 7.2 Token 变更流程

1. 设计师在 Figma 改 Token → 测试组件预览效果
2. PR：Figma 文件变更 + `tokens.json` + `tokens.css` 三处
3. 前端拉取新 token → 验证组件库 + 关键页面无回归
4. Code Review 通过 → 上线

### 7.3 组件新增流程

1. 设计师在 Figma 新建 Component → 在 Storybook 加对应 Story
2. PR：Figma Component + Vue 组件 + Story 三件套
3. 接入至少 1 个真实页面验证
4. 文档同步更新（`04-component-library.md`）

---

## 8. 验收标准（Definition of Done）

| 验收项 | 标准 |
|--------|------|
| Token 覆盖率 | Figma 文件 0 个硬编码颜色/间距/圆角（用 Variables） |
| 组件完整度 | `04-component-library.md` 列举的所有组件都已创建 |
| 页面完整度 | `05-page-layouts.md` 列举的所有页面都已搭建 |
| 流转可视 | 每个 5 库详情页都有 `NsgFlowStepper` 和 `NsgEntityLink` |
| 渐变规范 | 所有渐变使用 `01-color-palette.md` §2 定义的 5 种渐变 |
| 代码同步 | `tokens.json` / `tokens.css` / Figma Variables 三者一致 |
| 可访问性 | 所有文本对比度 WCAG AA 及以上 |

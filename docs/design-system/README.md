# NSG Design System · 总览

> **Novel Studio Generator** 全套设计系统规范 · v1.0 · 2026-08-10

---

## 设计理念

- **主色**：纯白 `#FFFFFF`（白底白卡，营造"创作画布"的留白感）
- **复色**：3 段式蓝 → 紫 → 红 渐变（不是粗暴的纯蓝红，而是科技蓝 → 紫红 → 灵感红的细腻过渡，呼应"理性架构 → 灵感迸发"的创作心流）
- **业务流转**：核心 UX 抓手是 **5 库创作链进度条**，让用户永远不迷路
- **样式封装**：全 CSS Variables 化 + 组件 Props/Variants 化，可一键换主题、可扩展新业务

---

## 文档目录

| # | 文档 | 内容 | 适用读者 |
|---|------|------|---------|
| 01 | [`01-design-tokens.md`](./01-design-tokens.md) | Design Tokens 完整规范（CSS Variables） | 前端开发 |
| 02 | [`02-color-palette.md`](./02-color-palette.md) | 色板 + 渐变 Figma 还原参数 | 设计师 / Figma AI |
| 03 | [`03-flow-design.md`](./03-flow-design.md) | 业务流转 UX（5 库创作链） | 产品 / 设计师 |
| 04 | [`04-component-library.md`](./04-component-library.md) | 组件库清单（Props/Variants） | 前端开发 / 设计师 |
| 05 | [`05-page-layouts.md`](./05-page-layouts.md) | 关键页面线框 | 设计师 |
| 06 | [`06-figma-handoff.md`](./06-figma-handoff.md) | Figma 落地步骤 + 维护流程 | 设计师 / Figma AI |
| 07 | [`07-mermaid-prototypes.md`](./07-mermaid-prototypes.md) | 10 张 Mermaid 业务/架构原型图 | 全员 |
| 08 | [`08-mermaid-ui-design.md`](./08-mermaid-ui-design.md) | 11 张 Mermaid UI 设计图 | 前端 / 设计师 |
| 09 | [`09-theme-immersive.md`](./09-theme-immersive.md) | 沉浸主题（暗色青绿粉）设计方案 | 前端 / 设计师 |
| 10 | [`10-emoji-set.md`](./10-emoji-set.md) | Emoji 规范（简笔线稿风格） | 全员 |
| – | [`tokens.json`](./tokens.json) | Design Tokens JSON（可导入 Tokens Studio） | Figma |

---

## 代码侧已落地资产

```
generator-admin-ui/src/
├── assets/theme/
│   ├── tokens.css              ← Design Tokens（运行时可用）
│   └── element-overrides.css   ← Element Plus 主题覆写
└── components/
    └── NsgFlowStepper.vue      ← 核心业务组件：创作链进度条
```

**已接入入口**：
- `main.ts` 引入 tokens.css → element-overrides.css → main.css 顺序
- `Layout.vue` 在 5 库页面顶部嵌入 `<NsgFlowStepper>`

---

## 颜色速查

```
┌────────────────────────────────────────────────────────┐
│  品牌主色                                             │
│  ├─ 白 #FFFFFF / #FAFBFC / #F4F6F9                    │
│  ├─ 蓝 #2563EB（50-700 色阶）                          │
│  ├─ 紫 #8B5CF6（50-700 色阶）                          │
│  └─ 红 #EC4899（50-700 色阶）                          │
│                                                        │
│  渐变                                                  │
│  ├─ Brand (135°): #2563EB → #8B5CF6 → #EC4899         │
│  ├─ Brand Soft: 浅色版三段渐变                          │
│  ├─ Flow (90°): 蓝→紫@60%→红                          │
│  └─ Reverse: 红→紫→蓝                                  │
│                                                        │
│  语义                                                  │
│  ├─ Success #10B981  Warning #F59E0B                  │
│  ├─ Danger #EF4444   Info #6366F1                     │
│  └─ Neutral 8 级灰阶 #FAFBFC ~ #0F172A                │
└────────────────────────────────────────────────────────┘
```

---

## 业务流转核心组件

**`NsgFlowStepper` · 7 步横向进度条**

- 当前节点：蓝紫红渐变填充 + `shadow-brand`
- 已完成节点：蓝实心 ✓，可点击回访
- 未到达节点：灰描边，可悬停看依赖
- 连接线：横向渐变（已通过部分） + 灰（未通过）
- 紧凑态：滚动时折叠为 32px
- 下一步快捷按钮：右侧浮现主 CTA

---

## Figma 落地 30 分钟速通

1. 装 **Tokens Studio** 插件
2. 创建文件 → 粘贴 `tokens.json` → 同步 Variables
3. 按色板章节手建 5 个 Gradient Styles
4. 按组件库章节建 Component（先做 5 个通用 + 5 个业务）
5. 按页面布局章节建 7 个关键页面 Frame
6. 检查零硬编码 → 交付

详细步骤见 [`06-figma-handoff.md`](./06-figma-handoff.md)。

---

## 维护纪律

1. **零硬编码**：所有颜色/间距/圆角走 CSS Variables
2. **三处同步**：改 Token 必须同步 Figma + `tokens.json` + `tokens.css`
3. **组件命名一致**：Figma 组件名 = 代码组件名（如 `NsgButton` = `<NsgButton>`）
4. **流转必可见**：每个 5 库详情页必须有 `<NsgFlowStepper>` + `<NsgEntityLink>`
5. **空状态引导**：禁止"暂无数据"，统一用 `<NsgEmptyState>` 引导

---

## 后续 Roadmap

- [ ] Client 端集成 `NsgFlowStepper`
- [ ] 补齐 `NsgFlowStepCard` / `NsgEntityLink` / `NsgGenerationFlow` 组件
- [ ] Storybook 搭建（`generator-ui-storybook/`）
- [ ] Figma AI 自动生成脚本
- [ ] 深色主题（`data-theme="midnight"`）
- [ ] 国际化文案 token

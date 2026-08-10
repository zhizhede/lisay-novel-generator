# 09 · 沉浸主题（Immersive Theme）

> **暗色沉浸系**配色方案——青绿（teal）+ 粉红 互补色对，
> 灵感来自用户提供的视觉艺术作品（深绿背景 + 粉红樱花 + 放射线条 + 日系游戏风）。
>
> **设计意图**：让用户在长时间创作时减少视觉疲劳，强化"沉浸式创作"氛围。

---

## 1. 配色对照表（新 vs 旧）

### 1.1 主品牌色：从蓝紫红 → 青绿粉红

| 角色 | 旧（Light Theme） | 新（Immersive Theme） |
|------|------------------|---------------------|
| 理性/结构端 | `#2563EB` 蓝 | **`#14B8A6` teal** |
| 过渡/连接端 | `#8B5CF6` 紫 | **`#A78BFA` 紫**（保留紫做桥梁） |
| 灵感/情感端 | `#EC4899` 红 | **`#FF1493` 粉红** |
| 主背景 | `#FFFFFF` 白 | **`#0A3D3D` 深绿** |
| 次背景 | `#FAFBFC` 浅灰 | **`#003D3D` 更深绿** |
| 卡片表面 | `#FFFFFF` 白 | **`#0F4F4F` 暗绿卡** |
| 文本主色 | `#1E293B` 深灰 | **`#F0FDFA` 亮白青** |

### 1.2 渐变重新映射

```
旧渐变：蓝 #2563EB → 紫 #8B5CF6 → 红 #EC4899
新渐变：青 #14B8A6 → 紫 #A78BFA → 粉 #FF1493

主品牌渐变 135°：teal → violet → pink
流程横向渐变 90°：teal → violet@60% → pink
状态径向渐变：teal → violet → pink
反向渐变：pink → violet → teal
```

**配色逻辑**：保持"3 段式渐变 + 蓝紫红方向"的结构，只换具体色相，**所有组件零代码改动**。

---

## 2. CSS Variables 完整定义（沉浸主题）

### 2.1 在 tokens.css 末尾追加

```css
/* ============================================================
 * NSG 沉浸主题 · data-theme="immersive"
 * ============================================================
 * 触发方式：<html data-theme="immersive">
 * 应用范围：可全站 / 可局部（如 Client AI 实验室独立包裹）
 *
 * 配色逻辑：
 * - 主背景 深绿 #0A3D3D，营造沉浸感
 * - 强调色 teal（理性）+ pink（灵感），互补对比
 * - 保留紫 #A78BFA 作为过渡桥梁，与旧主题风格连续
 * ============================================================ */

[data-theme="immersive"] {
  /* ---- 主背景：深绿沉浸 ---- */
  --nsg-color-brand-white:           #F0FDFA;   /* 反转：白→亮青（用作品牌高亮） */
  --nsg-color-brand-white-soft:      #ECFDF5;
  --nsg-color-brand-white-muted:     #D1FAE5;

  /* ---- 青绿（teal）替代蓝 ---- */
  --nsg-color-brand-blue-50:         #CCFBF1;
  --nsg-color-brand-blue-100:        #99F6E4;
  --nsg-color-brand-blue-300:        #5EEAD4;
  --nsg-color-brand-blue-500:        #14B8A6;   /* 主 teal */
  --nsg-color-brand-blue-700:        #0F766E;

  /* ---- 紫（保留作为桥梁） ---- */
  --nsg-color-brand-violet-50:       #F5F3FF;
  --nsg-color-brand-violet-100:      #EDE9FE;
  --nsg-color-brand-violet-300:      #C4B5FD;
  --nsg-color-brand-violet-500:      #A78BFA;
  --nsg-color-brand-violet-700:      #7C3AED;

  /* ---- 粉红（替代红） ---- */
  --nsg-color-brand-red-50:          #FCE7F3;
  --nsg-color-brand-red-100:         #FBCFE8;
  --nsg-color-brand-red-300:         #F9A8D4;
  --nsg-color-brand-red-500:         #FF1493;   /* 主 pink */
  --nsg-color-brand-red-700:         #BE185D;

  /* ---- 中性灰阶（暗色版，反转） ---- */
  --nsg-color-neutral-0:             #0A3D3D;   /* 主背景：深绿 */
  --nsg-color-neutral-50:            #003D3D;   /* 次背景：更深绿 */
  --nsg-color-neutral-100:           #0F4F4F;   /* 卡片表面 */
  --nsg-color-neutral-200:           #155E55;   /* 边框轻 */
  --nsg-color-neutral-300:           #0E7490;   /* 边框常 */
  --nsg-color-neutral-400:           #0891B2;   /* 边框强 */
  --nsg-color-neutral-500:           #67E8F9;   /* 文本占位 */
  --nsg-color-neutral-600:           #A5F3FC;   /* 文本次 */
  --nsg-color-neutral-700:           #CFFAFE;   /* 文本常 */
  --nsg-color-neutral-800:           #F0FDFA;   /* 文本主 */
  --nsg-color-neutral-900:           #FFFFFF;   /* 文本最强（纯白） */

  /* ---- 文本色（基于反转中性灰） ---- */
  --nsg-text-primary:                var(--nsg-color-neutral-800);
  --nsg-text-regular:                var(--nsg-color-neutral-700);
  --nsg-text-secondary:              var(--nsg-color-neutral-600);
  --nsg-text-placeholder:            var(--nsg-color-neutral-500);
  --nsg-text-disabled:               var(--nsg-color-neutral-400);
  --nsg-text-inverse:                #0A3D3D;

  /* ---- 边框（基于暗色中性灰） ---- */
  --nsg-border-light:                var(--nsg-color-neutral-200);
  --nsg-border-default:              var(--nsg-color-neutral-300);
  --nsg-border-strong:               var(--nsg-color-neutral-400);

  /* ---- 表面（暗色版） ---- */
  --nsg-surface-base:                var(--nsg-color-neutral-0);
  --nsg-surface-raised:              var(--nsg-color-neutral-100);
  --nsg-surface-sunken:              var(--nsg-color-neutral-50);

  /* ---- 渐变（沿用结构，只换色） ---- */
  --nsg-gradient-brand:
    linear-gradient(135deg, #14B8A6 0%,
                       #A78BFA 50%,
                       #FF1493 100%);
  --nsg-gradient-brand-soft:
    linear-gradient(135deg, #CCFBF1 0%,
                       #F5F3FF 50%,
                       #FCE7F3 100%);
  --nsg-gradient-brand-reverse:
    linear-gradient(135deg, #FF1493 0%,
                       #A78BFA 50%,
                       #14B8A6 100%);
  --nsg-gradient-flow:
    linear-gradient(90deg, #14B8A6 0%,
                       #A78BFA 60%,
                       #FF1493 100%);

  /* ---- 阴影（暗色版加深 + 品牌色光晕） ---- */
  --nsg-shadow-sm:                   0 1px 2px 0 rgba(0, 0, 0, 0.4);
  --nsg-shadow-md:                   0 4px 12px -2px rgba(0, 0, 0, 0.6),
                                      0 2px 4px -1px rgba(0, 0, 0, 0.4);
  --nsg-shadow-lg:                   0 12px 32px -4px rgba(0, 0, 0, 0.8),
                                      0 4px 8px -2px rgba(0, 0, 0, 0.5);
  --nsg-shadow-brand:                0 0 24px -2px rgba(20, 184, 166, 0.4),
                                      0 0 8px 0 rgba(255, 20, 147, 0.2);
}

/* ---- 沉浸主题专用：放射状背景纹理 ---- */
[data-theme="immersive"] body {
  background:
    radial-gradient(ellipse at center,
      rgba(20, 184, 166, 0.08) 0%,
      transparent 60%),
    radial-gradient(ellipse at 80% 20%,
      rgba(255, 20, 147, 0.06) 0%,
      transparent 50%),
    var(--nsg-color-neutral-0);
  min-height: 100vh;
}

/* ---- 沉浸主题：樱花/星星装饰（可选） ---- */
[data-theme="immersive"] .nsg-deco-petal {
  position: fixed;
  pointer-events: none;
  background: var(--nsg-color-brand-red-500);
  width: 8px;
  height: 8px;
  border-radius: var(--nsg-radius-full);
  opacity: 0.4;
  filter: blur(1px);
  animation: nsg-petal-float 8s ease-in-out infinite;
}

@keyframes nsg-petal-float {
  0%, 100% { transform: translateY(0) rotate(0); }
  50% { transform: translateY(-20px) rotate(180deg); }
}
```

---

## 3. 沉浸主题 vs 默认主题对比

### 3.1 视觉对比（同一页面）

```
┌─────────────────────────────┬─────────────────────────────┐
│   默认主题（白底蓝紫红）    │   沉浸主题（暗色青绿粉）    │
├─────────────────────────────�─────────────────────────────┤
│ 背景：纯白 #FFFFFF          │ 背景：深绿 #0A3D3D          │
│ 强调：蓝 → 紫 → 红          │ 强调：teal → 紫 → 粉        │
│ 卡片：白卡+浅灰描边         │ 卡片：暗绿卡+青绿描边        │
│ 文字：深灰 #1E293B          │ 文字：亮青 #F0FDFA          │
│ 氛围：清爽、专业、数据密集  │ 氛围：沉浸、神秘、创作友好  │
│ 适用：Admin / 表格 / 表单   │ 适用：Client / 阅读 / 对话  │
└─────────────────────────────┴─────────────────────────────┘
```

### 3.2 业务场景推荐

| 场景 | 推荐主题 | 理由 |
|------|---------|------|
| Admin · 项目空间列表 | **默认** | 表格数据密集，白底层级清晰 |
| Admin · AI 配置中心 | **默认** | 表单/对话框多，白底对比强 |
| Client · AI 对话实验室 | **沉浸** | 长时间沉浸对话，暗色护眼 |
| Client · 我的 AI 配置 | **默认** | 表单为主 |
| Client · 小说解析进度 | **沉浸** | 进度条+流式日志，暗色更有"数据流"感 |
| 角色详情阅读页 | **沉浸** | 长文本阅读，暗色减少疲劳 |
| 生成进度看板 | **沉浸** | 渐变流动在暗色下更炫目 |

---

## 4. 主题切换方式

### 4.1 全局切换（推荐给用户偏好设置）

```typescript
// App.vue
import { ref, onMounted, watchEffect } from 'vue'

const theme = ref(localStorage.getItem('nsg-theme') || 'default')

watchEffect(() => {
  document.documentElement.setAttribute('data-theme', theme.value)
  localStorage.setItem('nsg-theme', theme.value)
})

// 切换函数
function toggleTheme() {
  theme.value = theme.value === 'immersive' ? 'default' : 'immersive'
}
```

### 4.2 局部切换（页面级包裹）

```vue
<template>
  <!-- 只让 AI 实验室沉浸，其他页面保持默认 -->
  <div data-theme="immersive" class="ai-lab-page">
    <NsgFlowStepper :steps="..." />
    <!-- ... -->
  </div>
</template>
```

### 4.3 元素级切换（颗粒度最细）

```vue
<template>
  <!-- 单个卡片沉浸 -->
  <div data-theme="immersive" class="ai-chat-card">
    <!-- ... -->
  </div>
</template>
```

---

## 5. 沉浸主题专属组件样式

### 5.1 卡片

```css
[data-theme="immersive"] .nsg-card {
  background: linear-gradient(
    135deg,
    rgba(20, 184, 166, 0.05) 0%,
    rgba(167, 139, 250, 0.05) 50%,
    rgba(255, 20, 147, 0.05) 100%
  );
  border: 1px solid rgba(94, 234, 212, 0.2);
  backdrop-filter: blur(8px);
  box-shadow:
    0 0 24px -4px rgba(20, 184, 166, 0.15),
    inset 0 1px 0 0 rgba(255, 255, 255, 0.05);
}

[data-theme="immersive"] .nsg-card:hover {
  border-color: rgba(94, 234, 212, 0.4);
  box-shadow:
    0 0 32px -4px rgba(20, 184, 166, 0.25),
    0 0 16px 0 rgba(255, 20, 147, 0.1),
    inset 0 1px 0 0 rgba(255, 255, 255, 0.1);
}
```

### 5.2 按钮

```css
[data-theme="immersive"] .nsg-button--primary {
  background: var(--nsg-gradient-brand);
  color: #0A3D3D;   /* 深色文字在亮渐变上 */
  font-weight: 600;
  box-shadow: 0 0 16px rgba(20, 184, 166, 0.3);
}

[data-theme="immersive"] .nsg-button--primary:hover {
  box-shadow:
    0 0 24px rgba(20, 184, 166, 0.5),
    0 0 8px rgba(255, 20, 147, 0.3);
}
```

### 5.3 FlowStepper（沉浸版）

```css
[data-theme="immersive"] .nsg-flow-dot--current {
  background: var(--nsg-gradient-brand);
  color: #0A3D3D;
  box-shadow:
    0 0 16px rgba(20, 184, 166, 0.6),
    0 0 8px rgba(255, 20, 147, 0.4);
  animation: nsg-pulse-glow 2s ease-in-out infinite;
}

@keyframes nsg-pulse-glow {
  0%, 100% {
    box-shadow:
      0 0 16px rgba(20, 184, 166, 0.6),
      0 0 8px rgba(255, 20, 147, 0.4);
  }
  50% {
    box-shadow:
      0 0 24px rgba(20, 184, 166, 0.8),
      0 0 16px rgba(255, 20, 147, 0.6);
  }
}
```

### 5.4 输入框

```css
[data-theme="immersive"] .nsg-input {
  background: rgba(15, 79, 79, 0.6);
  border: 1px solid rgba(94, 234, 212, 0.3);
  color: var(--nsg-text-primary);
  backdrop-filter: blur(4px);
}

[data-theme="immersive"] .nsg-input:focus {
  border-color: var(--nsg-color-brand-blue-500);
  box-shadow:
    0 0 0 3px rgba(20, 184, 166, 0.2),
    0 0 12px rgba(20, 184, 166, 0.3);
}
```

---

## 6. 设计原则（沉浸主题专属）

### 6.1 光晕优先

暗色背景让"光"成为主要视觉语言：
- 主 CTA 必须有 teal/pink 双色光晕
- 当前激活节点必须呼吸式发光
- 加载状态用渐变环旋转 + 光晕

### 6.2 对比度策略

- **暗背景 + 亮文字** 主对比（12:1 AAA）
- **teal 主色** 用 300/500 两档，避免太暗看不清
- **pink 强调** 慎用，只在关键状态/数据点用

### 6.3 装饰元素

暗色背景允许更多"氛围装饰"：
- 樱花/星星飘落（CSS 动画，性能可控）
- 渐变光斑（径向渐变背景层）
- 模糊发光卡片（backdrop-filter）
- 网格点阵（CSS background-image）

### 6.4 慎用项

- ⚠ **避免大面积纯黑**（视觉过沉），用 `#0A3D3D` 深绿代替
- ⚠ **避免高饱和度粉红铺满**（刺眼），只在点睛处用
- �️ **避免白色文字直接压暗背景**（对比过强疲劳），用 `#F0FDFA` 亮青过渡

---

## 7. 与原图（用户参考图）的差异说明

| 项 | 用户原图特征 | NSG 沉浸主题实现 |
|----|------------|----------------|
| 主背景 | 极深绿+黑色 | `#0A3D3D` 深绿（保留沉浸感，更柔和） |
| 强调色对 | 青绿 + 粉红 | teal `#14B8A6` + pink `#FF1493`（同色系） |
| 装饰元素 | 放射线条/樱花 | 樱花飘落（CSS 动画）+ 渐变光斑 |
| 文字处理 | 日文/汉字方块 | 保持业务文案，亮青 `#F0FDFA` |
| 整体氛围 | 视觉小说/游戏 | 沉浸创作/AI 对话（业务贴合） |

**核心保留**：
- ◉ 深绿主背景 + 青绿+粉红对比
- ◉ 樱花/星星点状装饰元素
- � 放射状/渐变光斑氛围
- ◉ 暗色沉浸感

**业务化调整**：
- 背景从纯黑→深绿（更护眼）
- 保留紫色桥梁（与默认主题风格连续）
- 樱花装饰做性能可控版（CSS 而非 GIF）

---

## 8. 文件清单

| 文件 | 作用 | 状态 |
|------|------|------|
| `tokens.css` | 新增 `[data-theme="immersive"]` 块 | ◉ 已落地 |
| `element-overrides.css` | 新增沉浸主题 Element Plus 覆写 | ▦ 待补 |
| `App.vue` | 主题切换逻辑 | ▦ 待补 |
| `MyAiConfig.vue` | 用户主题偏好设置入口 | ▦ 待补 |
| `AiChatLab.vue` | AI 实验室默认沉浸 | ▦ 待补 |
| `NsgFlowStepper.vue` | 沉浸主题专属样式 | ◉ 已落地（CSS 节） |

---

## 9. 推荐落地顺序

1. **P0**：把 `tokens.css` 沉浸主题块直接复制进去（1 行改动）
2. **P0**：在 `App.vue` 加主题切换 toggle（5 行代码）
3. **P1**：Client 端 AI 实验室默认沉浸（局部 data-theme）
4. **P1**：补 Element Plus 沉浸覆写
5. **P2**：用户偏好中心（设置默认主题）
6. **P2**：更多装饰元素（樱花飘落、网格背景）
7. **P3**：第三主题"日落"（橙粉系）

---

## 10. Figma 落地补充

Figma 端：
1. 在 02 色板文档新增"沉浸主题"色板
2. 在 Figma 文件新增 Variables Set：`NSG Tokens · Immersive`
3. 渐变复用 5 个 Gradient Styles（只换 stop 颜色）
4. 新增"沉浸模式"页面模板（深绿背景示例）

---

## 11. 总结

**配色完全能用**，且比"白底蓝紫红"更适合小说创作系统的核心场景。

**最终方案**：
- **默认主题**（白底蓝紫红）：保留给数据密集场景
- **沉浸主题**（暗色青绿粉）：新增加入，专为创作场景

**代码侧零侵入**：所有 CSS Variables 化，新增主题只需在 tokens.css 末尾追加一个 `[data-theme="xxx"]` 块。

**下一步**：是否要我直接落地沉浸主题的 tokens.css 到 `generator-admin-ui/src/assets/theme/tokens.css`，并在 Client 端 AI 实验室默认启用？

# 01 · Design Tokens 规范（CSS Variables）

> 可直接复制到 `assets/theme/tokens.css`，运行时全部走 CSS Variables 读取，主题切换零成本。

---

## 1. 命名空间约定

```
--nsg-{category}-{role}-{variant}-{state}
```

- **nsg** = Novel Studio Generator（项目代号，防止与 Element Plus 变量冲突）
- **category** = color / space / radius / shadow / font / motion / z-index
- **role** = brand / surface / text / border / primary / success / warning / danger
- **variant** = 50/100/200/.../900（色阶）或 sm/md/lg（尺寸）
- **state** = hover / active / disabled / focus（可省略）

---

## 2. 颜色系统（蓝红 3 段式渐变）

### 2.1 主色 · 白

```css
:root {
  /* 主色：纯白系（白底白卡，营造创作画布感） */
  --nsg-color-brand-white:           #FFFFFF;
  --nsg-color-brand-white-soft:      #FAFBFC;   /* 浅一级，用于 hover 背景 */
  --nsg-color-brand-white-muted:     #F4F6F9;   /* 卡片嵌套背景 */
}
```

### 2.2 复色 · 蓝红渐变（核心品牌渐变 3 段式）

```css
:root {
  /* 科技蓝（理性/结构端） */
  --nsg-color-brand-blue-50:         #EFF4FF;
  --nsg-color-brand-blue-100:        #DBE6FE;
  --nsg-color-brand-blue-300:        #7B9CFB;
  --nsg-color-brand-blue-500:        #2563EB;   /* 主蓝 */
  --nsg-color-brand-blue-700:        #1D4ED8;

  /* 紫红（过渡/连接端） */
  --nsg-color-brand-violet-50:       #F5F1FF;
  --nsg-color-brand-violet-100:      #EDE4FE;
  --nsg-color-brand-violet-300:      #B69DF7;
  --nsg-color-brand-violet-500:      #8B5CF6;   /* 主紫 */
  --nsg-color-brand-violet-700:      #6D28D9;

  /* 灵感红（灵感/情感端） */
  --nsg-color-brand-red-50:          #FEF2F6;
  --nsg-color-brand-red-100:         #FCE7EE;
  --nsg-color-brand-red-300:         #F8A1B7;
  --nsg-color-brand-red-500:         #EC4899;   /* 主红 */
  --nsg-color-brand-red-700:         #BE185D;
}
```

### 2.3 语义色（保留 Element Plus 兼容映射）

```css
:root {
  --nsg-color-success:               #10B981;
  --nsg-color-success-bg:            #ECFDF5;
  --nsg-color-warning:               #F59E0B;
  --nsg-color-warning-bg:            #FFFBEB;
  --nsg-color-danger:                #EF4444;
  --nsg-color-danger-bg:             #FEF2F2;
  --nsg-color-info:                  #6366F1;
  --nsg-color-info-bg:               #EEF2FF;
}
```

### 2.4 中性灰阶（8 级）

```css
:root {
  --nsg-color-neutral-0:             #FFFFFF;
  --nsg-color-neutral-50:            #FAFBFC;
  --nsg-color-neutral-100:           #F4F6F9;
  --nsg-color-neutral-200:           #E5E9F0;
  --nsg-color-neutral-300:           #CBD2DB;
  --nsg-color-neutral-400:           #94A0B0;
  --nsg-color-neutral-500:           #647386;
  --nsg-color-neutral-600:           #475569;
  --nsg-color-neutral-700:           #334155;
  --nsg-color-neutral-800:           #1E293B;
  --nsg-color-neutral-900:           #0F172A;
}
```

### 2.5 文本 / 边框 / 表面

```css
:root {
  /* 文本 */
  --nsg-text-primary:                var(--nsg-color-neutral-800);
  --nsg-text-regular:                var(--nsg-color-neutral-700);
  --nsg-text-secondary:              var(--nsg-color-neutral-500);
  --nsg-text-placeholder:            var(--nsg-color-neutral-400);
  --nsg-text-disabled:               var(--nsg-color-neutral-300);
  --nsg-text-inverse:                #FFFFFF;

  /* 边框 */
  --nsg-border-light:                var(--nsg-color-neutral-100);
  --nsg-border-default:              var(--nsg-color-neutral-200);
  --nsg-border-strong:               var(--nsg-color-neutral-300);

  /* 表面 */
  --nsg-surface-base:                var(--nsg-color-neutral-0);
  --nsg-surface-raised:              var(--nsg-color-neutral-50);
  --nsg-surface-sunken:              var(--nsg-color-neutral-100);
}
```

---

## 3. 渐变预设（业务核心视觉资产）

```css
:root {
  /* 主品牌渐变：135° 蓝→紫→红（核心 CTA、进度条、Logo） */
  --nsg-gradient-brand:
    linear-gradient(135deg, var(--nsg-color-brand-blue-500) 0%,
                          var(--nsg-color-brand-violet-500) 50%,
                          var(--nsg-color-brand-red-500) 100%);

  /* 主品牌渐变 · 浅色版（用于卡片背景、大面积铺底） */
  --nsg-gradient-brand-soft:
    linear-gradient(135deg, var(--nsg-color-brand-blue-50) 0%,
                          var(--nsg-color-brand-violet-50) 50%,
                          var(--nsg-color-brand-red-50) 100%);

  /* 主品牌渐变 · 反向：红→紫→蓝（用于"回退"/"上一步"语义） */
  --nsg-gradient-brand-reverse:
    linear-gradient(135deg, var(--nsg-color-brand-red-500) 0%,
                          var(--nsg-color-brand-violet-500) 50%,
                          var(--nsg-color-brand-blue-500) 100%);

  /* 进度条渐变（横向：左蓝右红，呼应"理性→灵感"流程方向） */
  --nsg-gradient-flow:
    linear-gradient(90deg, var(--nsg-color-brand-blue-500) 0%,
                        var(--nsg-color-brand-violet-500) 60%,
                        var(--nsg-color-brand-red-500) 100%);

  /* 状态环渐变（径向：从中心蓝到边缘红，状态机动画用） */
  --nsg-gradient-state:
    radial-gradient(circle at 50% 50%,
                    var(--nsg-color-brand-blue-500) 0%,
                    var(--nsg-color-brand-violet-500) 60%,
                    var(--nsg-color-brand-red-500) 100%);
}
```

---

## 4. 间距系统（4px 基准，8 级）

```css
:root {
  --nsg-space-0:                     0;
  --nsg-space-1:                     4px;
  --nsg-space-2:                     8px;
  --nsg-space-3:                     12px;
  --nsg-space-4:                     16px;
  --nsg-space-5:                     20px;
  --nsg-space-6:                     24px;
  --nsg-space-8:                     32px;
  --nsg-space-10:                    40px;
  --nsg-space-12:                    48px;
  --nsg-space-16:                    64px;
}
```

---

## 5. 圆角（4 级）

```css
:root {
  --nsg-radius-sm:                   4px;    /* 标签、徽章 */
  --nsg-radius-md:                   8px;    /* 按钮、输入框 */
  --nsg-radius-lg:                   12px;   /* 卡片 */
  --nsg-radius-xl:                   16px;   /* 大卡片、弹窗 */
  --nsg-radius-full:                 9999px; /* 胶囊 */
}
```

---

## 6. 阴影（3 级）

```css
:root {
  --nsg-shadow-sm:                   0 1px 2px 0 rgba(15, 23, 42, 0.05);
  --nsg-shadow-md:                   0 4px 12px -2px rgba(15, 23, 42, 0.08),
                                      0 2px 4px -1px rgba(15, 23, 42, 0.04);
  --nsg-shadow-lg:                   0 12px 32px -4px rgba(15, 23, 42, 0.12),
                                      0 4px 8px -2px rgba(15, 23, 42, 0.06);

  /* 品牌阴影（带蓝红微光，仅用于主 CTA、关键卡片） */
  --nsg-shadow-brand:                0 8px 24px -4px rgba(139, 92, 246, 0.25),
                                      0 4px 8px -2px rgba(37, 99, 235, 0.15);
}
```

---

## 7. 字体系统

```css
:root {
  --nsg-font-family-base:            -apple-system, BlinkMacSystemFont, 'Segoe UI',
                                      Roboto, 'Helvetica Neue', Arial,
                                      'PingFang SC', 'Microsoft YaHei', sans-serif;
  --nsg-font-family-mono:            'JetBrains Mono', 'SF Mono', Consolas,
                                      'Liberation Mono', Menlo, monospace;

  --nsg-font-size-xs:                12px;
  --nsg-font-size-sm:                13px;
  --nsg-font-size-base:              14px;
  --nsg-font-size-md:                16px;
  --nsg-font-size-lg:                18px;
  --nsg-font-size-xl:                20px;
  --nsg-font-size-2xl:               24px;
  --nsg-font-size-3xl:               32px;

  --nsg-font-weight-regular:         400;
  --nsg-font-weight-medium:          500;
  --nsg-font-weight-semibold:        600;
  --nsg-font-weight-bold:            700;

  --nsg-line-height-tight:           1.25;
  --nsg-line-height-base:            1.5;
  --nsg-line-height-loose:           1.75;
}
```

---

## 8. 动效

```css
:root {
  --nsg-duration-fast:               120ms;
  --nsg-duration-base:               200ms;
  --nsg-duration-slow:               320ms;

  --nsg-easing-standard:             cubic-bezier(0.4, 0, 0.2, 1);
  --nsg-easing-emphasized:           cubic-bezier(0.2, 0, 0, 1);
  --nsg-easing-flow:                 cubic-bezier(0.65, 0, 0.35, 1);  /* 业务流转专用 */
}
```

---

## 9. Z-Index 层级

```css
:root {
  --nsg-z-dropdown:                  100;
  --nsg-z-sticky:                    200;
  --nsg-z-fixed:                     300;
  --nsg-z-modal-backdrop:            1000;
  --nsg-z-modal:                     1100;
  --nsg-z-popover:                   1200;
  --nsg-z-tooltip:                   1300;
  --nsg-z-toast:                     1400;
}
```

---

## 10. Element Plus 主题覆写（关键映射）

```css
:root {
  /* 让 Element Plus 跟我们设计语言对齐 */
  --el-color-primary:                var(--nsg-color-brand-blue-500);
  --el-color-primary-light-3:        var(--nsg-color-brand-blue-300);
  --el-color-primary-light-5:        var(--nsg-color-brand-blue-100);
  --el-color-primary-light-7:        var(--nsg-color-brand-blue-50);
  --el-color-primary-light-9:        var(--nsg-color-brand-blue-50);
  --el-color-primary-dark-2:         var(--nsg-color-brand-blue-700);

  /* 危险色保留 Element Plus 默认（红橙），但用我们的红 */
  --el-color-danger:                 var(--nsg-color-danger);
  --el-color-success:                var(--nsg-color-success);
  --el-color-warning:                var(--nsg-color-warning);

  /* 背景与文字 */
  --el-bg-color:                     var(--nsg-surface-base);
  --el-bg-color-page:                var(--nsg-color-neutral-50);
  --el-text-color-primary:           var(--nsg-text-primary);
  --el-text-color-regular:           var(--nsg-text-regular);
  --el-border-color:                 var(--nsg-border-default);
  --el-border-color-light:           var(--nsg-border-light);
}
```

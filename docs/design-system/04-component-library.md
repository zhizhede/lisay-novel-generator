# 04 · 组件库清单

> **封装原则**：每个组件是一个**独立的 Figma Component**，带 Props / Variants / Slots，方便复用 + 扩展。
>
> 命名空间：`Nsg`（Novel Studio Generator 前缀），避免与 Element Plus `El` 冲突。

---

## 1. 通用组件（基础原子）

### 1.1 `NsgButton` · 按钮

| Prop | 类型 | 默认 | 说明 |
|------|------|------|------|
| `variant` | `'primary' \| 'secondary' \| 'ghost' \| 'text' \| 'danger'` | `'secondary'` | 视觉变体 |
| `size` | `'sm' \| 'md' \| 'lg'` | `'md'` | 尺寸 |
| `gradient` | `boolean` | `false` | 是否用品牌渐变背景 |
| `icon` | `string` | - | 左侧图标名 |
| `iconRight` | `string` | - | 右侧图标名 |
| `loading` | `boolean` | `false` | 加载态 |
| `disabled` | `boolean` | `false` | 禁用 |
| `block` | `boolean` | `false` | 是否块级 |

**Variants 矩阵**：

| variant | 背景 | 边框 | 文字 | hover | 投影 |
|---------|------|------|------|-------|------|
| `primary` + gradient | `gradient-brand` | - | `#FFF` | 亮度+8% | `shadow-brand` |
| `primary` | `brand-blue-500` | - | `#FFF` | `brand-blue-700` | - |
| `secondary` | `#FFF` | `neutral-200` | `text-primary` | `surface-raised` | - |
| `ghost` | 透明 | `brand-blue-500` | `brand-blue-500` | `brand-blue-50` | - |
| `text` | 透明 | - | `brand-blue-500` | `brand-blue-50` | - |
| `danger` | `danger` | - | `#FFF` | `danger` 90% | - |

### 1.2 `NsgCard` · 卡片

| Prop | 类型 | 默认 | 说明 |
|------|------|------|------|
| `variant` | `'default' \| 'raised' \| 'sunken' \| 'gradient'` | `'default'` | 表面类型 |
| `padding` | `'none' \| 'sm' \| 'md' \| 'lg'` | `'md'` | 内边距 |
| `shadow` | `'none' \| 'sm' \| 'md' \| 'lg' \| 'brand'` | `'sm'` | 投影 |
| `hoverable` | `boolean` | `false` | 悬停浮起 |
| `bordered` | `boolean` | `true` | 边框 |

### 1.3 `NsgTag` · 标签

| Prop | 类型 | 默认 |
|------|------|------|
| `color` | `'blue' \| 'violet' \| 'red' \| 'success' \| 'warning' \| 'danger' \| 'neutral'` | `'neutral'` |
| `size` | `'sm' \| 'md'` | `'md'` |
| `closable` | `boolean` | `false` |

### 1.4 `NsgAvatar` · 头像

| Prop | 类型 | 默认 |
|------|------|------|
| `src` | `string` | - |
| `name` | `string` | - |
| `size` | `'sm' \| 'md' \| 'lg' \| 'xl'` | `'md'` |
| `shape` | `'circle' \| 'square'` | `'circle'` |
| `gradient` | `boolean` | `false` |

**特色**：`gradient=true` 时根据 `name` 哈希自动生成蓝紫红三选一渐变背景。

### 1.5 `NsgBadge` · 徽章

| Prop | 类型 | 默认 |
|------|------|------|
| `value` | `string \| number` | - |
| `dot` | `boolean` | `false` |
| `color` | 同 Tag | `'danger'` |
| `max` | `number` | `99` |

---

## 2. 业务组件（领域抽象）

### 2.1 `NsgFlowStepper` · 创作链进度条 ⭐ 核心

| Prop | 类型 | 默认 | 说明 |
|------|------|------|------|
| `steps` | `FlowStep[]` | - | 步骤定义 |
| `current` | `number` | `0` | 当前步骤下标 |
| `orientation` | `'horizontal' \| 'vertical'` | `'horizontal'` | 横向/纵向 |
| `compact` | `boolean` | `false` | 紧凑态 |
| `clickable` | `boolean` | `true` | 是否可点击回访 |

**FlowStep 类型**：

```typescript
interface FlowStep {
  key: string                  // 步骤唯一标识
  label: string                // 显示文字
  icon?: string                // 图标
  status: 'done' | 'current' | 'pending' | 'locked'
  href?: string                // 跳转路径
  tooltip?: string             // 悬停说明
}
```

**Slots**：
- `default`：自定义每个节点内容
- `connector`：自定义连接线

### 2.2 `NsgFlowStepCard` · 步骤卡

| Prop | 类型 | 默认 |
|------|------|------|
| `prev` | `{ label: string, href: string }` | - |
| `next` | `{ label: string, href: string }` | - |
| `current` | `{ label: string, icon: string, hint: string }` | - |
| `actions` | `Action[]` | - | CTA 按钮列表 |

### 2.3 `NsgEntityLink` · 关联实体卡

| Prop | 类型 | 默认 |
|------|------|------|
| `groups` | `EntityGroup[]` | - | 实体分组 |

```typescript
interface EntityGroup {
  type: 'character' | 'worldview' | 'outline' | 'chapter' | 'scene'
  label: string
  items: EntityItem[]
  overflow?: number             // 折叠数量
}
interface EntityItem {
  id: string | number
  name: string
  badge?: string                // 角色标签 / 章节状态
  href: string
}
```

### 2.4 `NsgGenerationFlow` · 生成进度看板 ⭐ 核心

| Prop | 类型 | 默认 |
|------|------|------|
| `tasks` | `GenTask[]` | - |
| `overall` | `number` | 0 | 总进度 0-100 |
| `pausable` | `boolean` | `true` |
| `cancelable` | `boolean` | `true` |

```typescript
interface GenTask {
  key: string
  label: string
  status: 'pending' | 'running' | 'done' | 'failed'
  progress?: number             // 0-100
  duration?: number             // 毫秒
  error?: string
}
```

### 2.5 `NsgEmptyState` · 空状态引导

| Prop | 类型 | 默认 |
|------|------|------|
| `icon` | `string` | - |
| `title` | `string` | - |
| `description` | `string` | - |
| `progress` | `{ done: number[], current?: number }` | - |
| `primaryAction` | `Action` | - |
| `secondaryActions` | `Action[]` | - |

### 2.6 `NsgStatusBadge` · 业务状态徽章

| Prop | 类型 | 默认 |
|------|------|------|
| `status` | `'draft' \| 'generating' \| 'generated' \| 'proofread' \| 'published' \| 'failed'` | - |

**自动映射**：

| status | 背景 | 文字 | 渐变 |
|--------|------|------|------|
| `draft` | `neutral-100` | `neutral-600` | - |
| `generating` | `brand-blue-50` | `brand-blue-700` | ✓ 流动动画 |
| `generated` | `brand-violet-50` | `brand-violet-700` | - |
| `proofread` | `brand-blue-50` | `brand-blue-700` | - |
| `published` | `brand-red-50` | `brand-red-700` | - |
| `failed` | `danger-bg` | `danger` | - |

### 2.7 `NsgRoleChip` · 角色标签（业务特殊）

| Prop | 类型 | 默认 |
|------|------|------|
| `name` | `string` | - |
| `role` | `'protagonist' \| 'supporting' \| 'antagonist' \| 'cameo'` | - |
| `size` | `'sm' \| 'md'` | `'md'` |

**配色**（呼应"主角→配角→反派"的心流方向）：

| role | 背景 | 文字 |
|------|------|------|
| `protagonist` | `brand-red-100` | `brand-red-700` |
| `supporting` | `brand-violet-100` | `brand-violet-700` |
| `antagonist` | `neutral-700` | `#FFF` |
| `cameo` | `neutral-100` | `neutral-600` |

### 2.8 `NsgChapterCard` · 章节卡片（业务核心）

| Prop | 类型 | 默认 |
|------|------|------|
| `chapter` | `Chapter` | - |
| `selectable` | `boolean` | `false` |
| `actions` | `('edit' \| 'regenerate' \| 'rollback' \| 'view')[]` | - |

### 2.9 `NsgOutlineNode` · 大纲节点（树形）

| Prop | 类型 | 默认 |
|------|------|------|
| `node` | `OutlineNode` | - |
| `expanded` | `boolean` | `false` |
| `draggable` | `boolean` | `true` |
| `connectors` | `boolean` | `true` |

### 2.10 `NsgTemplateCard` · 提示词模板卡（业务特殊）

| Prop | 类型 | 默认 |
|------|------|------|
| `template` | `Template` | - |
| `editable` | `boolean` | `false` |
| `previewable` | `boolean` | `true` |
| `tags` | `string[]` | - |

---

## 3. 布局组件

### 3.1 `NsgLayout` · 总布局

```vue
<NsgLayout variant="admin | client">
  <NsgLayoutSidebar>...</NsgLayoutSidebar>
  <NsgLayoutHeader>...</NsgLayoutHeader>
  <NsgLayoutMain>
    <NsgFlowStepper :steps="..." :current="..." />  <!-- 自动注入 -->
    <slot />
  </NsgLayoutMain>
</NsgLayout>
```

### 3.2 `NsgPageHeader` · 页面头部

| Prop | 类型 | 默认 |
|------|------|------|
| `title` | `string` | - |
| `subtitle` | `string` | - |
| `breadcrumbs` | `Breadcrumb[]` | - |
| `actions` | `Action[]` | - |

### 3.3 `NsgDetailLayout` · 详情页布局

```vue
<NsgDetailLayout>
  <NsgDetailMain>...</NsgDetailMain>      <!-- 主内容，flex: 1 -->
  <NsgDetailAside>                       <!-- 右侧栏，280px -->
    <NsgEntityLink ... />
  </NsgDetailAside>
</NsgDetailLayout>
```

---

## 4. 复合组件

### 4.1 `NsgListPage` · 标准列表页骨架

封装"搜索栏 + 表格 + 分页"三件套，统一各 5 库列表页体验：

| Prop | 类型 | 默认 |
|------|------|------|
| `searchFields` | `SearchField[]` | - |
| `columns` | `Column[]` | - |
| `data` | `any[]` | - |
| `loading` | `boolean` | `false` |
| `pagination` | `Pagination` | - |
| `rowActions` | `Action[]` | - |
| `headerActions` | `Action[]` | - |

### 4.2 `NsgEditDialog` · 标准编辑弹窗

封装"表单 + 乐观锁版本 + 保存/取消"：

| Prop | 类型 | 默认 |
|------|------|------|
| `modelValue` | `boolean` | - |
| `mode` | `'create' \| 'edit'` | - |
| `form` | `object` | - |
| `schema` | `FormSchema[]` | - |
| `version` | `number` | - | 乐观锁版本 |

### 4.3 `NsgConfirmDialog` · 确认弹窗

支持"危险操作二次确认"，主按钮默认 `variant="danger"`，可开启"输入项目名确认"。

---

## 5. 扩展性设计

### 5.1 主题扩展

通过 CSS Variables 覆盖即可切换主题：

```css
[data-theme="midnight"] {
  --nsg-color-brand-blue-500:  #3B82F6;
  --nsg-color-brand-violet-500: #A78BFA;
  --nsg-color-brand-red-500:   #F472B6;
}
```

### 5.2 业务扩展

新加 1 个 5 库节点（如"⑧ 番外"），只需：
1. 在 `flowSteps.ts` 中加一个 `FlowStep` 配置
2. 在路由加一个页面
3. `NsgFlowStepper` 自动适配，无需改组件源码

### 5.3 组件扩展

新加组件统一遵循：
- **Props 最小化**：默认 prop 不超过 5 个
- **Slots 优先**：复杂定制走 slot 而不是新 prop
- **Variants 矩阵化**：用 `variant` + `size` 二维枚举覆盖 90% 场景
- **样式封装**：内部样式走 `<style scoped>`，外部样式只通过 CSS Variables 调整


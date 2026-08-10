# 07 · Mermaid 原型图

> **所有图表均用 Mermaid 语法**（GitHub / VS Code / Notion / Figma 插件 / Typora 原生支持）。
> 直接复制 `<mermaid>` 代码块到任何支持 Mermaid 的地方即可渲染。
>
> **图表清单**（共 8 张，覆盖业务流转、架构、组件、状态机、Token 派生、Figma 落地）：

---

## 1. 5 库创作链全景图（flowchart）

> 业务流转的"主心骨"，所有 UX 围绕它设计。

```mermaid
flowchart LR
    Start([用户新建项目]) --> P[①立项<br/>项目空间]
    P -->|生成设定| W[②设定<br/>世界观]
    W -->|抽取画像| C[③人物<br/>角色库]
    C -->|拼装上下文| O[④剧情<br/>大纲库]
    O -->|逐章拆分| CO[⑤场景<br/>细纲库]
    CO -->|逐章生成| CH[⑥章节<br/>成品库]
    CH -->|扩展补充| M[⑦扩展<br/>素材库]
    M -.闭环.-> W

    P -.可回访.-> P
    W -.可回访.-> W
    C -.可回访.-> C

    style P fill:#DBE6FE,stroke:#2563EB,color:#1E293B
    style W fill:#EDE4FE,stroke:#8B5CF6,color:#1E293B
    style C fill:#FCE7EE,stroke:#EC4899,color:#1E293B
    style O fill:#DBE6FE,stroke:#2563EB,color:#1E293B
    style CO fill:#EDE4FE,stroke:#8B5CF6,color:#1E293B
    style CH fill:#FCE7EE,stroke:#EC4899,color:#1E293B
    style M fill:#F4F6F9,stroke:#94A0B0,color:#1E293B
    style Start fill:#2563EB,stroke:#1D4ED8,color:#FFFFFF
```

**配色逻辑**：蓝 → 紫 → 红 渐变映射到 7 节点，强化"心流方向"。

---

## 2. 创作链节点状态机（stateDiagram）

> 每个 5 库节点的内部状态变迁，对应 `NsgStatusBadge` 的 6 种状态。

```mermaid
stateDiagram-v2
    [*] --> Draft: 用户创建

    Draft: 0 · 草稿<br/>neutral-400
    Generating: 1 · 生成中<br/>蓝→紫 渐变流动
    Generated: 2 · 已生成<br/>brand-violet-500
    Proofread: 3 · 已校对<br/>brand-blue-500
    Published: 4 · 已发布<br/>brand-red-500
    Failed: 5 · 生成失败<br/>danger

    Draft --> Generating: 点击 AI 生成
    Generating --> Generated: 生成成功
    Generating --> Failed: 异常
    Failed --> Generating: 重试
    Generated --> Proofread: 人工校对
    Proofread --> Published: 发布上线
    Published --> Proofread: 撤回
    Generated --> Draft: 重新生成
    Proofread --> Generated: 再次校对

    note right of Generating
        触发 NsgGenerationFlow
        进度看板可视化
    end note

    note right of Failed
        触发 NsgEmptyState 引导
        "查看失败原因 → 重试"
    end note
```

**核心规则**：状态色严格按创作链方向推进（蓝→紫→红），与渐变方向一致。

---

## 3. 设计系统架构总览（C4 风格）

> 设计师和前端开发的"全局地图"：从 Token 到组件再到页面。

```mermaid
flowchart TB
    subgraph L1[L1 · Design Tokens]
        T1[color<br/>蓝/紫/红 3 段式]
        T2[space<br/>4px 基准 8 级]
        T3[radius<br/>4 级]
        T4[shadow<br/>4 级]
        T5[font<br/>8 级尺寸]
        T6[motion<br/>3 档 + 3 缓动]
    end

    subgraph L2[L2 · Gradient Presets]
        G1[Brand<br/>135° 三段]
        G2[Brand Soft<br/>浅色背景]
        G3[Flow<br/>90° 进度条]
        G4[Reverse<br/>反向]
        G5[State<br/>径向]
    end

    subgraph L3[L3 · Element Plus 覆写]
        E1[el-color-primary]
        E2[el-bg-color]
        E3[el-text-color]
        E4[el-border-color]
        E5[el-shadow]
    end

    subgraph L4[L4 · 通用组件]
        C1[NsgButton]
        C2[NsgCard]
        C3[NsgTag]
        C4[NsgAvatar]
        C5[NsgBadge]
    end

    subgraph L5[L5 · 业务组件]
        B1[NsgFlowStepper ✸]
        B2[NsgFlowStepCard]
        B3[NsgEntityLink]
        B4[NsgGenerationFlow ✸]
        B5[NsgEmptyState]
        B6[NsgStatusBadge]
        B7[NsgRoleChip]
    end

    subgraph L6[L6 · 布局组件]
        LA1[NsgLayout]
        LA2[NsgPageHeader]
        LA3[NsgDetailLayout]
    end

    subgraph L7[L7 · 复合组件]
        CO1[NsgListPage]
        CO2[NsgEditDialog]
        CO3[NsgConfirmDialog]
    end

    subgraph L8[L8 · 关键页面]
        P1[Admin · 项目空间]
        P2[Admin · 角色详情]
        P3[Admin · 世界观]
        P4[Admin · AI 配置]
        P5[Client · AI 实验室]
        P6[Client · 我的 AI 配置]
        P7[Client · 小说解析]
    end

    T1 --> G1 & G2 & G3 & G4 & G5
    T2 --> C1 & C2 & C3 & C4 & C5
    T3 --> C1 & C2
    T4 --> C1 & C2
    T5 --> C1 & C2 & C3
    T6 --> C1 & C2

    G1 & G2 & G3 & G4 --> B1
    G1 & G3 --> B4
    G1 --> B2 & B3 & B5 & B6 & B7
    G2 --> B5

    T1 & T2 & T3 & T4 & T5 --> E1 & E2 & E3 & E4 & E5
    E1 & E2 & E3 & E4 & E5 --> C1 & C2 & C3 & C4 & C5

    C1 & C2 & C3 --> B1 & B2 & B3 & B4 & B5 & B6 & B7
    C2 & C3 & C5 --> LA1 & LA2 & LA3

    LA1 & LA2 & LA3 --> CO1 & CO2 & CO3
    B1 & B2 & B3 & B5 & B6 & B7 & CO1 & CO2 & CO3 --> P1 & P2 & P3 & P4 & P5 & P6 & P7

    style L1 fill:#EFF4FF,stroke:#2563EB
    style L2 fill:#F5F1FF,stroke:#8B5CF6
    style L3 fill:#FEF2F6,stroke:#EC4899
    style L4 fill:#FAFBFC,stroke:#94A0B0
    style L5 fill:#FAFBFC,stroke:#94A0B0
    style L6 fill:#FAFBFC,stroke:#94A0B0
    style L7 fill:#FAFBFC,stroke:#94A0B0
    style L8 fill:#FFFFFF,stroke:#1E293B,stroke-width:2px
```

**依赖规则**：
- Token 是底座，所有上层都引用它
- 通用组件只依赖 Token + Element Plus
- 业务组件依赖通用组件 + 渐变预设
- 布局/复合组件依赖业务组件 + 通用组件
- 页面只依赖复合组件层（保持页面"轻"）

---

## 4. Token 颜色派生树（graph）

> 颜色 token 的"族谱"，改一处就要同步所有引用。

```mermaid
graph TB
    subgraph Neutral[中性灰阶]
        N0[neutral-0<br/>#FFFFFF]
        N50[neutral-50<br/>#FAFBFC]
        N100[neutral-100<br/>#F4F6F9]
        N200[neutral-200<br/>#E5E9F0]
        N300[neutral-300<br/>#CBD2DB]
        N400[neutral-400<br/>#94A0B0]
        N500[neutral-500<br/>#647386]
        N600[neutral-600<br/>#475569]
        N700[neutral-700<br/>#334155]
        N800[neutral-800<br/>#1E293B]
        N900[neutral-900<br/>#0F172A]
        N0 --> N50 --> N100 --> N200 --> N300 --> N400 --> N500 --> N600 --> N700 --> N800 --> N900
    end

    subgraph Brand[品牌色]
        B[brand-white<br/>#FFFFFF]
        BS[brand-white-soft<br/>#FAFBFC]
        BM[brand-white-muted<br/>#F4F6F9]
        Blue50[brand-blue-50<br/>#EFF4FF]
        Blue100[brand-blue-100<br/>#DBE6FE]
        Blue300[brand-blue-300<br/>#7B9CFB]
        Blue500[brand-blue-500<br/>#2563EB]
        Blue700[brand-blue-700<br/>#1D4ED8]
        Violet50[brand-violet-50<br/>#F5F1FF]
        Violet100[brand-violet-100<br/>#EDE4FE]
        Violet300[brand-violet-300<br/>#B69DF7]
        Violet500[brand-violet-500<br/>#8B5CF6]
        Violet700[brand-violet-700<br/>#6D28D9]
        Red50[brand-red-50<br/>#FEF2F6]
        Red100[brand-red-100<br/>#FCE7EE]
        Red300[brand-red-300<br/>#F8A1B7]
        Red500[brand-red-500<br/>#EC4899]
        Red700[brand-red-700<br/>#BE185D]

        Blue50 --> Blue100 --> Blue300 --> Blue500 --> Blue700
        Violet50 --> Violet100 --> Violet300 --> Violet500 --> Violet700
        Red50 --> Red100 --> Red300 --> Red500 --> Red700
    end

    subgraph Text[文本色]
        T1[text-primary<br/>= neutral-800]
        T2[text-regular<br/>= neutral-700]
        T3[text-secondary<br/>= neutral-500]
        T4[text-placeholder<br/>= neutral-400]
        T5[text-disabled<br/>= neutral-300]
        T6[text-inverse<br/>#FFFFFF]
    end

    subgraph Surface[表面色]
        S1[surface-base<br/>= neutral-0]
        S2[surface-raised<br/>= neutral-50]
        S3[surface-sunken<br/>= neutral-100]
    end

    subgraph Border[边框色]
        BO1[border-light<br/>= neutral-100]
        BO2[border-default<br/>= neutral-200]
        BO3[border-strong<br/>= neutral-300]
    end

    N800 --> T1
    N700 --> T2
    N500 --> T3
    N400 --> T4
    N300 --> T5
    N0 --> S1
    N50 --> S2
    N100 --> S3
    N100 --> BO1
    N200 --> BO2
    N300 --> BO3

    Blue500 --> Grad1[gradient-brand<br/>主 CTA]
    Violet500 --> Grad1
    Red500 --> Grad1
```

**派生规则**：文本/边框/表面色都是中性灰的"语义别名"，避免散落硬编码。

---

## 5. 业务流转时序图（sequenceDiagram）

> 用户从立项到正文生成的完整交互时序。

```mermaid
sequenceDiagram
    autonumber
    actor User as 用户
    participant FE as 前端<br/>Vue + Element Plus
    participant API as 后端<br/>Spring Boot
    participant DB as PostgreSQL
    participant AI as LLM 网关

    User->>FE: ①点击"新建项目"
    FE->>API: POST /api/admin/novel/projects
    API->>DB: INSERT project (status=0 草稿)
    DB-->>API: projectId
    API-->>FE: { id, status: 0 }
    FE-->>User: 跳转到项目详情

    User->>FE: ②点击"AI 生成世界观"
    FE->>API: POST /api/admin/novel/worldbuilding/generate
    API->>DB: UPDATE status=1 生成中
    API->>AI: SSE 流式生成
    AI-->>API: stream chunks
    API-->>FE: SSE 流式回传 + 进度
    FE-->>User: NsgGenerationFlow 实时刷新
    AI-->>API: 完成
    API->>DB: UPDATE status=2 已生成
    API-->>FE: stream end
    FE-->>User: ◉ 完成提示

    User->>FE: ③编辑世界观 → 保存
    FE->>API: PUT /api/admin/novel/worldbuilding/{id}<br/>(乐观锁 version)
    API->>DB: UPDATE WHERE version=?
    DB-->>API: 0/1
    alt 版本冲突
        API-->>FE: 409 Conflict
        FE-->>User: 提示"上游已变更，请刷新"
    else 成功
        API-->>FE: 200 OK
        FE-->>User: ◉ 保存成功
    end

    User->>FE: ④跳到"角色库"（FlowStepper 回访）
    FE->>API: GET /api/admin/novel/characters
    API-->>FE: 角色列表
    FE-->>User: 列表页（含 NsgEntityLink 关联到世界观）

    User->>FE: ⑤点击"AI 一键生成大纲"
    FE->>API: POST /api/admin/novel/outlines/generate
    Note over FE,AI: 上下文组装器拼装：<br/>世界观摘要 + 角色档案 + 风格指南
    API->>AI: 多阶段生成（骨架 → 细化）
    AI-->>API: 结构化 JSON
    API->>DB: INSERT outline + chapters
    API-->>FE: 完成
    FE-->>User: 跳到大纲详情
```

**关键设计点**：
- 步骤 4 展示"FlowStepper 回访"路径（已完成节点可点）
- 步骤 3 展示乐观锁冲突处理（业务细节）
- 步骤 5 展示上下文组装器（核心技术）

---

## 6. 组件层级依赖图（graph）

> 哪些组件依赖哪些组件，扩展时知道"上游是谁"。

```mermaid
graph TB
    Tokens[tokens.css]
    Gradients[Gradient Presets]
    EP[Element Plus]

    Tokens --> NsgButton
    Tokens --> NsgCard
    Tokens --> NsgTag
    Tokens --> NsgAvatar
    Tokens --> NsgBadge

    EP --> NsgButton
    EP --> NsgCard
    EP --> NsgTag

    Gradients --> NsgFlowStepper
    Gradients --> NsgFlowStepCard
    Gradients --> NsgEntityLink
    Gradients --> NsgGenerationFlow

    NsgButton --> NsgFlowStepper
    NsgButton --> NsgFlowStepCard
    NsgButton --> NsgEntityLink
    NsgButton --> NsgGenerationFlow
    NsgButton --> NsgEmptyState
    NsgButton --> NsgConfirmDialog

    NsgCard --> NsgFlowStepCard
    NsgCard --> NsgEntityLink
    NsgCard --> NsgGenerationFlow
    NsgCard --> NsgEmptyState
    NsgCard --> NsgListPage
    NsgCard --> NsgEditDialog

    NsgTag --> NsgRoleChip
    NsgTag --> NsgStatusBadge
    NsgTag --> NsgEntityLink

    NsgAvatar --> NsgEntityLink

    NsgFlowStepper --> NsgLayout
    NsgPageHeader --> NsgLayout
    NsgLayout --> NsgDetailLayout
    NsgDetailLayout --> NsgListPage
    NsgDetailLayout --> NsgEditDialog

    NsgLayout --> AdminProject[Admin · 项目空间]
    NsgFlowStepper --> AdminProject
    NsgFlowStepper --> AdminCharacter[Admin · 角色详情]
    NsgFlowStepper --> AdminWorldview[Admin · 世界观]
    NsgFlowStepper --> ClientAI[Client · AI 实验室]
    NsgFlowStepper --> ClientParse[Client · 小说解析]

    NsgEntityLink --> AdminCharacter
    NsgEntityLink --> AdminWorldview

    NsgGenerationFlow --> AdminOutline[Admin · 大纲生成]
    NsgGenerationFlow --> ClientParse

    NsgEmptyState --> AdminProject
    NsgEmptyState --> AdminOutline
    NsgEmptyState --> ClientParse
```

**依赖规则**：上层组件依赖下层，永不反向依赖。

---

## 7. Figma 落地流程图（flowchart）

> 设计师 / Figma AI 30 分钟速通流程。

```mermaid
flowchart TD
    Start([设计师拿到规范文档]) --> S1[Step 1<br/>装插件<br/>Tokens Studio]
    S1 --> S2[Step 2<br/>创建 Figma 文件结构<br/>8 个 Page]
    S2 --> S3[Step 3<br/>导入 tokens.json<br/>自动生成 Variables]
    S3 --> S4{渐变能导入吗?}
    S4 -->|否| S5[Step 3.5<br/>手建 5 个<br/>Gradient Styles]
    S4 -->|是| S6[Step 4<br/>建通用组件<br/>5 个]
    S5 --> S6
    S6 --> S7[Step 5<br/>建业务组件<br/>5 个]
    S7 --> S8[Step 6<br/>建布局组件<br/>3 个]
    S8 --> S9[Step 7<br/>建关键页面<br/>9 个 Frame]
    S9 --> S10[Step 8<br/>自检<br/>0 硬编码]
    S10 --> Check{通过?}
    Check -->|否| Fix[修复硬编码]
    Fix --> S10
    Check -->|是| Done[Step 9<br/>交付 + 版本记录]

    style Start fill:#2563EB,stroke:#1D4ED8,color:#FFFFFF
    style Done fill:#10B981,stroke:#047857,color:#FFFFFF
    style S4 fill:#FEF3C7,stroke:#F59E0B
    style Check fill:#FEF3C7,stroke:#F59E0B
    style Fix fill:#FEE2E2,stroke:#EF4444
```

**关键检查点**：步骤 4（渐变）和步骤 8（自检）都是必经决策点。

---

## 8. 生成任务状态机（stateDiagram）

> AI 生成任务的细粒度状态机（对应 `NsgGenerationFlow` 的 6 种任务状态）。

```mermaid
stateDiagram-v2
    [*] --> Idle: 任务创建

    Idle: Idle<br/>初始态
    Queued: Queued<br/>已排队
    InjectContext: 上下文注入<br/>L1+L2+L3 拼装
    CallingLLM: 调用 LLM<br/>HTTP 请求
    Streaming: 流式接收<br/>SSE chunks
    Parsing: 解析输出<br/>JSON Schema 校验
    Consistency: 一致性检查<br/>角色/世界观/剧情
    Saving: 持久化<br/>INSERT/UPDATE
    Done: Done<br/>◉ 完成
    Failed: Failed<br/>⊗ 失败
    Cancelled: Cancelled<br/>◐ 用户取消

    Idle --> Queued: 加入队列
    Queued --> InjectContext: 开始执行

    InjectContext --> CallingLLM: 拼装完成
    CallingLLM --> Streaming: 收到首个 chunk
    Streaming --> Streaming: 持续接收
    Streaming --> Parsing: 流结束
    Parsing --> Consistency: 解析成功
    Parsing --> Failed: 解析错误

    Consistency --> Saving: 检查通过
    Consistency --> Failed: 检查失败

    Saving --> Done: 持久化成功
    Saving --> Failed: 持久化失败

    InjectContext --> Cancelled: 用户取消
    CallingLLM --> Cancelled: 用户取消
    Streaming --> Cancelled: 用户取消

    Failed --> InjectContext: 重试
    Cancelled --> [*]

    note right of InjectContext
        上下文组装器
        Token 预算控制
    end note

    note right of Streaming
        前端 SSE 实时刷新
        NsgGenerationFlow 进度条
    end note
```

**关键状态**：5 个中间态（InjectContext / CallingLLM / Streaming / Parsing / Consistency / Saving）每个都有独立进度展示，前端 SSE 流式渲染。

---

## 9. 跨库跳转关系图（graph）

> 用户在大纲页能跳到哪些上游/下游节点。

```mermaid
graph LR
    subgraph Upstream[上游（依赖项）]
        P[项目]
        W[世界观]
        C[角色]
        O[大纲]
        CO[细纲]
    end

    subgraph Current[当前页]
        Page[任意 5 库页面]
    end

    subgraph Downstream[下游（产出项）]
        CH[章节]
        M[素材]
    end

    P -->|创建| W
    W -->|抽取| C
    C -->|拼装| O
    O -->|拆分| CO
    CO -->|生成| CH
    CH -->|补充| M

    Page -.点击跳转.-> P
    Page -.点击跳转.-> W
    Page -.点击跳转.-> C
    Page -.点击跳转.-> O
    Page -.点击跳转.-> CO
    Page -.点击跳转.-> CH
    Page -.点击跳转.-> M

    style Upstream fill:#EFF4FF,stroke:#2563EB
    style Current fill:#FFFFFF,stroke:#1E293B,stroke-width:2px
    style Downstream fill:#FEF2F6,stroke:#EC4899
```

**核心 UX 原则**：每个页面都是图的中心节点，7 个方向都可跳，永不迷路。

---

## 10. 设计 → 代码同步流程（flowchart）

```mermaid
flowchart LR
    subgraph Design[Figma 端]
        D1[设计师修改 Token]
        D2[设计师新建 Component]
        D3[设计师搭建页面]
    end

    subgraph Sync[同步层]
        S1[Tokens Studio<br/>导出 JSON]
        S2[组件命名<br/>Figma = 代码]
    end

    subgraph Code[代码端]
        C1[PR tokens.json]
        C2[PR tokens.css]
        C3[PR Vue 组件]
        C4[PR Storybook Story]
        C5[PR 业务页面接入]
    end

    subgraph Test[测试层]
        T1[CI 校验<br/>0 硬编码]
        T2[视觉回归测试]
        T3[A11y 自动检测]
    end

    subgraph Deploy[部署]
        DP[合并 + 上线]
    end

    D1 --> S1 --> C1
    C1 --> C2
    D2 --> S2 --> C3
    C3 --> C4
    D3 --> C5

    C2 --> T1
    C4 --> T1
    C5 --> T2
    C4 --> T3

    T1 --> DP
    T2 --> DP
    T3 --> DP

    style Design fill:#F5F1FF,stroke:#8B5CF6
    style Code fill:#EFF4FF,stroke:#2563EB
    style Test fill:#FEF3C7,stroke:#F59E0B
    style Deploy fill:#10B981,stroke:#047857,color:#FFFFFF
```

**关键纪律**：改一处必须四同步（Figma + JSON + CSS + Vue 组件），任一环节漏同步 PR 打回。

---

## 11. 使用方式速查

| 场景 | 用哪张图 | 怎么用 |
|------|---------|--------|
| 给产品讲"业务流转" | #1 创作链全景图 | 贴在 PRD 开头 |
| 给前端讲"组件依赖" | #6 组件层级图 | review 时的参考图 |
| 给设计师讲"落地步骤" | #7 Figma 流程图 | 写在 Figma 文件首页 |
| 给 AI 写文档 | #5 时序图 | 配合 #8 状态机 |
| 给新人讲"全貌" | #3 设计系统架构 | 入职第一天 |
| 自检"改对了吗" | #4 Token 派生树 | PR review checklist |
| 自检"覆盖率" | #10 同步流程 | 周会回顾 |
| 跨团队沟通 | #9 跨库跳转图 | 共享 Notion |

---

## 12. 渲染注意事项

| 工具 | 支持情况 | 备注 |
|------|---------|------|
| **GitHub** | ● 原生 | 直接粘到 `.md` 文件 |
| **VS Code** | ● 需装插件 | `Markdown Preview Mermaid Support` |
| **Typora** | ● 原生 | 偏好设置开启 |
| **Notion** | ● 原生 | `/code` 块选 Mermaid |
| **Obsidian** | ● 原生 | 默认开启 |
| **Figma** | ○ 需插件 | `Mermaid` 插件渲染成 SVG |
| **语雀** | ● 原生 | 代码块语言选 mermaid |
| **思源笔记** | ● 原生 | 默认开启 |
| **掘金 / CSDN** | ● 支持 | 代码块语言选 mermaid |

**样式覆盖**：如需自定义颜色，可加 `%%{init: {'theme': 'base', 'themeVariables': {...}}}%%` 头。

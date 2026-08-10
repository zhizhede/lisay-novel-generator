# 08 · Mermaid UI 设计图

> **所有 UI 设计图均用 Mermaid 语法**——可直接渲染、可二次编辑、可嵌入文档。
>
> **设计哲学**：Mermaid UI 适合表达**结构与层级**，不适合表达**像素级视觉效果**。
> 因此本节聚焦：
> 1. **页面布局骨架**（ASCII 升级版，矢量渲染）
> 2. **组件树结构**（DOM 层级 + Props 流转）
> 3. **交互流程**（用户行为 → 视觉反馈）
> 4. **响应式断点**（不同屏幕下的折叠/展开）
>
> **本节共 11 张图**，全部沿用 NSG 设计 token 配色（蓝 #2563EB / 紫 #8B5CF6 / 红 #EC4899）。
>
> **图标风格**：简笔线稿（详见 10-emoji-set.md）。

---

## 1. Admin · 项目空间列表页（flowchart）

> 标准"顶部导航 + 进度条 + 侧栏 + 表格"四段式骨架。

```mermaid
flowchart TB
    subgraph TopNav[TopBar · 顶部导航]
        Logo[LOGO<br/>⚙ Novel Admin]
        Nav1[项目空间]
        Nav2[角色库]
        Nav3[世界观]
        Nav4[AI 配置]
        Search[⌕ 全局搜索]
        User[☉ admin]
    end

    subgraph Stepper[创作链进度条 · 48px]
        S1((①立项<br/>◉))
        S2((②设定<br/>◉))
        S3((③人物<br/>◉))
        S4((④剧情<br/>◐))
        S5((⑤场景<br/>○))
        S6((⑥章节<br/>○))
        S7((⑦扩展<br/>○))
        S1 -.- L1[━━━━ 蓝渐变 ━━━━]
        L1 -.- S2
        S2 -.- L2[━━━━ 蓝渐变 �━━━]
        L2 -.- S3
        S3 -.- L3[━━━━ 紫渐变 ━━━━]
        L3 -.- S4
        S4 -.- L4[░░░░ 灰 ━━━━]
        L4 -.- S5
        S5 -.- L5[░░░░ 灰 �━━━]
        L5 -.- S6
        S6 -.- L6[░░░░ 灰 ━━━━]
        L6 -.- S7
        StepBtn[下一步：剧情 →]
    end

    subgraph Sidebar[Sidebar · 200px]
        F1[▢ 全部 12]
        F2[▢ 进行中 8]
        F3[▢ 已完结 3]
        F4[▢ 草稿 1]
    end

    subgraph Main[Main · 主内容区]
        Header[⊙ 项目空间<br/>管理所有小说项目]
        Toolbar[⌕ 搜索框]:::toolbar
        Filter[状态: 全部 ▾]:::toolbar
        CTA[+ 新建项目<br/>渐变品牌色]:::cta
        Table[┌──────────────────────────────────────────┐<br/>│ 项目名        状态  角色 章节 更新人 操作 │<br/>│ 都市异闻录  ◐生成中 12   3/24 zzd   ⋯  │<br/>│ 仙途问道    ●已发布  8  24/24 张三  ⋯  │<br/>│ 末日余晖    ○草稿    2   0/0  李四  ⋯  │<br/>│ ...                                       │<br/>└──────────────────────────────────────────┘]
        Pager[◀ 1 2 3 ▶  共 12 条]
    end

    TopNav --> Stepper
    Stepper --> Main
    Sidebar --> Main

    classDef cta fill:linear-gradient(135deg,#2563EB,#8B5CF6,#EC4899),stroke:#1D4ED8,color:#FFFFFF,stroke-width:2px
    classDef toolbar fill:#FAFBFC,stroke:#CBD2DB,color:#334155
```

**关键节点**：
- `Stepper` 的连接线 `━━━━`/`░░░░` 表征"已通过/未通过"
- 当前节点 `◐` 用紫红渐变
- 主 CTA `+ 新建项目` 用品牌渐变填充

---

## 2. Admin · 角色详情页（flowchart · 三栏式）

> "左主区 + 右实体侧栏"是详情页标准模板。

```mermaid
flowchart TB
    subgraph TopNav[TopBar]
        Logo[LOGO]
        Nav[主导航]
        User[☉ admin]
    end

    subgraph Stepper[创作链进度条]
        S1((◉))
        S2((◉))
        S3((◐))
        S4((○))
        S5((○))
        S6((○))
    end

    subgraph Breadcrumb[面包屑 32px]
        B1[⌂ 项目空间]
        B2[/]
        B3[▢ 都市异闻录]
        B4[/]
        B5[◉ 角色]
        B6[/]
        B7[林夕 ★当前]
    end

    subgraph DetailMain[DetailMain · 主内容 flex:1]
        subgraph Header[角色头部]
            Avatar[┌──────┐<br/>│ 林夕 │ 96×96 渐变头像<br/>└──────┘]
            Info[林夕<br/>[主角] · 23岁 · 女性]
            EditBtn[✎ 编辑]:::ghost
            RebornBtn[� 重生]:::ghost
        end

        subgraph Story[人物设定 · 段落]
            P[林夕是都市异闻录的女主角，拥有阴阳眼，能看见普通人看不见的灵体...]
        end

        subgraph Core[核心设定 · 标签列表]
            Tag1[阴阳眼]:::tag
            Tag2[家族秘术]:::tag
            Tag3[与陈墨的羁绊]:::tag
        end

        subgraph Tabs[Tabs 导航]
            Tab1[设定]:::active
            Tab2[AI 对话]
            Tab3[出场记录]
            Tab4[版本历史]
        end

        subgraph TabContent[Tab 内容区]
            Content[人物详情卡片 / 关系图谱 / 时间线]
        end

        subgraph Footer[底部操作区]
            AI[◌ AI 对话辅助]:::ghost
            Export[⇩ 导出]:::ghost
            Delete[⌫ 删除]:::danger
        end
    end

    subgraph DetailAside[DetailAside · 280px sticky]
        subgraph EntityLink[关联实体]
            EH[⏚ 关联实体]
            subgraph RoleGroup[◉ 角色 3]
                R1[林夕 [主角] ★当前]:::current
                R2[陈墨 [配角] →]
                R3[苏沐 [反派] →]
            end
            subgraph WvGroup[◐ 世界观 2]
                W1[都市异闻录·世界观 →]
                W2[阴阳规则体系 →]
            end
            subgraph OlGroup[▤ 大纲 3]
                O1[主线·第一章 →]
                O2[支线·身世之谜 →]
                O3[感情线 →]
            end
            subgraph CoGroup[▦ 细纲 5 查看全部 →]
                CO1[第 12 场景 · 雨夜对峙 →]
                CO2[第 8 场景 · 童年回忆 →]
            end
        end
    end

    TopNav --> Stepper --> Breadcrumb
    Breadcrumb --> DetailMain
    Breadcrumb --> DetailAside

    classDef cta fill:#2563EB,stroke:#1D4ED8,color:#FFFFFF
    classDef ghost fill:#FFFFFF,stroke:#CBD2DB,color:#334155
    classDef danger fill:#EF4444,stroke:#B91C1C,color:#FFFFFF
    classDef tag fill:#FCE7EE,stroke:#EC4899,color:#BE185D
    classDef active fill:#FFFFFF,stroke:#2563EB,color:#2563EB,stroke-width:2px
    classDef current fill:linear-gradient(135deg,#EFF4FF,#F5F1FF,#FEF2F6),stroke:#8B5CF6,color:#1E293B
```

**核心设计**：右栏 `EntityLink` 是"永不迷路"的导航中枢，4 组实体可一键跳转。

---

## 3. Client · AI 对话实验室（flowchart · 三栏对话式）

> 用户与角色 AI 对话的核心页面，左会话/中对话/右设置。

```mermaid
flowchart TB
    subgraph Header[顶部 60px]
        Title[✦ AI 对话实验室 · 都市异闻录]
        Mode[模式: 角色对话 ▾]
    end

    subgraph SessionLeft[SessionLeft · 200px]
        NewBtn[+ 新建会话]:::cta
        subgraph Sessions[会话列表]
            S1[◉ 当前会话]
            S2[○ 世界观推演]
            S3[○ 角色对话]
            S4[○ 剧情演练]
        end
    end

    subgraph ChatCenter[ChatCenter · flex:1]
        subgraph Messages[消息流 · 自上而下]
            subgraph UserMsg1[用户消息 · 右对齐]
                UB1[林夕，你为什么帮我？]
            end
            subgraph AIMsg1[AI 消息 · 左对齐]
                AIHead[◉ 林夕 · 头像]
                AIB1[因为...（AI 回复中...）]
                Loading[●●● 打字指示器]
            end
            subgraph UserMsg2[用户消息]
                UB2[你哥哥怎么了？]
            end
            subgraph AIMsg2[AI 消息]
                AIB2[...完整回复]
            end
        end
        subgraph Input[输入区 · 80px]
            Textarea[输入消息... Enter 发送 Shift+Enter 换行]
            SendBtn[➤ 发送]:::cta
        end
    end

    subgraph SettingRight[SettingRight · 240px sticky]
        subgraph ModelSection[模型配置]
            Model[模型: GPT-4 ▾]
            Temp[温度: ─●── 0.7]
            Len[长度: ──●─ 800]
        end
        subgraph SkillSection[◎ Skill]
            SK1[◉ 角色设定]
            SK2[◉ 世界观]
            SK3[○ 风格指南]
        end
        subgraph Actions[操作]
            Save[⎙ 保存会话]:::ghost
            Reset[↻ 重置]:::danger
        end
    end

    Header --> SessionLeft
    Header --> ChatCenter
    Header --> SettingRight

    classDef cta fill:linear-gradient(135deg,#2563EB,#8B5CF6,#EC4899),stroke:#1D4ED8,color:#FFFFFF
    classDef ghost fill:#FFFFFF,stroke:#CBD2DB,color:#334155
    classDef danger fill:#EF4444,stroke:#B91C1C,color:#FFFFFF
```

**视觉规则**：用户消息气泡右对齐渐变填充，AI 消息气泡左对齐浅灰底——一眼区分。

---

## 4. Client · 小说解析 3 步式（flowchart · 流程进度）

> "上传 → 解析 → 结果"的线性进度，每步独立可访问。

```mermaid
flowchart LR
    subgraph Step1[Step 1 · 上传 ◉ 已完成]
        S1Icon[⇧]
        S1Title[上传小说]
        S1Meta[都市奇缘.txt · 3.2MB]
        S1Action[重新上传]
    end

    subgraph Connector1[━━━━━━━ 蓝紫红渐变 ━━━━━━━]
    end

    subgraph Step2[Step 2 · 解析 ◐ 当前]
        S2Icon[⚙]
        S2Title[解析中]
        S2Meta[进度 65% · 预计剩余 2 分钟]
        S2Action[◐ 暂停] [� 取消]:::danger
    end

    subgraph Connector2[░░░░░░░░░ 灰未到达 ░░░░░░░░░]
    end

    subgraph Step3[Step 3 · 结果 ○ 未到达]
        S3Icon[▤]
        S3Title[查看结果]
        S3Meta[待解析完成后开放]
        S3Action[查看]
    end

    Step1 --> Connector1 --> Step2 --> Connector2 --> Step3

    subgraph ProgressDetail[进度详情]
        Bar[████████████░░░░░░░░ 65%]
        Current[当前步骤: 抽取章节结构]
        Detail[已识别 24 章 / 32 章]
        Stream[SSE 流式日志 ▾]
    end

    Step2 --> ProgressDetail

    classDef danger fill:#EF4444,stroke:#B91C1C,color:#FFFFFF
```

**关键设计**：步骤条用横线连接，已通过 = 渐变填充，未通过 = 灰描边。

---

## 5. NsgFlowStepper 组件树（graph）

> 核心业务组件的 DOM 结构 + Props 流向。

```mermaid
graph TB
    Root[NsgFlowStepper<br/>Props: steps, current, compact, clickable]

    Root --> Header[div.nsg-flow-stepper]
    Header --> Track[div.nsg-flow-track]
    Header --> NextBtn[div.nsg-flow-next]

    Track --> MapStep{v-for step}
    MapStep --> Connector[div.nsg-flow-connector<br/>:class = connectorActive]
    MapStep --> Node[div.nsg-flow-node]

    Node --> Tooltip[el-tooltip<br/>v-if step.tooltip]
    Node --> DirectDot[div.nsg-flow-dot<br/>v-else]

    Tooltip --> TooltipDot[div.nsg-flow-dot]
    DirectDot --> DotContent{dotContent}

    DotContent --> Icon[el-icon<br/>v-if step.icon]
    DotContent --> Check[span.nsg-flow-dot__check<br/>v-else-if status='done']
    DotContent --> Num[span.nsg-flow-dot__num<br/>v-else]

    Node --> Label[span.nsg-flow-label<br/>v-if !compact]

    NextBtn --> Hint[span.nsg-flow-next__hint]
    NextBtn --> Button[el-button @click=router.push]

    Button --> ButtonIcon[el-icon :is=nextStep.icon]
    Button --> ButtonText[nextStep.label]
    Button --> Arrow[el-icon.nsg-flow-next__arrow]

    subgraph StyleClasses[动态 class]
        SC1[.nsg-flow-dot--current<br/>渐变填充 + shadow-brand]
        SC2[.nsg-flow-dot--done<br/>蓝实心]
        SC3[.nsg-flow-dot--pending<br/>灰描边]
        SC4[.nsg-flow-dot--locked<br/>暗灰]
        SC5[.nsg-flow-connector--active<br/>渐变填充]
        SC6[.nsg-flow-node--clickable<br/>cursor: pointer]
    end

    Node -.class.-> SC1
    Node -.class.-> SC2
    Node -.class.-> SC3
    Node -.class.-> SC4
    Node -.class.-> SC6
    Connector -.class.-> SC5

    style Root fill:#FFFFFF,stroke:#8B5CF6,stroke-width:3px
    style StyleClasses fill:#F5F1FF,stroke:#8B5CF6
```

---

## 6. NsgGenerationFlow 组件树（graph · 状态机驱动）

> 生成进度看板的 DOM 结构 + 状态机。

```mermaid
graph TB
    Root[NsgGenerationFlow<br/>Props: tasks, overall, pausable, cancelable]

    Root --> Container[div.nsg-generation-flow]
    Container --> Title[div.nsg-gen-title<br/>� 正在生成：大纲 v2]
    Container --> TaskList[div.nsg-gen-tasks]
    Container --> Footer[div.nsg-gen-footer]

    TaskList --> MapTask{v-for task}
    MapTask --> TaskRow[div.nsg-gen-task-row]

    TaskRow --> LeftBar[div.nsg-gen-task-bar<br/>4px 渐变边条 当前任务]
    TaskRow --> TaskContent[div.nsg-gen-task-content]

    TaskContent --> TaskLabel[div.nsg-gen-task-label]
    TaskContent --> TaskStatus[div.nsg-gen-task-status]
    TaskContent --> TaskProgress[el-progress<br/>v-if running]
    TaskContent --> TaskDuration[span.nsg-gen-duration<br/>font-mono]
    TaskContent --> TaskError[div.nsg-gen-error<br/>v-if failed]

    Footer --> OverallLabel[进度: 45%]
    Footer --> OverallBar[div.nsg-gen-overall-bar]
    Footer --> PauseBtn[el-button @click=pause]
    Footer --> CancelBtn[el-button @click=cancel type=danger]

    subgraph StateMachine[任务状态机]
        Idle[pending]:::pending
        Running[running]:::running
        Done[done]:::done
        Failed[failed]:::failed
        Idle -->|start| Running
        Running -->|success| Done
        Running -->|error| Failed
        Failed -->|retry| Idle
        Done -->|restart| Idle
    end

    TaskStatus -.状态映射.-> StateMachine

    classDef pending fill:#FAFBFC,stroke:#CBD2DB,color:#647386
    classDef running fill:linear-gradient(135deg,#EFF4FF,#F5F1FF,#FEF2F6),stroke:#8B5CF6,color:#1E293B
    classDef done fill:#2563EB,stroke:#1D4ED8,color:#FFFFFF
    classDef failed fill:#FEE2E2,stroke:#EF4444,color:#B91C1C
```

**关键设计**：当前任务行的左侧 4px 渐变边条 + 进度条流动动画，视觉聚焦效果。

---

## 7. NsgEntityLink 组件树（graph · 分组跳转）

```mermaid
graph TB
    Root[NsgEntityLink<br/>Props: groups]

    Root --> Card[div.nsg-entity-link]
    Card --> Header[div.nsg-el-header<br/>⏚ 关联实体]

    Card --> MapGroup{v-for group}
    MapGroup --> Group[div.nsg-el-group]

    Group --> GroupTitle[div.nsg-el-group-title<br/>◉ 角色 3]
    Group --> ItemList[div.nsg-el-items]

    ItemList --> MapItem{v-for item}
    MapItem --> Item[div.nsg-el-item]

    Item --> ItemName[span.nsg-el-name]
    Item --> ItemBadge[NsgRoleChip<br/>v-if badge]
    Item --> ItemArrow[el-icon.nsg-el-arrow<br/>→]

    Group --> Overflow[div.nsg-el-overflow<br/>v-if overflow > 0<br/>查看全部 →]

    subgraph EntityTypes[实体类型图标映射]
        ET1[◉ character]:::blue
        ET2[◐ worldview]:::violet
        ET3[▤ outline]:::red
        ET4[▦ chapter-outline]:::blue
        ET5[▣ chapter]:::violet
        ET6[▥ material]:::red
    end

    GroupTitle -.类型映射.-> EntityTypes

    classDef blue fill:#EFF4FF,stroke:#2563EB,color:#1D4ED8
    classDef violet fill:#F5F1FF,stroke:#8B5CF6,color:#6D28D9
    classDef red fill:#FEF2F6,stroke:#EC4899,color:#BE185D
```

**视觉规则**：实体类型图标颜色沿用蓝→紫→红渐变映射，与状态机一致。

---

## 8. 响应式断点布局（flowchart · 断点决策树）

> 同一页面在不同屏幕下的折叠/展开规则。

```mermaid
flowchart TB
    Start([用户访问页面]) --> Detect{屏幕宽度?}

    Detect -->|xs &lt; 640px| XS[xs · 手机]
    Detect -->|sm 640-768px| SM[sm · 小平板]
    Detect -->|md 768-1024px| MD[md · 平板]
    Detect -->|lg 1024-1280px| LG[lg · 小桌面]
    Detect -->|xl 1280-1536px| XL[xl · 标准桌面]
    Detect -->|2xl &gt; 1536px| XXL[2xl · 大桌面]

    subgraph XSLayout[xs 单栏]
        XS1[Sidebar 折叠为抽屉<br/>点汉堡按钮唤起]
        XS2[主内容占满]
        XS3[EntityLink 移到底部<br/>折叠为可展开面板]
        XS4[表格转卡片列表]
        XS5[FlowStepper 横向滚动]
    end

    subgraph SMLayout[sm 单栏]
        SM1[Sidebar 收起为图标]
        SM2[主内容占满]
        SM3[EntityLink 简化版]
        SM4[表格紧凑模式]
    end

    subgraph MDLayout[md 双栏]
        MD1[Sidebar 完整]
        MD2[主内容占主区]
        MD3[Tabs 简化]
        MD4[EntityLink 底部]
    end

    subgraph LGLayout[lg 三栏 · 默认]
        LG1[Sidebar 200px]
        LG2[主内容 flex]
        LG3[EntityLink 280px sticky]
        LG4[FlowStepper 全展开]
    end

    subgraph XLLayout[xl 三栏 · 大留白]
        XL1[同上 + 间距 +20%]
        XL2[字号 +1px]
    end

    subgraph XXLLayout[2xl 三栏 · 居中]
        XXL1[内容区最大 1440px 居中]
        XXL2[两侧留白]
    end

    XS --> XSLayout
    SM --> SMLayout
    MD --> MDLayout
    LG --> LGLayout
    XL --> XLLayout
    XXL --> XXLLayout

    style XS fill:#FEF2F6,stroke:#EC4899
    style SM fill:#FCE7EE,stroke:#EC4899
    style MD fill:#F5F1FF,stroke:#8B5CF6
    style LG fill:#FFFFFF,stroke:#1E293B,stroke-width:2px
    style XL fill:#EFF4FF,stroke:#2563EB
    style XXL fill:#DBE6FE,stroke:#2563EB
```

**核心规则**：断点 lg (1024-1280px) 是默认设计基准，向下逐步折叠，向上扩展留白。

---

## 9. 主题切换流程（flowchart）

> 通过 CSS Variables 实现主题切换，零代码侵入。

```mermaid
flowchart LR
    subgraph Default[默认主题 · 白底蓝紫红]
        D1[--nsg-color-brand-blue-500<br/>#2563EB]
        D2[--nsg-color-brand-violet-500<br/>#8B5CF6]
        D3[--nsg-color-brand-red-500<br/>#EC4899]
        D4[--nsg-surface-base<br/>#FFFFFF]
    end

    subgraph Midnight[暗夜主题 · 黑底紫蓝]
        M1[--nsg-color-brand-blue-500<br/>#3B82F6]
        M2[--nsg-color-brand-violet-500<br/>#A78BFA]
        M3[--nsg-color-brand-red-500<br/>#F472B6]
        M4[--nsg-surface-base<br/>#0F172A]
    end

    subgraph Sunset[日落主题 · 白底橙粉]
        S1[--nsg-color-brand-blue-500<br/>#F59E0B]
        S2[--nsg-color-brand-violet-500<br/>#F97316]
        S3[--nsg-color-brand-red-500<br/>#EC4899]
        S4[--nsg-surface-base<br/>#FFFFFF]
    end

    Default -->|data-theme='midnight'| Midnight
    Default -->|data-theme='sunset'| Sunset
    Midnight -->|data-theme='default'| Default
    Sunset -->|data-theme='default'| Default

    User[用户在设置页切换] -->|写入 localStorage| Storage[(localStorage<br/>theme = 'xxx')]
    Storage -->|页面加载时读取| ApplyJS[App.vue onMounted]
    ApplyJS -->|document.documentElement<br/>setAttribute data-theme| DOM[html 元素]
    DOM -->|CSS 选择器匹配| Switch[data-theme='xxx']<br/>{ 覆写 CSS Variables }
    Switch --> Render[所有组件自动重新渲染]

    style Default fill:#FFFFFF,stroke:#1E293B,stroke-width:2px
    style Midnight fill:#0F172A,stroke:#3B82F6,color:#FFFFFF
    style Sunset fill:#FFFFFF,stroke:#F59E0B
```

**关键设计**：所有组件不感知主题存在，只读取 CSS Variables——主题切换是"零代码"。

---

## 10. 视觉焦点热力图（flowchart · 用户视线追踪）

> 用户进入页面后，视线自然停留的区域（基于 F 型阅读模式 + 业务流转化）。

```mermaid
flowchart TB
    subgraph Page[页面热力图]
        subgraph H1[✸✸✸✸✸ 顶部进度条]
            Step[创作链 7 节点]
        end
        subgraph H2[✸✸✸✸ 主标题]
            Title[⊙ 项目空间<br/>管理所有小说项目]
        end
        subgraph H3[✸✸✸ 工具栏]
            Toolbar[⌕ 搜索 + 筛选 + 新建]
        end
        subgraph H4[✸✸✸✸✸ 表格首行]
            Row1[都市异闻录 ◐生成中]
        end
        subgraph H5[✸✸ 表格次行]
            Row2[仙途问道 ●已发布]
        end
        subgraph H6[✸ 表格其他行]
            Row3[...]
        end
        subgraph H7[✸✸ 分页器]
            Pager[◀ 1 2 3 ▶]
        end
        subgraph H8[○ 侧栏]
            Sidebar[分类导航]
        end
    end

    Eye[☉ 用户视线轨迹] --> H1
    H1 --> H2
    H2 --> H3
    H3 --> H4
    H4 --> H5
    H5 --> H6
    H6 --> H7
    H7 -.偶尔扫过.-> H8

    style H1 fill:linear-gradient(135deg,#FEE2E2,#FECACA),stroke:#EF4444,color:#7F1D1D
    style H2 fill:#FEF3C7,stroke:#F59E0B,color:#78350F
    style H3 fill:#FEF3C7,stroke:#F59E0B,color:#78350F
    style H4 fill:linear-gradient(135deg,#FEE2E2,#FECACA),stroke:#EF4444,color:#7F1D1D
    style H5 fill:#DBE6FE,stroke:#2563EB,color:#1E293B
    style H6 fill:#FAFBFC,stroke:#94A0B0,color:#1E293B
    style H7 fill:#DBE6FE,stroke:#2563EB,color:#1E293B
    style H8 fill:#E5E9F0,stroke:#647386,color:#1E293B
```

**设计纪律**：
- 进度条（H1）和首行（H4）是"✸✸�✸✸"重点设计区域
- 侧栏（H8）允许低饱和度，不抢焦点
- 主 CTA（新建项目）必须落在 H3 工具栏右侧

---

## 11. 设计验收雷达图（flowchart · 六维自检）

> 每个新页面交付前的六维自检雷达图。

```mermaid
flowchart TB
    Start([新页面交付前]) --> Six{六维自检}

    Six --> D1[1 Token 覆盖<br/>0 硬编码]
    Six --> D2[2 流转可见<br/>FlowStepper 必现]
    Six --> D3[3 业务流转<br/>EntityLink + StepCard]
    Six --> D4[4 响应式<br/>6 断点全覆盖]
    Six --> D5[5 状态完整<br/>loading / empty / error]
    Six --> D6[6 可访问性<br/>对比度 + 键盘导航]

    D1 --> Q1{颜色全部走<br/>CSS Variables?}
    Q1 -->|否| F1[⊗ 失败<br/>提取到 tokens.css]
    Q1 -->|是| Pass1[◉]

    D2 --> Q2{5 库页面有<br/>FlowStepper?}
    Q2 -->|否| F2[⊗ 失败<br/>顶部加 NsgFlowStepper]
    Q2 -->|是| Pass2[◉]

    D3 --> Q3{详情页有<br/>EntityLink?}
    Q3 -->|否| F3[⊗ 失败<br/>加 NsgEntityLink 侧栏]
    Q3 -->|是| Pass3[�]

    D4 --> Q4{6 断点<br/>都验证?}
    Q4 -->|否| F4[⊗ 失败<br/>补充断点样式]
    Q4 -->|是| Pass4[◉]

    D5 --> Q5{3 状态<br/>都有设计?}
    Q5 -->|否| F5[⊗ 失败<br/>补 empty + error 设计]
    Q5 -->|是| Pass5[�]

    D6 --> Q6{对比度 ≥ 4.5<br/>键盘可达?}
    Q6 -->|否| F6[⊗ 失败<br/>修正对比度 + focus]
    Q6 -->|是| Pass6[◉]

    Pass1 & Pass2 & Pass3 & Pass4 & Pass5 & Pass6 --> Done([◉ 通过<br/>可交付])
    F1 & F2 & F3 & F4 & F5 & F6 -.修复后.-> Six

    style Pass1 fill:#ECFDF5,stroke:#10B981,color:#065F46
    style Pass2 fill:#ECFDF5,stroke:#10B981,color:#065F46
    style Pass3 fill:#ECFDF5,stroke:#10B981,color:#065F46
    style Pass4 fill:#ECFDF5,stroke:#10B981,color:#065F46
    style Pass5 fill:#ECFDF5,stroke:#10B981,color:#065F46
    style Pass6 fill:#ECFDF5,stroke:#10B981,color:#065F46
    style F1 fill:#FEE2E2,stroke:#EF4444,color:#7F1D1D
    style F2 fill:#FEE2E2,stroke:#EF4444,color:#7F1D1D
    style F3 fill:#FEE2E2,stroke:#EF4444,color:#7F1D1D
    style F4 fill:#FEE2E2,stroke:#EF4444,color:#7F1D1D
    style F5 fill:#FEE2E2,stroke:#EF4444,color:#7F1D1D
    style F6 fill:#FEE2E2,stroke:#EF4444,color:#7F1D1D
    style Done fill:#10B981,stroke:#047857,color:#FFFFFF,stroke-width:3px
```

**核心规则**：六维全部 ◉ 才能交付，缺一不可。

---

## 12. 使用方式

| 场景 | 推荐图 | 用法 |
|------|--------|------|
| 给前端工程师讲 DOM 结构 | #5 / #6 / #7 组件树图 | 写代码前的视觉确认 |
| 给设计师讲页面骨架 | #1 / #2 / #3 / #4 页面布局图 | Figma 搭建前的草图 |
| 给产品讲 UX 焦点 | #10 热力图 | 评审焦点设计 |
| 给新人讲响应式 | #8 断点决策树 | 入职培训 |
| PR review checklist | #11 六维自检图 | 每个页面 PR 必过 |
| 给运营讲主题切换 | #9 主题流程图 | 演示未来扩展 |

---

## 13. 与 ASCII 线框的差异

| 维度 | ASCII 线框（05） | Mermaid UI 图（本节） |
|------|-----------------|---------------------|
| **可渲染** | ✗ 纯文本 | ◉ 矢量图 |
| **可编辑** | ○ | ◉（改 Mermaid 即改图） |
| **可交互** | ✗ | ◉（部分平台支持 hover） |
| **可嵌入** | ○ 仅 markdown | ◉ markdown / HTML / Notion |
| **信息密度** | 高（像素级） | 中（结构级） |
| **维护成本** | 高（重画） | 低（改代码） |
| **适用阶段** | 终稿前细节对齐 | 早期骨架沟通 |

**建议工作流**：
1. **早期**：用 Mermaid UI 图沟通结构（本次新增）
2. **中期**：用 Figma / ASCII 线框确认细节
3. **交付**：用 Storybook / 真实页面验收

---

## 14. 渲染注意事项

| 工具 | 支持 | 备注 |
|------|------|------|
| **GitHub** | ● | 原生 mermaid 块 |
| **VS Code** | ● | 装 Markdown Preview Mermaid Support |
| **Typora** | ● | 原生 |
| **Notion** | ● | /code 块选 mermaid |
| **Obsidian** | ● | 原生 |
| **Figma** | ○ | 装 Mermaid 插件渲染 SVG |
| **语雀** | ● | 代码块选 mermaid |
| **掘金 / CSDN** | ● | 代码块选 mermaid |
| **Confluence** | ○ | 需装 Mermaid 宏 |

**样式覆盖**：如需统一风格，可加 `%%{init: {'theme': 'base', 'themeVariables': {'primaryColor': '#2563EB', 'primaryTextColor': '#fff'}}}%%` 头。

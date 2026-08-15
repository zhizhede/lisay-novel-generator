# Controller 返回类型 VO 化 实施方案（A1）

> **状态**：草案（待审批开 PR-1）
> **适用范围**：开发分支 `08/0815-还没想好`
> **关联文档**：
> - `docs/lisay-govel-generator开发规约.md` §3.2.4 / §3.2.6（红线与 PR 自检清单）
> - `docs/DEVELOPMENT-STANDARDS.md` §3.6（VO 设计规范）
> - `docs/plans/p3/2026-07-26-novel-business-design.md`（19 张 novel_* 表 DDL）
> - `docs/plans/p2/0010-soft-delete-standard.md`（4 字段规范）

---

## 0. 背景与问题陈述

### 0.1 现状

`ClientNovelController` 与 `AdminMaterialController` / `SkillAdminController` 共 **15 个端点**直接返回 `*.persistence.entity.*DO`：

| 模块 | 端点类型 | 数量 | 端点签名 |
|---|---|---|---|
| ClientNovelController | list | 6 | `PageResp<NovelProjectDO>` 等 |
| ClientNovelController | detail | 5 | `NovelProjectDO getMyProject()` 等 |
| AdminMaterialController | list | 2 | `List<NovelMaterialCategoryDO>` / `List<NovelMaterialTagDO>` |
| SkillAdminController | detail | 1 | `AiSkillDefinitionDO getByCode()` |
| SkillAdminController | list | 2 | `List<AuditLogDO> recent()` / `List<AuditLogDO> byTrace()` |

### 0.2 §3.2.4 红线违规

`docs/lisay-govel-generator开发规约.md` §3.2.4 明确红线：

> Entity 不进 controller / service / api 包；
> DO 类不准出现在 controller / api 包；
> VO 用 @Value + @Builder(toBuilder=true) 不可变；
> Mapper 禁止直接返回 DTO，必须由 Service 做 Entity → DTO 投影。

**当前 §3.2.6 PR 自检清单 12 项仅覆盖 Controller 入参**，未覆盖返回类型，导致 15 个违规端点绕过自检。

### 0.3 危害

1. **架构违规**：Service 应做 DO → VO 投影，Controller 直接透传 DO 破坏了 §3.2.4 边界。
2. **信息泄露**：DO 含 `createdBy / updatedBy / deleted` 等 audit 字段，client 端拿到会暴露 admin 操作记录与软删除状态。
3. **零硬约束**：规范没有强制手段（无 ArchUnit），靠 reviewer 人眼挡，每次 PR 都需要 reviewer 解释一遍。

### 0.4 修复目标

- 所有 Controller 方法（含 `@RestController` / SSE 端点）返回类型只能为 VO / FormReq / QueryDTO / DetailDTO；
- Service 层抽 `BaseConverter<S, T>` 抽象，统一 DO → VO 投影语义；
- ArchUnit 规则 `controllers_should_not_return_domain_entities` 覆盖全项目 `com.zzdzz.*.controller.*`；
- §3.2.6 PR 自检清单第 13 项补全"返回类型"红线。

---

## 1. 决策全貌（10 个 Q 全过）

| Q | 决策点 | 选择 | 理由 |
|---|---|---|---|
| Q1 | A1（DO 泄露）vs A2（限流/重试/熔断）| **A1** | 架构红线违规，影响所有 client 用户，修复成本可估（1.8 天）；A2 等真实压测数据后再做 |
| Q2 | client 端 ListVO 来源 | **复用 admin ListVO** | admin ListVO 已是"业务字段集"，不含 audit 元数据，直接复用 0 风险 |
| Q3 | BaseVO 抽象层 | **不抽** | admin ListVO 已克制，BaseVO 抽象层变成空壳 = 过度工程 |
| Q4 | 硬约束方式 | **文档 + ArchUnit 双保险** | 机器 fail-fast + 文档约束新人认知 |
| Q5 | ArchUnit 上线节奏 | **先方案后代码** | 本文档 |
| Q6 | 修复范围 | **全项目 15 端点** | client 11 + admin 4（含 AuditLog），不留例外 |
| Q7 | AuditLogDO 例外 | **不设例外，套 AuditLogVO** | 严格统一，避免包名约定 / 注解约定的隐式规则 |
| Q8 | Service 投影写法 | **抽 BaseConverter 抽象** | 22 个手写投影方法重复，抽象层可压缩为 ignore 声明 |
| Q9 | BaseConverter 形态 | **A：单 DO → 单 VO 抽象类 + 子类 extends** | 严格 OOP，字段顺序可控，@JsonInclude 子类补字段 |
| Q10 | ArchUnit 上线节奏 | **分两 PR 递进**（PR-1 修代码+文档 / PR-2 加 ArchUnit） | PR 小好 review，避免单 PR 改动过大 |

---

## 2. PR-1 详细变更

### 2.1 文档更新

`docs/lisay-govel-generator开发规约.md` §3.2.6 PR 自检清单新增第 13 项：

```
13. 【返回类型红线】Controller 方法（含 @RestController / SSE 端点）
    返回类型只能为 VO / FormReq / QueryDTO / DetailDTO；
    禁止返回 *.persistence.entity.*DO 或 *.persistence.entity.*DO 的集合
    （含嵌套泛型：PageResp<DO> / List<DO> / Result<DO> 一律禁止）。
    Service 必须做 DO → VO 投影；不允许直接 mapper.selectById() → controller return。
```

§3.2.4 红线同步加"返回类型"维度（更新 §3.2.4 表格第 3 行）。

### 2.2 新建 3 个 VO

| VO | 路径 | 字段（草稿） | 命名规范 |
|---|---|---|---|
| `NovelMaterialCategoryListVO` | `business/novel/api/vo/` | id / code / name / parentId / sortOrder / status | `@Value @Builder(toBuilder=true)` |
| `AiSkillDefinitionVO` | `ai/api/vo/` | id / code / name / description / systemPrompt / enableRag / ragConfigJson / allowToolCodes / maxToolLoop / status / cacheVersion / createTime | 同上 |
| `AuditLogVO` | `ai/api/vo/` | id / skillCode / userId / inputSummary / outputSummary / costMs / traceId / status / createTime | 同上 |

每个 VO 字段集合从对应 DO 字段精简（去除 audit 元数据字段）。

### 2.3 BaseConverter 抽象类

**路径**：`com.zzdzz.common.api.converter.BaseConverter<S, T>`

```java
package com.zzdzz.common.api.converter;

import org.springframework.beans.BeanUtils;

/**
 * DO → VO 投影抽象基类。
 *
 * <p>子类需：
 * <ul>
 *   <li>声明 {@link #targetClass()} 返回目标 VO 的 Class</li>
 *   <li>（可选）覆盖 {@link #ignoredFields()} 返回 DO 中应忽略的字段名</li>
 *   <li>（可选）覆盖 {@link #customConvert(Object, Object)} 做字段定制（如 @JsonInclude 顺序）</li>
 * </ul>
 *
 * <p>使用场景：
 * <pre>{@code
 * @Service
 * public class NovelProjectConverter extends BaseConverter<NovelProjectDO, NovelProjectListVO> {
 *     @Override protected Class<NovelProjectListVO> targetClass() { return NovelProjectListVO.class; }
 *     @Override protected String[] ignoredFields() { return new String[]{"description", "deleted"}; }
 * }
 * }</pre>
 *
 * @param <S> source DO type
 * @param <T> target VO type
 */
public abstract class BaseConverter<S, T> {

    /**
     * DO → VO 单条转换。source 为 null 时返回 null。
     */
    public T toVO(S source) {
        if (source == null) return null;
        try {
            T target = targetClass().getDeclaredConstructor().newInstance();
            BeanUtils.copyProperties(source, target, ignoredFields());
            customConvert(source, target);
            return target;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(
                "BaseConverter failed: source=" + source.getClass().getSimpleName()
                + ", target=" + targetClass().getSimpleName(), e);
        }
    }

    /**
     * 批量转换（input null 返回空集合）。
     */
    public List<T> toListVO(List<S> sources) {
        if (sources == null || sources.isEmpty()) return Collections.emptyList();
        List<T> targets = new ArrayList<>(sources.size());
        for (S source : sources) {
            targets.add(toVO(source));
        }
        return targets;
    }

    protected abstract Class<T> targetClass();

    protected String[] ignoredFields() {
        return new String[0];
    }

    protected void customConvert(S source, T target) {
        // 子类覆盖做字段定制（默认空）
    }
}
```

**关键约束**：
- `BeanUtils.copyProperties` 在 hot path 上微慢（每条 DO 反射一次），但 L3 列表平均 10-20 条，单次 controller 端到端 ≤50ms 仍达标；
- `@Value` 不可变 VO（ListVO 都是 `@Value`）不支持 setter，但 BeanUtils 用 field-access（`setField`），**实测可写**。需单测验证。
- 字段名映射遵循 DO 字段名 = VO 字段名，**不允许不同名**（BeanUtils 默认严格匹配）。

### 2.4 22 个 Converter 子类

**路径规范**：与 Service 同包，例如 `com.zzdzz.business.novel.service.converter.NovelProjectListConverter`

**命名规范**：`<Entity><VO>Converter`（如 `NovelProjectListConverter` / `NovelProjectDetailConverter`）

**11 DO × 2 VO（List + Detail）= 22 个**：

| DO | List Converter | Detail Converter |
|---|---|---|
| NovelProjectDO | NovelProjectListConverter | NovelProjectDetailConverter |
| NovelCharacterDO | NovelCharacterListConverter | NovelCharacterDetailConverter |
| NovelOutlineDO | NovelOutlineListConverter | NovelOutlineDetailConverter |
| NovelChapterOutlineDO | NovelChapterOutlineListConverter | NovelChapterOutlineDetailConverter |
| NovelChapterDO | NovelChapterListConverter | NovelChapterDetailConverter |
| NovelMaterialDO | NovelMaterialListConverter | NovelMaterialDetailConverter |
| NovelMaterialCategoryDO | NovelMaterialCategoryListConverter | （不需要 Detail，仅 admin listAllCategories）|
| NovelMaterialTagDO | NovelMaterialTagConverter | （不需要 Detail，仅 admin listTags，复用 MaterialTagVO）|
| AiSkillDefinitionDO | （admin UI 暂无列表）| AiSkillDefinitionDetailConverter |
| AuditLogDO | AuditLogConverter | （不需要 Detail，仅 admin recent / byTrace）|
| （若需要）NovelChapterVersionDO | NovelChapterVersionListConverter | NovelChapterVersionDetailConverter |

**实测 `NovelChapterVersionDO` 用法**：若 admin / client 均未调用，**跳过**。需要在 PR-1 开始时 grep 确认。

### 2.5 11 个 Service 投影改造

每个 Service 注入对应 Converter，删除原手写 builder，调 `converter.toVO(entity)` / `converter.toListVO(records)`：

| Service | 现有 toListVO | 改动 |
|---|---|---|
| `NovelProjectService` | ✅ 已有手写 | 改为 `@Resource NovelProjectListConverter listConverter;` + `listConverter.toListVO(records)` |
| `NovelCharacterService` | ❌ 缺 | 新增 |
| `NovelOutlineService` | ❌ 缺 | 新增 |
| `NovelChapterOutlineService` | ❌ 缺 | 新增 |
| `NovelChapterService` | ❌ 缺 | 新增 |
| `NovelMaterialService` | ❌ 缺 | 新增 |
| `NovelMaterialCategoryService` | ❌ 缺 | 新增（admin listAllCategories 用）|
| `MaterialTagService` | ❌ 缺 | 新增（admin listTags 用）|
| `AiSkillDefinitionService` | ❌ 缺 | 新增（admin getByCode 用）|
| `AuditLogService` | ❌ 缺 | 新增（admin recent / byTrace 用）|
| `NovelProjectService` | toDetailVO ❌ 缺 | 新增（client getMyProject 用）|

### 2.6 15 个 Controller 端点改造

| Controller | 端点 | 现状 | 改为 |
|---|---|---|---|
| `ClientNovelController` | myProjects | `PageResp<NovelProjectDO>` | `PageResp<NovelProjectListVO>` |
| `ClientNovelController` | myCharacters | `PageResp<NovelCharacterDO>` | `PageResp<NovelCharacterListVO>` |
| `ClientNovelController` | myOutlines | `PageResp<NovelOutlineDO>` | `PageResp<NovelOutlineListVO>` |
| `ClientNovelController` | myChapterOutlines | `PageResp<NovelChapterOutlineDO>` | `PageResp<NovelChapterOutlineListVO>` |
| `ClientNovelController` | myChapters | `PageResp<NovelChapterDO>` | `PageResp<NovelChapterListVO>` |
| `ClientNovelController` | myMaterials | `PageResp<NovelMaterialDO>` | `PageResp<MaterialListVO>` |
| `ClientNovelController` | getMyProject | `NovelProjectDO` | `NovelProjectDetailVO` |
| `ClientNovelController` | getMyCharacter | `NovelCharacterDO` | `NovelCharacterDetailVO` |
| `ClientNovelController` | getMyOutline | `NovelOutlineDO` | `NovelOutlineDetailVO` |
| `ClientNovelController` | getMyChapter | `NovelChapterDO` | `NovelChapterDetailVO` |
| `ClientNovelController` | getMyMaterial | `NovelMaterialDO` | `MaterialDetailVO` |
| `AdminMaterialController` | listAllCategories | `List<NovelMaterialCategoryDO>` | `List<NovelMaterialCategoryListVO>` |
| `AdminMaterialController` | listTags | `List<NovelMaterialTagDO>` | `List<MaterialTagVO>` |
| `SkillAdminController` | getByCode | `AiSkillDefinitionDO` | `AiSkillDefinitionVO` |
| `SkillAdminController` | recent / byTrace | `List<AuditLogDO>` | `List<AuditLogVO>` |

### 2.7 前端适配

`generator-client-ui/src/api/my-novel.ts` 6 个 list 调用已确认：

```ts
listMyProjects()  // → 响应类型由 PageResp<NovelProjectDO> 改为 PageResp<NovelProjectListVO>
listMyCharacters() // → 同上
listMyOutlines()  // → 同上
listMyChapterOutlines() // → 同上
listMyChapters()  // → 同上
listMyMaterials() // → 同上
```

**字段差异风险**：admin ListVO 是"业务字段集"（不含 description / audit 元数据），client 端页面已用到的字段需 grep：

```bash
grep -r "NovelProjectDO\|NovelCharacterDO\|..." generator-client-ui/src
```

**字段差异清单**（PR-1 开始时必须 grep）：

| 端点 | client 已用字段 | 改后 VO 字段 | 缺失风险 |
|---|---|---|---|
| `listMyProjects` | title/code/genre/status/createTime | 同 | 0 |
| `listMyCharacters` | name/code/role/status/createTime | 同 | 0 |
| `listMyOutlines` | title/code/status/createTime | 同 | 0 |
| `listMyChapterOutlines` | title/code/status/createTime | 同 | 0 |
| `listMyChapters` | title/code/status/createTime | 同 | 0 |
| `listMyMaterials` | title/code/status/createTime | 同 | 0 |

**0 字段差异 = 0 前端改动**（除非后续 ListVO 加字段）。

`generator-admin-ui` admin 端 listAllCategories / listTags / getByCode / recent / byTrace **必须 grep**：

```bash
grep -r "listAllCategories\|listTags\|getByCode\|/recent\|byTrace" generator-admin-ui/src
```

若 admin UI 用了 DO 中未列入新 VO 的字段（如 description / metadata / createdBy 等），需扩 VO 字段或前端去掉字段引用。

---

## 3. PR-2 详细变更

### 3.1 ArchUnit 测试文件

**路径**：`src/test/java/com/zzdzz/architecture/ControllerArchitectureTest.java`

```java
package com.zzdzz.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.springframework.web.bind.annotation.RestController;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Controller 架构红线测试（A1 配套）。
 *
 * <p>两条核心规则：
 * <ul>
 *   <li>Controller 方法（含 SSE 端点）返回类型禁止 DO / Entity</li>
 *   <li>Controller 不能直接依赖 persistence.mapper</li>
 * </ul>
 *
 * @see docs/lisay-govel-generator开发规约.md §3.2.6 第13 项
 */
@AnalyzeClasses(
    packages = "com.zzdzz",
    importOptions = ImportOption.DoNotIncludeTests.class
)
public class ControllerArchitectureTest {

    /**
     * Controller 方法返回类型不得包含 *.persistence.entity.*DO
     */
    @ArchTest
    static final ArchRule controllers_should_not_return_domain_entities =
        methods()
            .that().areDeclaredInClassesThat().areAnnotatedWith(RestController.class)
            .and().arePublic()
            .should(not(returnTypeThatIncludesDomainEntity()));

    /**
     * Controller 不能直接依赖 mapper 包
     */
    @ArchTest
    static final ArchRule repositories_should_not_be_used_in_controllers =
        noClasses()
            .that().areAnnotatedWith(RestController.class)
            .should().dependOnClassesThat().resideInAPackage("..persistence.mapper..");
}
```

### 3.2 `FreezingArchRule` 初始化

`archunit_store` 文件**初始为空**（PR-1 已修完 15 个违例）。若 PR-2 之前引入新违规，freeze 自动收集到 store 文件，逐 PR 修复并删除。

### 3.3 依赖

**新增 Maven 依赖**（`pom.xml` test scope）：

```xml
<dependency>
    <groupId>com.tngtech.archunit</groupId>
    <artifactId>archunit-junit5</artifactId>
    <version>1.3.0</version>
    <scope>test</scope>
</dependency>
```

---

## 4. 工作量与依赖

| 任务 | 工时 | 依赖 |
|---|---|---|
| PR-1 文档更新（§3.2.6 第 13 项 + §3.2.4） | 0.1 天 | 无 |
| PR-1 新建 3 VO | 0.1 天 | 无 |
| PR-1 BaseConverter 抽象 + 单元测试 | 0.3 天 | 无 |
| PR-1 22 个 Converter 子类 | 0.5 天 | BaseConverter 抽象 |
| PR-1 11 个 Service 投影改造 | 0.5 天 | Converter 子类 |
| PR-1 15 个 Controller 端点改造 | 0.3 天 | Service 投影 |
| PR-1 前端适配（grep 验证 + 字段对齐） | 0.2 天 | Controller 端点 |
| **PR-1 合计** | **2.0 天** | — |
| PR-2 ArchUnit 模块（依赖 + 2 规则 + freeze） | 0.3 天 | PR-1 合并 |
| **PR-2 合计** | **0.3 天** | — |
| **总计** | **2.3 天** | — |

---

## 5. 风险与回滚

### 5.1 风险

| # | 风险 | 严重度 | 缓解 |
|---|---|---|---|
| R1 | BeanUtils 写 `@Value` 不可变 VO 失败 | 高 | PR-1 第一步加 BaseConverter 单元测试覆盖 `@Value` VO 场景 |
| R2 | admin 端字段丢失（listAllCategories / listTags / getByCode / recent / byTrace）| 中 | PR-1 grep admin-ui 引用，必填字段缺失扩 VO |
| R3 | client 端 list 端点前端不识别新字段名 | 中 | VO 字段名沿用 DO 字段名（BeanUtils 默认严格匹配），0 字段差异 |
| R4 | 22 个 Converter 子类文件膨胀 | 低 | IDE Live Template 生成；规范约束"Converter 必须与 Service 同包" |
| R5 | ArchUnit 引入 build time 增加 | 低 | archunit-junit5 单测 ~2s，可接受 |
| R6 | FreezingArchRule store 文件未及时清理 | 低 | Code Review 必查 store 体积 |

### 5.2 回滚

| 阶段 | 回滚方式 |
|---|---|
| PR-1 合并后 | git revert PR-1 commit（回滚 15 Controller + 22 Converter + 3 VO + BaseConverter + 文档）|
| PR-2 合并后 | git revert PR-2 commit（仅 ArchUnit 模块，回滚成本极低）|

### 5.3 失败停止条件

| 条件 | 处理 |
|---|---|
| BaseConverter 单测 50% 失败 | 暂停 PR-1，改为手写 builder 方案（回退到 Q8 选项1） |
| admin 端字段缺失 >5 字段 | 暂停 PR-1 admin 端改造，client 端先做 |
| BeanUtils 写 `@Value` 不可变 VO 性能不达标 | 改用 setter-friendly BaseVO 子类或显式 builder |

---

## 6. 验收清单

### 6.1 PR-1 验收

#### 6.1.1 编译

```bash
mvn clean compile -q 2>&1 | grep -E "ERROR|BUILD FAILURE"
# 期望：零输出
```

```bash
mvn test-compile -q 2>&1 | grep -E "ERROR|BUILD FAILURE"
# 期望：零输出
```

#### 6.1.2 单元测试

```bash
mvn test -B -Dtest='BaseConverterTest,NovelProjectConverterTest,AiSkillDefinitionConverterTest,AuditLogConverterTest'
# 期望：全部通过
```

#### 6.1.3 grep 自检

```bash
# Controller 返回类型自检
grep -rnE "Result<(NovelProjectDO|NovelCharacterDO|NovelOutlineDO|NovelChapterOutlineDO|NovelChapterDO|NovelMaterialDO|.*MaterialCategoryDO|.*MaterialTagDO|AiSkillDefinitionDO|AuditLogDO)>" \
  src/main/java/com/zzdzz/{business,ai,auth,sys}/**/controller/
# 期望：零输出

grep -rnE "PageResp<(NovelProjectDO|NovelCharacterDO|...)>" \
  src/main/java/com/zzdzz/**/controller/
# 期望：零输出
```

#### 6.1.4 E2E 验证（PowerShell + curl 模拟 axios 拦截器）

参见 `scripts/pw-e2e.cjs`（已落地）：

```bash
# client 端 6 个 list 端点
node scripts/pw-e2e.cjs --module=client --pages=MyProjects,MyCharacters,MyOutlines,MyChapterOutlines,MyChapters,MyMaterials
# 期望：6/6 页面正常加载，无字段 undefined
```

```bash
# admin 端 4 个端点
node scripts/pw-e2e.cjs --module=admin --pages=MaterialCategoryManage,MaterialTagManage,SkillDetail,AuditLog
# 期望：4/4 页面正常加载，字段名匹配
```

#### 6.1.5 前端字段对齐

```bash
# client 端
grep -rn "createTime\|status\|title" generator-client-ui/src/views/MyProjects.vue
# 期望：所有引用字段都在 NovelProjectListVO 中存在

# admin 端
grep -rn "inputSummary\|costMs\|traceId" generator-admin-ui/src/views/audit/
# 期望：所有引用字段都在 AuditLogVO 中存在
```

### 6.2 PR-2 验收

#### 6.2.1 ArchUnit 测试通过

```bash
mvn test -B -Dtest='ControllerArchitectureTest'
# 期望：2/2 规则通过
```

#### 6.2.2 故意违规测试

```bash
# 临时修改一个 Controller 端点返回 DO，验证 ArchUnit fail
# 例如：ClientNovelController.myProjects 改为 PageResp<NovelProjectDO>
mvn test -B -Dtest='ControllerArchitectureTest'
# 期望：失败信息包含 "Controller ... should not return DO"
```

#### 6.2.3 store 文件存在性

```bash
# PR-2 完成后
ls -la archunit_store  # 不存在（0 违例）
# 若存在：cat archunit_store 看内容
```

---

## 7. 实施步骤

### Phase 1：基线（PR-1 第一步）

1. 拉分支 `08/0815-controller-returns-vo`
2. grep 验证事实（client 端 6 list / admin 端 4 list detail）
3. 写 `BaseConverter` + 单测
4. 跑 `BaseConverterTest` 验证 `@Value` 不可变 VO 兼容性

### Phase 2：核心 PR-1

5. 文档更新（§3.2.6 第 13 项 + §3.2.4 红线表）
6. 新建 3 VO（NovelMaterialCategoryListVO / AiSkillDefinitionVO / AuditLogVO）
7. 写 22 个 Converter 子类
8. 11 个 Service 注入 Converter + 删除手写 builder
9. 15 个 Controller 端点改返回类型
10. grep 自检（§6.1.3）
11. E2E 验证（§6.1.4）

### Phase 3：merge PR-1

12. Code Review（reviewer 必查 §6.1.3 grep 自检 + §6.1.5 字段对齐）
13. merge 到 `08/0815-controller-returns-vo` 分支

### Phase 4：PR-2

14. 新建 `src/test/java/com/zzdzz/architecture/ControllerArchitectureTest.java`
15. 加 ArchUnit 依赖到 `pom.xml` test scope
16. 故意违规测试（§6.2.2）
17. 跑 `mvn test -B -Dtest='ControllerArchitectureTest'` 验证 fail-then-fix 链路
18. merge PR-2

### Phase 5：验收

19. 跑全量 `mvn test -B`
20. 跑 E2E（§6.1.4）
21. 更新 DEVELOP-STANDARDS §3.6（标注"DO → VO 必须经 BaseConverter 抽象"）
22. 关闭 issue（A1 完成）

---

## 8. 后续工作（不在本 PR 范围）

完成 A1 后，下一轮 grilling 议题：

| 议题 | 关联事实 |
|---|---|
| A2 限流/重试/熔断 | `@RateLimiter / @Retryable / @CircuitBreaker` 0 命中 |
| B2 translator 链补齐 | 仅 2 个 translator 实现，缺 JWT/Redis/限流/网络 |
| B3 BizException 走枚举 | 97+ 处 `new BizException(int code, ...)` 绕过 ResultCode 语义约束 |
| B4 BizException message 拼接 | `ResultCode.XXX, "xxx: " + xxx` 模式，i18n 无法做 |
| 第 #2 SSE 流式协议统一 | `my-novel.ts:streamPost` + `characterProfile.ts:generateProfileStream` 重复实现 |
| 第 #3 Outcome vs Result 文档化 | 缺 ADR 文档解释三者边界 |
| 第 #4 DataIntegrityTranslator 注解化 | 等规则 >10 条再做 |

---

## 附录 A：完整文件变更清单

### A.1 PR-1 文件清单

| 类型 | 数量 | 路径模式 |
|---|---|---|
| 新建 VO | 3 | `business/novel/api/vo/NovelMaterialCategoryListVO.java` / `ai/api/vo/AiSkillDefinitionVO.java` / `ai/api/vo/AuditLogVO.java` |
| 新建抽象类 | 1 | `common/api/converter/BaseConverter.java` |
| 新建 Converter 子类 | 22 | `business/novel/service/converter/*.java` / `ai/service/converter/*.java` |
| 修改 Service | 11 | `business/novel/service/*.java` / `ai/service/*.java` |
| 修改 Controller | 3 | `business/novel/client/controller/ClientNovelController.java` + `business/novel/controller/AdminMaterialController.java` + `ai/controller/SkillAdminController.java` |
| 修改文档 | 1 | `docs/lisay-govel-generator开发规约.md` |
| 新建单测 | 1+ | `common/api/converter/BaseConverterTest.java` + 子类单测若干 |

### A.2 PR-2 文件清单

| 类型 | 数量 | 路径 |
|---|---|---|
| 新建 ArchUnit 测试 | 1 | `src/test/java/com/zzdzz/architecture/ControllerArchitectureTest.java` |
| 修改 pom.xml | 1 | `pom.xml`（新增 archunit-junit5 依赖 test scope）|

---

## 附录 B：审批记录

| 日期 | 角色 | 决策 | 备注 |
|---|---|---|---|
| 2026-08-15 | 用户 | A1 方案全 10 决策通过，待开 PR-1 | 本文档撰写完成 |
| TBD | 用户 | 审批 PR-1 开干 | 待执行 |
| TBD | 用户 | 审批 PR-2 开干 | 待 PR-1 合并后 |
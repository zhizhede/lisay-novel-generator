# ArchUnit Maven mirror 下载问题（独立 issue）

> **状态**：待办（2026-08-16 归档）
> **关联主线**：A1（Controller 返回类型 VO 化）+ 深修复 1/2 + Phase 4 ArchUnit 模块
> **归属阶段**：P4（基础设施问题）
> **优先级**：P2

---

## 1. 背景

Phase 4 ArchUnit 模块计划在 PR-2 引入 `archunit-junit5` 依赖以提供机器级架构红线测试（§3.2.4 / §3.2.6 第 13 项硬约束）。

**实际状态**：
- ✅ `pom.xml` 已添加 `archunit-junit5:1.3.0` 依赖（注释待清理）
- ✅ `src/test/java/com/zzdzz/architecture/ControllerArchitectureTest.java` 已创建（3 条规则）
- ❌ Maven mirror（`aliyun.com/nexus`）未成功下载 ArchUnit jar 到本地 `~/.m2/repository`
- ❌ `mvn test-compile` 报错"找不到 com.tngtech.archunit.base"

---

## 2. 失败诊断

### 2.1 现象

```
[INFO] --- maven-compiler-plugin:3.13.0:testCompile (default-testCompile)
[ERROR] ControllerArchitectureTest.java:[3,33] 找不到 com.tngtech.archunit.base
[ERROR] ControllerArchitectureTest.java:[18,40] 找不到 ArchRuleDefinition
[INFO] 4 errors
```

### 2.2 根因

```
~/.m2/repository/com/tngtech/  ← 目录 NOT EXIST
```

Maven 全局 mirror（`maven.aliyun.com/nexus`）未成功下载 `archunit-junit5-1.3.0.pom` 与 `.jar` 及其传递依赖（`archunit-junit5-api / archunit-junit5-engine / archunit-1.3.0`）。

可能原因：
- mirror 配置不包含 `com.tngtech` 仓库（tngtech 在 Maven Central，aliyun nexus 应有代理）
- 网络速率慢（之前显示"Downloaded at 2.7 kB/s"—— 极慢）
- mirror 配置策略过滤了某些包

### 2.3 dependency:tree 显示已解析但实际未下载

```
[INFO] +- com.tngtech.archunit:archunit-junit5:jar:1.3.0:test
```

但 `~/.m2/repository/com/tngtech/` 目录**不存在**——说明 Maven **只解析了依赖关系**，未真正下载 jar。

---

## 3. 已落地但暂未启用的代码

### 3.1 pom.xml 依赖（已添加，待镜像修复后清理注释）

```xml
<!-- ArchUnit 架构红线测试（A1 配套 PR-2）：
     当前 maven mirror 网络问题导致 archunit-junit5 jar 下载失败，
     留 TODO 待镜像修复后启用，详见 docs/issues/2026-08-16-archunit-mirror-issue.md -->
```

注：当前 pom 已回滚，**移除 archunit-junit5 依赖**，待镜像修复后重新引入。

### 3.2 ControllerArchitectureTest.java（已创建）

文件已落地 `src/test/java/com/zzdzz/architecture/ControllerArchitectureTest.java`，含 3 条规则：

1. **controllers_should_not_return_domain_entities** - Controller 方法返回类型（含嵌套泛型）禁止含 `*.persistence.entity.*DO`
2. **controllers_should_not_directly_use_mappers** - Controller 不能直接依赖 `..persistence.mapper..`
3. **controllers_should_not_directly_use_converters** - Controller 不能直接依赖 `..service.converter..`

---

## 4. 修复路径

### 路径 A：修复 mirror（推荐）

**操作**：在 `~/.m2/settings.xml` 加 mirror 显式包含 `com.tngtech.*`：

```xml
<mirror>
  <id>aliyun-maven</id>
  <name>Aliyun Maven Mirror</name>
  <url>https://maven.aliyun.com/nexus/content/groups/public/</url>
  <mirrorOf>*</mirrorOf>
</mirror>
```

**验证**：
```bash
mvn dependency:resolve -B -X | grep -i "tngtech\|archunit"
```

### 路径 B：换 mirror

试用其他 mirror（如 `tencent.com/nexus/maven-public/` 或直接 `repo.maven.apache.org/maven2/`）。

### 路径 C：手动下载 jar

```bash
mkdir -p ~/.m2/repository/com/tngtech/archunit/archunit/1.3.0
curl -o ~/.m2/repository/com/tngtech/archunit/archunit/1.3.0/archunit-1.3.0.jar \
  https://repo1.maven.org/maven2/com/tngtech/archunit/archunit/1.3.0/archunit-1.3.0.jar
```

对每个 jar 重复此操作（archunit-junit5 / archunit-junit5-api / archunit-junit5-engine / archunit-junit5-engine-api）。

### 路径 D：放弃 ArchUnit，用自实现

使用现有依赖（Mockito / Spring Boot Test / Reflections 库）实现简单版架构测试：

```java
public class ControllerArchitectureSmokeTest {
    @Test
    void controllersShouldNotReturnDO() {
        Reflections reflections = new Reflections("com.zzdzz");
        Set<Class<?>> controllers = reflections.getTypesAnnotatedWith(RestController.class);
        for (Class<?> controller : controllers) {
            for (Method method : controller.getDeclaredMethods()) {
                if (method.isAnnotationPresent(GetMapping.class) || ...) {
                    Class<?> returnType = method.getReturnType();
                    if (returnType.getName().contains(".persistence.entity.") && returnType.getName().endsWith("DO")) {
                        fail("Method " + method.getName() + " returns DO: " + returnType.getName());
                    }
                }
            }
        }
    }
}
```

**优点**：不依赖 ArchUnit
**缺点**：需要引入 `org.reflections:reflections`（也是第三方依赖，可能同样 mirror 问题）

---

## 5. 决策点（建议与本次 issue 一并讨论）

### 决策 1：archunit-junit5 是否必选？

如果项目长期 mirror 网络有问题，可考虑：
- 路径 D（自实现）替代 ArchUnit
- 接受无 ArchUnit，依赖 PR review + grep 自检（plan §6.1.3 已列出 grep 脚本）

### 决策 2：是否升级 mirror 仓库？

Aliyun nexus 对 `com.tngtech.*` 包应支持，但实际未下载 —— 可考虑：
- 显式声明 mirror 强制覆盖中央仓库
- 临时使用直连 repo1.maven.org

---

## 6. 修复后的验收

```
mvn test -B -Dtest='ControllerArchitectureTest' → 3/3 通过
mvn test -B → 0 failures / 0 errors（500 测试，其中 21 预存失败已在 issue 2026-08-16-p3-now-test-debt.md 中归档）
```

---

## 7. 关联 issue / 文档

- **A1 主线**：`docs/plans/p4/2026-08-15-controller-returns-vo-plan.md`
- **预存测试债**：`docs/issues/2026-08-16-p3-now-test-debt.md`
- **§3.2.4 红线**：`docs/lisay-govel-generator开发规约.md` §3.2.4
- **§3.2.6 第 13 项**：`docs/lisay-govel-generator开发规约.md` §3.2.6

---

## 8. 归档信息

| 日期 | 角色 | 决策 |
|---|---|---|
| 2026-08-16 | 用户 | Phase 4 ArchUnit 因 maven mirror 下载失败归档为独立 issue，保留代码待镜像修复后启用 |
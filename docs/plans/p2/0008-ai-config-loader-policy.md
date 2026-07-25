# ADR-0008: AI 配置 Loader 完整机制（含加密 + 降级 fallback）

- **状态**：已通过
- **决策日期**：2026-07-24
- **决议人**：用户 + 助手（grilling 第 2 + 4 + 6 轮）
- **影响范围**：P2 全部 AI 配置加载逻辑

---

## 0. 摘要

本 ADR 统一承载 P2 Loader 机制的三大决策：

1. **第 1 章节：Loader 数据源策略**（DB 唯一源 + yml 兜底）
2. **第 2 章节：配置加密方案**（应用层 AES-GCM + 开关模式 + 默认关闭）
3. **第 3 章节：降级 fallback 策略**（告警不回退 + WARN 日志）

**合并理由**：Loader 是底层基础机制，加密与 fallback 属于该机制的业务扩展，作为 Loader 加载路径的子决策统一记录，避免 3 份 ADR 重复维护同一机制。

---

# 第 1 章节：Loader 数据源策略

## 1.1 背景

P1 阶段（`ModelRouter.init()` L44-70）直接吃 `AiYamlProperties`（yml 配置）。决策存档 ID:37122814 明确："P2 把模型配置搬到 DB"。

P2 需要决定：

- **DB 与 yml 谁是真值（single source of truth）？**
- **DB 不可用时如何降级？**

## 1.2 候选方案

| 策略 | yml 角色 | DB 角色 | 切换方式 |
|---|---|---|---|
| **① DB 唯一源 + yml 兜底** | 仅在 `ai.provider.source=yml` 时生效（DB 不可用兜底） | 唯一真值；Admin CRUD 改这里 | yml → DB 一次性 import 工具 |
| **② yml+DB 双源并存** | 与 DB 同时存在 | 与 DB 同时存在 | DB 优先（DB 无记录时 fallback yml） |
| **③ yml→DB 渐进迁移** | 阶段 1：全部读 yml；阶段 2：读 DB，yml 仅 default；阶段 3：下线 yml | 阶段 1：DB 仅占位；阶段 2：DB 装配；阶段 3：DB 唯一 | 分阶段切换 |

## 1.3 决策

**选定策略 ①（DB 唯一源 + yml 兜底）**。

理由：

1. **决策存档 ID:37122814 原话**："DB 不可用时回退 yml 防雪崩"——这是策略 ① 的语言，不是 ②。
2. **避免 ② 的歧义问题**：双源并存必然带来"哪个是真值"问题（reload 时以谁为准？写 DB 后 yml 还在，加载器读哪个？）。
3. **数据源 + 加密是两个开关，正交**：`ai.provider.source` + `ai.provider.encrypt.enabled` + `ai.provider.fallback.enabled` 三个开关独立配置。
4. **策略 ③ 的代价**：3 阶段切换意味着 2 次 P2 重构，工时 ≈6 天远超决策存档估的 ≈2 天。

## 1.4 实现骨架

```
启动期（ProviderConfigLoader.@PostConstruct）：
  1. 读 ai.provider.source 配置：
     - "db"  → 走 DB 路径
     - "yml" → 走 yml 路径（与 P1 等价）
  2. 装配失败时：
     - source=db 且 fallback.enabled=true → 降级到 yml 路径 + WARN 日志
     - source=db 且 fallback.enabled=false → 抛 AI_CONFIG_DB_UNAVAILABLE
     - source=yml → 抛 AI_CONFIG_SOURCE_INVALID（yml 路径不应失败）

运行期：
  1. Admin CRUD 端点改动 DB（单条 reload / 全量 reload）
  2. 不重启热生效
  3. yml 镜像：手动维护（不需要 sync-mirror 端点）
```

## 1.5 配置层

```yaml
ai:
  provider:
    source: db                       # db | yml；默认 db
    fallback:
      enabled: true                  # 新增：DB 不可达时是否回退 yml
    encrypt:
      enabled: false                 # 默认关闭（章节 2）
      master-key: ${AI_ENCRYPTION_MASTER_KEY:}
      key-version: 1
```

## 1.6 错误码

```java
AI_CONFIG_DB_UNAVAILABLE(4116, "AI 配置 DB 不可用"),
AI_CONFIG_DB_FALLBACK_YML(4117, "DB 不可用，降级到 yml"),          // WARN 日志
AI_CONFIG_FALLBACK_DISABLED(4118, "DB 不可用且 fallback 未开启"),
AI_CONFIG_SOURCE_INVALID(4119, "ai.provider.source 值非法"),
```

---

# 第 2 章节：配置加密方案

## 2.1 背景

P2 把 apiKey 从 yml（明文）搬到 DB。决策存档 ID:37122814 强调：

> api-key 是敏感凭证，DB 化需要加密设计（KMS/Vault/pgcrypto）—— 这是 P2 工作量级而非 P1。

P2 必须决定加密方案 + 开关模式。

## 2.2 候选方案

| 方案 | key 存储 | 加密时机 | 优点 | 缺点 |
|---|---|---|---|---|
| **① 应用层 AES-256-GCM** | master key 来自 env / KMS / Vault | 写 DB 前加密，读取时解密 | 实现简单；轮转简单；不依赖外部服务 | master key 泄漏即完蛋 |
| **② HashiCorp Vault Transit** | Vault 自托管集群 | Vault 引擎统一加密 | 多云友好；审计链完整 | 需运维 Vault HA |
| **③ 云厂商 KMS** | HSM | 应用通过 SDK 调用 KMS | key 永不离开 HSM；FIPS 合规 | 强云厂商绑定；KMS 调用延迟 |
| **④ PostgreSQL pgcrypto** | passphrase 在应用 env | 数据库侧透明加密 | DB dump 不可读 | passphrase 仍在应用层管；轮转难 |

## 2.3 决策

**选定方案 ①.5（应用层 AES-256-GCM + 开关模式 + 默认关闭）**。

理由：

1. **匹配项目定位**（README L382 "仅供学习演示"）——Vault/KMS 集群是过度工程化。
2. **借鉴现有密码开关**（`password.encrypt.enabled` + `PasswordUtil.isEncryptEnabled()` + `PublicKeyController.getEncryptStatus()` 三件套）——降低认知负担。
3. **解耦密钥管理基础设施**——master key 怎么来（env / KMS / Vault Agent / K8s Secret）由部署环境决定，P2 只规定"启动期一次性注入 32 字节 master key"。
4. **运营热修改诉求**——DB 化核心诉求是"运营 INSERT/UPDATE 即生效"，应用层加密天然契合。
5. **轮转策略清晰**——master key 轮转时只需"老 key 解密 + 新 key 重加密"两步。

## 2.4 借鉴现有密码开关的设计

现有架构：
- 配置层：`password.encrypt.enabled`（yml）
- 判断层：`PasswordUtil.isEncryptEnabled()`
- 两模式并存：明文 vs RSA+BCrypt
- 状态查询：`PublicKeyController.getEncryptStatus()`

P2 沿用同样模式：
- 配置层：`ai.provider.encrypt.enabled`（yml，默认 false）
- 判断层：`ApiKeyEncryptor.isEnabled()`
- 两模式并存：`PlaintextApiKeyEncryptor` vs `AesGcmApiKeyEncryptor`
- 状态查询：`AiAdminController.getEncryptStatus()`

## 2.5 加密实现骨架

```java
public interface ApiKeyEncryptor {
    boolean isEnabled();
    EncryptedApiKey encrypt(String plain, String aad);  // 写
    String decrypt(EncryptedApiKey stored, String aad); // 读
}

public record EncryptedApiKey(byte[] ciphertext, byte[] iv, int version) {}

@Component @ConditionalOnProperty(name = "ai.provider.encrypt.enabled", havingValue = "false")
public class PlaintextApiKeyEncryptor implements ApiKeyEncryptor {
    // 关闭时不做加密，ciphertext = plain.getBytes(StandardCharsets.UTF_8)，version = 0
}

@Component @ConditionalOnProperty(name = "ai.provider.encrypt.enabled", havingValue = "true")
public class AesGcmApiKeyEncryptor implements ApiKeyEncryptor {
    // AES-256-GCM；key 来自 env AI_ENCRYPTION_MASTER_KEY；version = 1
}
```

## 2.6 DB 列设计（关闭/开启都兼容）

```sql
encrypted_api_key BYTEA    -- 关闭时存明文字节，开启时存密文
iv               BYTEA    -- 关闭时存 NULL，开启时存 12 字节随机
key_version      INT NOT NULL DEFAULT 0  -- 0=明文/未迁移；1+=加密版本
aad              VARCHAR(64) NOT NULL DEFAULT ''  -- 始终存 provider.code，防错位
```

## 2.7 master key 注入

- 默认路径：env `AI_ENCRYPTION_MASTER_KEY`（base64 编码的 32 字节随机数）
- 注入点：`@Value("${ai.provider.encrypt.master-key:}")` + 启动期校验
- 缺失处理：env 缺失且 `encrypt.enabled=true` → 启动失败 `AI_CONFIG_MASTER_KEY_MISSING`（新增错误码 4121）

## 2.8 轮转流程

1. 生成 `MASTER_KEY_V2`，注入 env
2. 跑迁移工具：所有 v1 → v2（用 v1 解密，v2 加密）
3. 改 yml `key-version: 2`
4. 重启服务
5. 下线 v1（保留期 30 天）

读取路由：

```java
if (version == 0) return new String(stored);  // 老明文记录，透明升级
if (version == 1) return aesGcmDecrypt(stored, iv, MASTER_KEY_V1, aad);
if (version == 2) return aesGcmDecrypt(stored, iv, MASTER_KEY_V2, aad);
```

## 2.9 错误码（新增）

```java
AI_CONFIG_KEY_DECRYPT_FAILED(4120, "apiKey 解密失败"),
AI_CONFIG_MASTER_KEY_MISSING(4121, "master key 缺失且 encrypt.enabled=true"),
```

---

# 第 3 章节：降级 fallback 策略

## 3.1 背景

Loader 章节 1 已选策略 ①（DB 唯一源 + yml 兜底）。但**怎么回退**有 3 种语义差异。

决策存档 ID:37122814 原话："DB 不可用时回退 yml 防雪崩"。

## 3.2 候选策略

| 策略 | DB 不可达时行为 | 业务可用 | 运维感知 |
|---|---|---|---|
| **① fail-fast** | 抛错 → 应用启动失败 | ❌ AI 模块全废 | ✅ 立即告警 |
| **② 静默回退 yml** | 自动切到 yml → INFO 日志 | ✅ | ❌ DB 恢复后不知还在 yml 模式 |
| **③ 告警但不中断 + yml 兜底** | ERROR 日志 + 告警 + 切到 yml + 启动成功 | ✅ | ✅ 多通道感知 |
| **④ 开关 + 默认 ③** | `ai.provider.fallback.enabled=true` 走 ③；`=false` 走 ① | 灵活 | 灵活 |

## 3.3 决策

**选定策略 ④（开关 + 默认 ③）**。

理由：

1. **决策存档原话"防雪崩"明确否定 ①**——fail-fast 会让 DB 抖动直接导致 AI 模块全废。
2. **P0/P1 报告反复强调"可观测"**——策略 ②（静默回退）违反了 P1.12 验收测试里"启动期失败降级"原则。
3. **策略 ③ 是生产级标准做法**（circuit breaker 思想）。
4. **加开关 ④ 让开发严格模式可用**：本地开发或 PoC 阶段设 `fallback.enabled=false`，DB 不可达立即失败（避免"静默错误"），与决策存档"PoC 不含加密可推到分支"的风格一致。
5. **决策存档 ID:37122814 隐含 ③**——"DB 不可用时回退 yml 防雪崩" 既不是 fail-fast（违反防雪崩），也不是纯静默（违背可观测）。

## 3.4 配置层

```yaml
ai:
  provider:
    source: db                       # 章节 1
    fallback:
      enabled: true                  # 章节 3；默认告警回退
    encrypt:
      enabled: false                 # 章节 2；默认关闭
      master-key: ${AI_ENCRYPTION_MASTER_KEY:}
      key-version: 1
```

3 个开关正交。

## 3.5 日志策略

- `AI_CONFIG_DB_FALLBACK_YML`：**WARN 级别**（统一打 WARN）
- 配套告警：可对接未来 `AlertService`（P3+），P2 仅打日志

## 3.6 运行期策略（DB 故障/恢复期间的 reload 行为）

| 阶段 | 行为 |
|---|---|
| 启动 | DB OK → 走 DB；DB 失败 + fallback=true → 走 yml + WARN；DB 失败 + fallback=false → 启动失败 |
| 运行中 Admin 触发 reload | DB OK → 走 DB；DB 失败 + fallback=true → 保留旧缓存（不切换）+ ERROR 日志；DB 失败 + fallback=false → 抛错给 Admin |
| DB 恢复后 | **不自动切回 DB**——必须 Admin 手动触发 reload（避免"漂移配置"，决策存档反复强调"DB 不可用时回退"是单向降级） |

## 3.7 与 P1 的兼容性

- **P1.8 SkillRegistryInitializer 已有"启动期失败降级"模式**（L36-44），P2 Loader 沿用同模式（`@PostConstruct` + try-catch + log.error + 继续启动）

## 3.8 错误码

参见章节 1.6。

---

# 总结：3 章节配置层合集

```yaml
ai:
  provider:
    source: db                                          # 章节 1：db | yml
    fallback:
      enabled: true                                     # 章节 3：true | false
    encrypt:
      enabled: false                                    # 章节 2：true | false
      master-key: ${AI_ENCRYPTION_MASTER_KEY:}
      key-version: 1
  models:
    default-model: MiniMax-Text-01
    list: [ ... ]
  providers:
    list: [ ... ]                                       # yml 兜底镜像
```

3 个开关正交，覆盖 8 种组合（实际只用到 2-3 种合理组合）。

---

# 关联 ADR / 文档

- **决策存档**：`ID:37122814`（2026-07-23）
- **被引用方**：
  - ADR-0004（P2 范围边界）
  - ADR-0006（不可变 VO 风格）
  - ADR-0009（Admin 鉴权）
- **上游文档**：
  - P0/P1 校验报告（`2026-07-23-p0-audit-report.md` / `2026-07-23-p1-audit-report.md`）
  - 现有密码开关（`PasswordUtil.java:46-48` + `PublicKeyController.java:26-28`）
- **下游文档**：`2026-07-24-p2-ai-config-dbization.md`（P2 主计划）
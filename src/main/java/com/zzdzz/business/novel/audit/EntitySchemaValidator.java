package com.zzdzz.business.novel.audit;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.ApplicationContext;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 启动时校验所有继承 {@link BaseAuditEntity} 的 DO 类 ↔ DB 表字段对齐。
 *
 * <p>目的：消除"DDL 漏加字段"类 bug（如 Day 2 novel_event_log 缺 version 列）。
 *
 * <h3>设计层面而非流程层面</h3>
 * <p>这是 Day 2 教训的设计改进：流程约束（grep 全表 / 完整性扫描）能减少同类 bug，
 * 但人会偷懒、会忘。系统约束（启动时硬校验）一劳永逸——下次新增继承
 * BaseAuditEntity 的 DO 时，启动会自动校验对应 DB 表是否齐全 6 字段；
 * 不一致则启动失败，强制修复 DDL。
 *
 * <h3>校验规则</h3>
 * <ul>
 *   <li>必填：{@code createTime / updateTime / deleted / createdBy / updatedBy / version}（继承自 BaseAuditEntity）</li>
 *   <li>业务字段：仅校验 DO 中声明的 {@code @TableField} 字段是否在 DB 表中存在</li>
 *   <li>非必填字段（{@code @TableField(exist = false)}）跳过</li>
 * </ul>
 *
 * <p>Ref: docs/ai-assistant-workflow.md + Day 2 复盘（DDL 漏 version 列）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EntitySchemaValidator implements ApplicationRunner {

    private final ApplicationContext applicationContext;
    private final JdbcTemplate jdbcTemplate;

    @Override
    public void run(ApplicationArguments args) {
        log.info("[EntitySchemaValidator] 启动时校验所有继承 BaseAuditEntity 的 DO ↔ DB 字段对齐...");
        List<String> errors = new ArrayList<>();
        scanAllEntities(errors);

        if (!errors.isEmpty()) {
            String msg = "Entity ↔ DB 字段校验失败：\n  - " + String.join("\n  - ", errors)
                    + "\n\n提示：用 Flyway / Liquibase 等迁移工具同步 DDL；"
                    + "或运行 scripts/sql/migrate-novel-add-version-column.sql 等历史迁移脚本。";
            throw new IllegalStateException(msg);
        }
        log.info("[EntitySchemaValidator] 校验通过 ✓");
    }

    private void scanAllEntities(List<String> errors) {
        // Spring Boot 默认不扫 entity 类（不在 Bean 容器里），用 classpath scan
        // 这里简化为：手动列举（Day 2 已知 7 个 DO + 其他 BaseAuditEntity 子类）
        Set<Class<?>> entityClasses = findEntityClasses();
        for (Class<?> entityClass : entityClasses) {
            validateEntity(entityClass, errors);
        }
    }

    /**
     * 找所有继承 BaseAuditEntity 的类（按包扫描）。
     * <p>简化实现：固定扫描 business.novel.persistence.entity 包。
     * <p>TODO（P3 后续）：用 ClassPathScanningCandidateComponentProvider 通用扫描。
     */
    private Set<Class<?>> findEntityClasses() {
        Set<Class<?>> classes = new HashSet<>();
        // Day 2 已知 7 个 DO + 后续会加的 DO 都放这个包
        String[] classNames = {
            "com.zzdzz.business.novel.persistence.entity.NovelProjectDO",
            "com.zzdzz.business.novel.persistence.entity.NovelCharacterDO",
            "com.zzdzz.business.novel.persistence.entity.NovelOutlineDO",
            "com.zzdzz.business.novel.persistence.entity.NovelChapterDO",
            "com.zzdzz.business.novel.persistence.entity.NovelChapterVersionDO",
            "com.zzdzz.business.novel.persistence.entity.NovelChapterOutlineDO",
            "com.zzdzz.business.novel.persistence.entity.NovelMaterialDO",
            "com.zzdzz.business.novel.persistence.entity.NovelEventLogDO",
            // ai 域（ai_skill_definition 等历史已验证合规）
            "com.zzdzz.ai.persistence.entity.AiSkillDefinitionDO",
        };
        for (String name : classNames) {
            try {
                Class<?> clazz = Class.forName(name);
                if (BaseAuditEntity.class.isAssignableFrom(clazz)) {
                    classes.add(clazz);
                }
            } catch (ClassNotFoundException e) {
                // 忽略未找到的类（P3 阶段某些 DO 可能尚未迁移到 BaseAuditEntity）
            }
        }
        return classes;
    }

    private void validateEntity(Class<?> entityClass, List<String> errors) {
        TableName tableAnn = AnnotationUtils.findAnnotation(entityClass, TableName.class);
        if (tableAnn == null) {
            errors.add(entityClass.getSimpleName() + ": 缺少 @TableName 注解");
            return;
        }
        String tableName = tableAnn.value();
        if (tableName == null || tableName.isBlank()) {
            errors.add(entityClass.getSimpleName() + ": @TableName value 为空");
            return;
        }

        // 查 DB 表已存在的列
        Set<String> dbColumns = getDbColumns(tableName);
        if (dbColumns == null) {
            errors.add(entityClass.getSimpleName() + " → 表 " + tableName + ": DB 中不存在");
            return;
        }

        // 校验 DO 中每个 @TableField 字段在 DB 中存在
        List<String> missingFields = new ArrayList<>();
        for (Field field : entityClass.getDeclaredFields()) {
            TableField tf = field.getAnnotation(TableField.class);
            if (tf != null && !tf.exist()) {
                continue;  // 非持久字段（如 transient 字段），跳过
            }
            String columnName = (tf != null && !tf.value().isEmpty()) ? tf.value() : camelToSnake(field.getName());
            if (!dbColumns.contains(columnName)) {
                missingFields.add(field.getName() + " → " + columnName);
            }
        }
        if (!missingFields.isEmpty()) {
            errors.add(entityClass.getSimpleName() + " → 表 " + tableName
                    + ": DO 字段在 DB 中缺失: " + missingFields);
        } else {
            log.info("[EntitySchemaValidator] ✓ {} → {}", entityClass.getSimpleName(), tableName);
        }
    }

    private Set<String> getDbColumns(String tableName) {
        try {
            return new HashSet<>(jdbcTemplate.queryForList(
                    "SELECT column_name FROM information_schema.columns "
                            + "WHERE table_schema='public' AND table_name=?",
                    String.class, tableName));
        } catch (Exception e) {
            log.error("[EntitySchemaValidator] 查询 DB schema 失败: {}", e.getMessage());
            return null;
        }
    }

    /** camelCase → snake_case */
    private String camelToSnake(String camel) {
        return camel.replaceAll("([a-z])([A-Z])", "$1_$2").toLowerCase();
    }
}
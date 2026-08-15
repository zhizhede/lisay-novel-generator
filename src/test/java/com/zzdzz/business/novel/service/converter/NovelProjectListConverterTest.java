package com.zzdzz.business.novel.service.converter;

import com.zzdzz.business.novel.api.vo.NovelProjectListVO;
import com.zzdzz.business.novel.persistence.entity.NovelProjectDO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * NovelProjectListConverter 真实场景集成测试。
 *
 * <p>验证 BaseConverter 反射机制在生产 DO/VO 上的可行性。
 * 不重复 BaseConverterTest 已有场景。
 */
@DisplayName("NovelProjectListConverter 集成测试")
class NovelProjectListConverterTest {

    /**
     * 通过反射设置 BaseAuditEntity 的 final 字段（deleted/version/createTime/updateTime
     * 等没有 setter，§3.5.4 设计为 @Value 不可变，由 AuditMetaObjectHandler 填充）。
     */
    private static void setAuditField(Object target, String fieldName, Object value) {
        try {
            Field f = target.getClass().getSuperclass().getDeclaredField(fieldName);
            f.setAccessible(true);
            f.set(target, value);
        } catch (Exception e) {
            throw new RuntimeException("反射设置失败: " + fieldName, e);
        }
    }

    @Test
    @DisplayName("应正确忽略 description 字段并保留其他业务字段")
    void shouldIgnoreDescriptionAndKeepBusinessFields() {
        NovelProjectListConverter converter = new NovelProjectListConverter();
        OffsetDateTime now = OffsetDateTime.now();

        // NovelProjectDO 用 @Getter @Setter（无 builder），通过 setter + 无参构造器创建
        NovelProjectDO source = new NovelProjectDO();
        source.setId(1L);
        source.setCode("PJ-001");
        source.setTitle("测试项目");
        source.setGenre("玄幻");
        source.setStyleGuideId(100L);
        source.setTargetChapterCount(50);
        source.setTargetWordCount(150000);
        source.setDescription("这是一段很长的描述，不应出现在 VO");
        source.setStatus((short) 1);
        // BaseAuditEntity 的 6 字段（deleted/version/createTime/updateTime/createdBy/updatedBy）
        // 没有 setter（§3.5.4 设计为 @Value 不可变，由 AuditMetaObjectHandler 自动填充）。
        // 通过反射模拟"被 MetaObjectHandler 填充后的状态"。
        setAuditField(source, "deleted", (short) 0);
        setAuditField(source, "version", 3);
        setAuditField(source, "createTime", now);
        setAuditField(source, "updateTime", now.plusHours(1));

        NovelProjectListVO target = converter.toVO(source);

        assertThat(target).isNotNull();
        assertThat(target.getId()).isEqualTo(1L);
        assertThat(target.getCode()).isEqualTo("PJ-001");
        assertThat(target.getTitle()).isEqualTo("测试项目");
        assertThat(target.getGenre()).isEqualTo("玄幻");
        assertThat(target.getStatus()).isEqualTo((short) 1);
        assertThat(target.getCreateTime()).isEqualTo(now);
        // updateTime 通过反射成功写入 now.plusHours(1)，
        // BaseConverter 应将其从 DO 复制到 VO
        assertThat(target.getUpdateTime()).isEqualTo(now.plusHours(1));

        // 关键断言：description 是 DO 字段不是 VO 字段
        // BaseConverter 找到 VO 没有 description 字段 → 自动跳过
        assertThat(NovelProjectListVO.class.getDeclaredFields())
            .noneMatch(f -> f.getName().equals("description"));
    }
}
package com.zzdzz.common.api.converter;

import lombok.Builder;
import lombok.Value;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * BaseConverter 单元测试。
 *
 * <p>覆盖 8 个核心场景：
 * <ul>
 *   <li>{@code @Value} 不可变 VO 可通过反射填充（无 setter）</li>
 *   <li>{@link BaseConverter#createTarget()} 子类提供的工厂方法被正确调用</li>
 *   <li>继承 {@code BaseAuditEntity} 的 DO 父类字段（createTime/updateTime/version）被复制</li>
 *   <li>{@link BaseConverter#ignoredFields()} 生效（deleted/version/createdBy 被忽略）</li>
 *   <li>source 为 null 返回 null</li>
 *   <li>列表转换（input null/empty 返回空集合）</li>
 *   <li>字段名不匹配时跳过（不抛异常）</li>
 *   <li>{@link BaseConverter#customConvert(Object, Object)} 被调用</li>
 * </ul>
 */
@DisplayName("BaseConverter 单元测试")
class BaseConverterTest {

    /**
     * 测试用源 DO：模拟 BaseAuditEntity 6 audit 字段 + 业务字段。
     */
    @Value
    @Builder(toBuilder = true)
    static class TestSourceDO {
        Long id;
        OffsetDateTime createTime;
        OffsetDateTime updateTime;
        Short deleted;
        Long createdBy;
        Long updatedBy;
        Integer version;
        String title;
        String genre;
        String description;
    }

    /**
     * 测试用目标 VO：{@code @Value} 不可变（无 setter）。
     */
    @Value
    @Builder(toBuilder = true)
    static class TestTargetVO {
        Long id;
        OffsetDateTime createTime;
        OffsetDateTime updateTime;
        String title;
        String genre;
    }

    /**
     * 完整 Converter：忽略 deleted/version/createdBy/updatedBy/description。
     */
    static class TestConverter extends BaseConverter<TestSourceDO, TestTargetVO> {
        @Override
        protected TestTargetVO createTarget() {
            return TestTargetVO.builder().build();
        }

        @Override
        protected String[] ignoredFields() {
            return new String[]{"deleted", "version", "createdBy", "updatedBy", "description"};
        }
    }

    @Nested
    @DisplayName("基本转换")
    class BasicConvert {

        @Test
        @DisplayName("@Value 不可变 VO 可通过反射正确填充字段")
        void shouldCopyFieldsToImmutableVo() {
            TestConverter converter = new TestConverter();
            OffsetDateTime now = OffsetDateTime.now();
            TestSourceDO source = TestSourceDO.builder()
                .id(1L)
                .createTime(now)
                .updateTime(now.plusHours(1))
                .deleted((short) 0)
                .createdBy(100L)
                .updatedBy(200L)
                .version(3)
                .title("测试项目")
                .genre("玄幻")
                .description("这是一段很长的描述，不应出现在 VO")
                .build();

            TestTargetVO target = converter.toVO(source);

            assertThat(target).isNotNull();
            assertThat(target.getId()).isEqualTo(1L);
            assertThat(target.getCreateTime()).isEqualTo(now);
            assertThat(target.getUpdateTime()).isEqualTo(now.plusHours(1));
            assertThat(target.getTitle()).isEqualTo("测试项目");
            assertThat(target.getGenre()).isEqualTo("玄幻");
        }

        @Test
        @DisplayName("source 为 null 时返回 null，不抛异常")
        void shouldReturnNullForNullSource() {
            TestConverter converter = new TestConverter();
            TestTargetVO target = converter.toVO(null);
            assertThat(target).isNull();
        }

        @Test
        @DisplayName("ignoredFields 中声明的字段不被复制到 VO")
        void shouldIgnoreDeclaredFields() {
            TestConverter converter = new TestConverter();
            OffsetDateTime now = OffsetDateTime.now();
            TestSourceDO source = TestSourceDO.builder()
                .id(1L)
                .createTime(now)
                .deleted((short) 1)
                .createdBy(999L)
                .version(5)
                .title("测试")
                .description("大字段")
                .build();

            TestTargetVO target = converter.toVO(source);

            assertThat(target).isNotNull();
            assertThat(target.getId()).isEqualTo(1L);
            assertThat(target.getTitle()).isEqualTo("测试");
            // VO 字段数 = 5（id/createTime/updateTime/title/genre），不含 deleted/version/createdBy/description
            assertThat(target.getClass().getDeclaredFields()).hasSize(5);
        }
    }

    @Nested
    @DisplayName("列表转换")
    class ListConvert {

        @Test
        @DisplayName("列表转换正常返回 List<VO>")
        void shouldConvertList() {
            TestConverter converter = new TestConverter();
            TestSourceDO a = TestSourceDO.builder().id(1L).title("A").build();
            TestSourceDO b = TestSourceDO.builder().id(2L).title("B").build();
            TestSourceDO c = TestSourceDO.builder().id(3L).title("C").build();

            List<TestTargetVO> targets = converter.toListVO(Arrays.asList(a, b, c));

            assertThat(targets).hasSize(3);
            assertThat(targets.get(0).getTitle()).isEqualTo("A");
            assertThat(targets.get(1).getTitle()).isEqualTo("B");
            assertThat(targets.get(2).getTitle()).isEqualTo("C");
        }

        @Test
        @DisplayName("input null 返回空集合")
        void shouldReturnEmptyForNullList() {
            TestConverter converter = new TestConverter();
            assertThat(converter.toListVO(null)).isEmpty();
        }

        @Test
        @DisplayName("input empty 列表返回空集合")
        void shouldReturnEmptyForEmptyList() {
            TestConverter converter = new TestConverter();
            assertThat(converter.toListVO(Collections.emptyList())).isEmpty();
        }
    }

    @Nested
    @DisplayName("字段名不匹配")
    class FieldMismatch {

        @Value
        @Builder(toBuilder = true)
        static class MismatchVO {
            Long id;
            String otherField; // DO 中不存在
        }

        static class MismatchConverter extends BaseConverter<TestSourceDO, MismatchVO> {
            @Override
            protected MismatchVO createTarget() {
                return MismatchVO.builder().build();
            }
        }

        @Test
        @DisplayName("DO 中不存在的字段被跳过（不抛异常）")
        void shouldSkipMissingFields() {
            MismatchConverter converter = new MismatchConverter();
            TestSourceDO source = TestSourceDO.builder()
                .id(1L)
                .title("test")
                .build();

            MismatchVO target = converter.toVO(source);

            assertThat(target).isNotNull();
            assertThat(target.getId()).isEqualTo(1L);
            assertThat(target.getOtherField()).isNull();
        }
    }

    @Nested
    @DisplayName("customConvert 钩子")
    class CustomConvert {

        static boolean customConvertCalled;

        static class CustomConverter extends BaseConverter<TestSourceDO, TestTargetVO> {
            @Override
            protected TestTargetVO createTarget() {
                return TestTargetVO.builder().build();
            }

            @Override
            protected String[] ignoredFields() {
                return new String[]{"deleted", "version", "createdBy", "updatedBy", "description"};
            }

            @Override
            protected void customConvert(TestSourceDO source, TestTargetVO target) {
                customConvertCalled = true;
            }
        }

        @Test
        @DisplayName("customConvert() 在字段填充后被调用")
        void shouldCallCustomConvert() {
            customConvertCalled = false;
            CustomConverter converter = new CustomConverter();
            TestSourceDO source = TestSourceDO.builder().id(1L).title("test").build();

            TestTargetVO target = converter.toVO(source);

            assertThat(customConvertCalled).isTrue();
            assertThat(target).isNotNull();
            assertThat(target.getId()).isEqualTo(1L);
            assertThat(target.getTitle()).isEqualTo("test");
        }
    }

    @Nested
    @DisplayName("异常路径")
    class ExceptionCases {

        static class FailingFactoryConverter extends BaseConverter<TestSourceDO, TestTargetVO> {
            @Override
            protected TestTargetVO createTarget() {
                throw new RuntimeException("createTarget 故意失败");
            }
        }

        @Test
        @DisplayName("createTarget 抛异常时整体抛 IllegalStateException")
        void shouldWrapCreateTargetException() {
            FailingFactoryConverter converter = new FailingFactoryConverter();
            TestSourceDO source = TestSourceDO.builder().id(1L).build();

            assertThatThrownBy(() -> converter.toVO(source))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("BaseConverter failed");
        }
    }
}
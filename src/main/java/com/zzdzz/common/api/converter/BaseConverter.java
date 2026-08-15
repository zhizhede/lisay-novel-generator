package com.zzdzz.common.api.converter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * DO → VO 投影抽象基类（A1 配套）。
 *
 * <p>设计动机：
 * <ul>
 *   <li>§3.2.4 红线：Controller 方法返回类型禁止 DO / Entity，必须经 Service 做 DO → VO 投影</li>
 *   <li>§3.6 强约束：VO 必须用 {@code @Value + @Builder(toBuilder = true)} 不可变</li>
 *   <li>Lombok {@code @Value} <strong>不生成无参构造器</strong>，因此 BaseConverter 不能
 *       通过 {@code getDeclaredConstructor().newInstance()} 创建目标实例</li>
 *   <li>Spring {@code BeanUtils.copyProperties} 通过 {@code PropertyDescriptor} 查找 setter，
 *       {@code @Value} 不可变 VO 没有 setter，BeanUtils 会<strong>全部跳过目标字段</strong></li>
 * </ul>
 *
 * <p>因此本基类：
 * <ol>
 *   <li>要求子类通过 {@link #createTarget()} 提供目标 VO 实例（推荐用 {@code Builder.build()}）</li>
 *   <li>使用<strong>反射直接读写字段</strong>（不依赖 setter）填充字段</li>
 * </ol>
 *
 * <p>使用场景：
 * <pre>{@code
 * @Component
 * public class NovelProjectListConverter extends BaseConverter<NovelProjectDO, NovelProjectListVO> {
 *     @Override protected NovelProjectListVO createTarget() {
 *         return NovelProjectListVO.builder().build();
 *     }
 *     @Override protected String[] ignoredFields() {
 *         return new String[]{"description", "deleted", "version", "createdBy", "updatedBy"};
 *     }
 *     // 可选：覆盖 customConvert 做字段定制
 * }
 * }</pre>
 *
 * <p>Service 中调用：
 * <pre>{@code
 * @Resource NovelProjectListConverter listConverter;
 *
 * public PageResp<NovelProjectListVO> list(...) {
 *     IPage<NovelProjectDO> page = mapper.selectPage(...);
 *     return PageResp.<NovelProjectListVO>builder()
 *         .records(listConverter.toListVO(page.getRecords()))
 *         .total(page.getTotal())
 *         .build();
 * }
 * }</pre>
 *
 * <p>性能说明：反射在 hot path 上略慢（每条 DO 约 +0.1ms），但 L3 列表平均 10-20 条，
 * 单次端到端 ≤50ms 仍达标。如果性能不达标，可用 MapStruct 替代。
 *
 * @param <S> source DO type（继承 {@code BaseAuditEntity}）
 * @param <T> target VO type（{@code @Value} 不可变）
 *
 * @see docs/lisay-govel-generator开发规约.md §3.2.6 第 13 项
 * @see docs/plans/p4/2026-08-15-controller-returns-vo-plan.md
 */
public abstract class BaseConverter<S, T> {

    private static final Logger log = LoggerFactory.getLogger(BaseConverter.class);

    /**
     * 单条 DO → VO 转换。source 为 null 时返回 null。
     *
     * @param source 源 DO
     * @return 目标 VO（始终新实例，source 为 null 时返回 null）
     * @throws IllegalStateException 反射失败（createTarget / 字段访问异常）
     */
    public T toVO(S source) {
        if (source == null) return null;
        T target = null;
        try {
            target = createTarget();
            copyFields(source, target);
            customConvert(source, target);
            return target;
        } catch (IllegalAccessException e) {
            String targetName = target != null ? target.getClass().getSimpleName() : "unknown";
            throw new IllegalStateException(
                "BaseConverter failed: source=" + source.getClass().getSimpleName()
                + ", target=" + targetName, e);
        } catch (RuntimeException e) {
            String targetName = target != null ? target.getClass().getSimpleName() : "unknown";
            throw new IllegalStateException(
                "BaseConverter failed: source=" + source.getClass().getSimpleName()
                + ", target=" + targetName, e);
        }
    }

    /**
     * 批量转换（input null 返回空集合）。
     *
     * @param sources 源 DO 列表
     * @return 目标 VO 列表（始终新实例，sources 为 null/empty 时返回空集合）
     */
    public List<T> toListVO(List<S> sources) {
        if (sources == null || sources.isEmpty()) return Collections.emptyList();
        List<T> targets = new ArrayList<>(sources.size());
        for (S source : sources) {
            targets.add(toVO(source));
        }
        return targets;
    }

    /**
     * 子类提供目标 VO 实例（推荐用 {@code TargetVO.builder().build()}）。
     *
     * <p>{@code @Value} 不可变 VO 没有无参构造器，必须通过 builder / 全参构造器 / 工厂方法创建。
     * 子类覆盖此方法提供实例创建逻辑。
     *
     * @return 目标 VO 新实例（字段尚未填充）
     */
    protected abstract T createTarget();

    /**
     * DO 中应忽略的字段名（不复制到 VO）。
     *
     * <p>默认空（复制所有 public 字段）。子类覆盖声明忽略字段：
     * <ul>
     *   <li>{@code "deleted"} - 软删除标记永远不进 VO</li>
     *   <li>{@code "version"} - 乐观锁版本号不应暴露给前端</li>
     *   <li>{@code "createdBy"} / {@code "updatedBy"} - audit 元数据不应进客户端 VO</li>
     *   <li>DO 中大字段（如 {@code "description"} / {@code "content"}）若 VO 不需要</li>
     * </ul>
     *
     * @return 应忽略的字段名数组（默认空）
     */
    protected String[] ignoredFields() {
        return new String[0];
    }

    /**
     * 子类定制字段转换（如枚举映射、字段格式化、@JsonInclude 顺序）。
     *
     * <p>默认空。子类覆盖做定制逻辑。<strong>注意</strong>：{@code @Value} 不可变，
     * 子类不能在 customConvert 中修改 target 字段，需用 {@code target.toBuilder().setXxx().build()}
     * 创建新实例（默认实现里这一步会被丢弃，因为返回值无法赋给 target 参数）。
     *
     * <p>如需真正定制，建议在 Service 层调用 converter.toVO() 后再做二次处理，或扩展本类的 hook 形态。
     *
     * @param source 源 DO（已填充字段）
     * @param target 目标 VO（已通过反射填充字段）
     */
    protected void customConvert(S source, T target) {
        // 默认空实现，子类按需覆盖
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 内部实现：反射直接读写字段（不依赖 setter）
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * 反射复制 source 字段到 target（同名 public 字段，不在 ignored 列表中）。
     */
    private void copyFields(S source, T target) throws IllegalAccessException {
        Set<String> ignoreSet = ignoredFieldsSet();
        Map<String, Field> sourceFields = collectFields(source.getClass());

        for (Map.Entry<String, Field> entry : sourceFields.entrySet()) {
            String fieldName = entry.getKey();
            if (ignoreSet.contains(fieldName)) continue;

            Field sourceField = entry.getValue();
            Field targetField = findField(target.getClass(), fieldName);
            if (targetField == null) continue; // VO 没有同名字段，跳过

            if (!isAssignable(sourceField.getType(), targetField.getType())) {
                // 特殊处理：Short/Integer/Long 互相转换（业务常见：DO 用 Short 节省空间，VO 用 Integer/Long 兼容前端）
                Object converted = tryNumberConvert(sourceField.get(source), sourceField.getType(), targetField.getType());
                if (converted == null) {
                    log.warn("BaseConverter 字段类型不匹配: source.{}=target.{} type={} -> {}",
                        fieldName, fieldName,
                        sourceField.getType().getSimpleName(),
                        targetField.getType().getSimpleName());
                    continue;
                }
                sourceField.setAccessible(true);
                targetField.setAccessible(true);
                targetField.set(target, converted);
                continue;
            }

            sourceField.setAccessible(true);
            targetField.setAccessible(true);
            Object value = sourceField.get(source);
            targetField.set(target, value);
        }
    }

    /**
     * 收集类的所有实例字段（含父类，不限可见性）。
     *
     * <p>Lombok {@code @Value} 生成的字段是 {@code private final}，
     * Spring {@code BeanUtils} 通过 PropertyDescriptor 查找需要 public getter/setter，
     * 而反射直接访问不依赖可见性。
     *
     * <p>子类字段优先（子类覆盖父类同名字段时，保留子类版本）。
     */
    private Map<String, Field> collectFields(Class<?> clazz) {
        Map<String, Field> fields = new HashMap<>();
        Class<?> current = clazz;
        while (current != null && current != Object.class) {
            for (Field field : current.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                fields.putIfAbsent(field.getName(), field); // 子类优先
            }
            current = current.getSuperclass();
        }
        return fields;
    }

    /**
     * 在类层级中查找字段（不限可见性，含父类）。
     */
    private Field findField(Class<?> clazz, String fieldName) {
        Class<?> current = clazz;
        while (current != null && current != Object.class) {
            try {
                Field field = current.getDeclaredField(fieldName);
                if (!java.lang.reflect.Modifier.isStatic(field.getModifiers())) {
                    return field;
                }
            } catch (NoSuchFieldException ignored) {
                // 继续向父类查找
            }
            current = current.getSuperclass();
        }
        return null;
    }

    /**
     * 类型可赋值性检查（支持基本类型 / 包装类型 / 子类）。
     */
    private boolean isAssignable(Class<?> sourceType, Class<?> targetType) {
        if (sourceType.equals(targetType)) return true;
        if (targetType.isAssignableFrom(sourceType)) return true;
        if (isPrimitiveWrapper(sourceType, targetType)) return true;
        return false;
    }

    private boolean isPrimitiveWrapper(Class<?> a, Class<?> b) {
        Map<Class<?>, Class<?>> primitiveToWrapper = Map.of(
            int.class, Integer.class,
            long.class, Long.class,
            short.class, Short.class,
            boolean.class, Boolean.class,
            double.class, Double.class,
            float.class, Float.class,
            byte.class, Byte.class,
            char.class, Character.class
        );
        return primitiveToWrapper.get(a) == b || primitiveToWrapper.get(b) == a;
    }

    /**
     * 数字类型互转（用于 DO Short → VO Integer 等场景）。
     *
     * @param value 源值（可能 null）
     * @param sourceType 源字段类型
     * @param targetType 目标字段类型
     * @return 转换后的值；不支持的转换返回 null
     */
    private Object tryNumberConvert(Object value, Class<?> sourceType, Class<?> targetType) {
        if (value == null) return null;
        Set<Class<?>> numericTypes = Set.of(
            Short.class, Integer.class, Long.class,
            short.class, int.class, long.class
        );
        if (!numericTypes.contains(sourceType) || !numericTypes.contains(targetType)) return null;

        if (sourceType == Short.class || sourceType == short.class) {
            short s = ((Number) value).shortValue();
            if (targetType == Integer.class || targetType == int.class) return (int) s;
            if (targetType == Long.class || targetType == long.class) return (long) s;
            return null;
        }
        if (sourceType == Integer.class || sourceType == int.class) {
            int i = ((Number) value).intValue();
            if (targetType == Short.class || targetType == short.class) return (short) i;
            if (targetType == Long.class || targetType == long.class) return (long) i;
            return null;
        }
        if (sourceType == Long.class || sourceType == long.class) {
            long l = ((Number) value).longValue();
            if (targetType == Short.class || targetType == short.class) return (short) l;
            if (targetType == Integer.class || targetType == int.class) return (int) l;
            return null;
        }
        return null;
    }

    private Set<String> ignoredFieldsSet() {
        String[] ignored = ignoredFields();
        if (ignored == null || ignored.length == 0) return Collections.emptySet();
        Set<String> set = new HashSet<>();
        for (String s : ignored) set.add(s);
        return set;
    }
}
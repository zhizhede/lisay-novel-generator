package com.zzdzz.common.exception.errorcode;

/**
 * 基建异常 → 业务错误码映射策略接口（责任链节点）。
 *
 * <p>设计目的：把"哪种 Spring 异常 → 哪个业务错误码"的映射从
 * {@code GlobalExceptionAdvice} 中抽离出来，支持可插拔扩展。
 *
 * <p>使用方式：实现本接口并标注 {@code @Component}，框架启动时自动发现并按
 * {@link #getOrder()} 升序串联。新增映射场景只需加 1 个类，不需要改 Advice。
 *
 * <p>典型场景：
 * <ul>
 *   <li>{@link OptimisticLockTranslator} - 乐观锁冲突 → 3001</li>
 *   <li>{@link DataIntegrityTranslator} - DB 唯一约束 → 4123/4125/3006</li>
 *   <li>{@code RedisExceptionTranslator} - 缓存异常 → 3501（未来）</li>
 * </ul>
 *
 * <p>包路径命名说明：故意避开 {@code mapper} 关键字（避免被 {@code @MapperScan("com.zzdzz.**.mapper")}
 * 错误识别为 MyBatis Mapper）。
 */
public interface ErrorCodeTranslator {

    /**
     * 顺序号（数字越小优先级越高）。
     * <p>推荐：100=乐观锁族 / 200=数据完整性族 / 500=通用兜底
     */
    int getOrder();

    /**
     * 把基建异常映射为业务错误码。
     *
     * @param t 捕获的异常
     * @return 业务错误码；返回 {@code null} 表示"我不识别"，由下一个 translator 处理
     */
    Integer mapToBizErrorCode(Throwable t);
}

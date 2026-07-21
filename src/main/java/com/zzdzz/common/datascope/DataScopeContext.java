package com.zzdzz.common.datascope;

/**
 * 数据隔离上下文（基于 ThreadLocal，请求结束必须清理）
 * <p>
 * 用于在 Service 层读取当前方法是否被 {@link com.zzdzz.common.annotation.DataScope} 标记为「跳过隔离」。
 */
public final class DataScopeContext {

    /** true = 跳过用户级隔离（管理员查询 / 跨用户操作） */
    private static final ThreadLocal<Boolean> SKIP = new ThreadLocal<>();

    private DataScopeContext() {
    }

    public static void skip() {
        SKIP.set(Boolean.TRUE);
    }

    public static boolean isSkip() {
        return Boolean.TRUE.equals(SKIP.get());
    }

    public static void clear() {
        SKIP.remove();
    }
}
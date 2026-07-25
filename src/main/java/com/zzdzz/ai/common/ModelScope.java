package com.zzdzz.ai.common;

/**
 * AI 配置数据隔离范围（与 DB {@code scope_type SMALLINT} 对齐）。
 *
 * <p>P2-now 引入（2026-07-26），用于区分全局管理员配置（GLOBAL）与
 * 客户端用户私有配置（USER）。业务值对象用本枚举，DB 落库用 {@code int}
 * （与 SMALLINT 兼容）。
 *
 * <p>注意：
 * <ul>
 *   <li>数值与 DB 列严格对齐，不要随意重排</li>
 *   <li>新增枚举值只能往后加（避免与已有数据冲突）</li>
 * </ul>
 */
public enum ModelScope {

    /** 全局公共配置（admin 创建，所有 client 用户可见可用） */
    GLOBAL(0),

    /** 用户私有配置（client 用户创建，仅创建者本人可见可用） */
    USER(1);

    private final int code;

    ModelScope(int code) {
        this.code = code;
    }

    public int getCode() {
        return code;
    }

    /**
     * DB 数值 → 枚举。未知值兜底为 {@link #GLOBAL}，避免硬异常导致旧数据加载失败。
     */
    public static ModelScope fromCode(Integer code) {
        if (code == null) {
            return GLOBAL;
        }
        for (ModelScope s : values()) {
            if (s.code == code) {
                return s;
            }
        }
        return GLOBAL;
    }
}
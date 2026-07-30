package com.zzdzz.common.persistence.handler;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.MappedJdbcTypes;
import org.apache.ibatis.type.MappedTypes;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;

/**
 * PostgreSQL JSONB ↔ String TypeHandler（P3 业务 2026-07-31）。
 *
 * <p>背景：MyBatis-Plus 默认把 Java String 当成 VARCHAR 写入，PG 拒绝 VARCHAR→JSONB
 * implicit cast，导致 {@code ERROR: column "X" is of type jsonb but expression is of type character varying}。
 *
 * <p>本 Handler 在写入时强制用 {@link Types#OTHER} 走 PG 的 implicit text→jsonb 转换，
 * 读出时仍以字符串返回。
 *
 * <p>用法：在 DO 上声明
 * <pre>
 *   {@code @TableField(typeHandler = JsonbStringTypeHandler.class, updateStrategy = FieldStrategy.ALWAYS)}
 *   private String context;
 * </pre>
 *
 * <p>注意：必须在 application.yml 注册扫描包（mybatis-plus.type-handlers-package）。
 */
@MappedTypes(String.class)
@MappedJdbcTypes(value = JdbcType.OTHER, includeNullJdbcType = true)
public class JsonbStringTypeHandler extends BaseTypeHandler<String> {

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, String parameter, JdbcType jdbcType)
            throws SQLException {
        // 用 Types.OTHER 让 PG 用其内部的 jsonb_in() 函数做字符串→jsonb implicit cast
        ps.setObject(i, parameter, Types.OTHER);
    }

    @Override
    public String getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return rs.getString(columnName);
    }

    @Override
    public String getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return rs.getString(columnIndex);
    }

    @Override
    public String getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return cs.getString(columnIndex);
    }
}

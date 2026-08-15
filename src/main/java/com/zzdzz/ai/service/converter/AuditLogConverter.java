package com.zzdzz.ai.service.converter;

import com.zzdzz.ai.api.vo.AuditLogVO;
import com.zzdzz.ai.persistence.entity.AuditLogDO;
import com.zzdzz.common.api.converter.BaseConverter;
import org.springframework.stereotype.Component;

/**
 * AI 审计日志 DO → VO 投影器（admin 端 recent / byTrace 用，A1 配套）。
 *
 * <p>AuditLogDO 不继承 BaseAuditEntity（append-only 日志），无 audit 字段需要忽略。
 * 所有字段都映射到 VO。
 *
 * @author novel-generator
 * @since P4 (2026-08-15)
 */
@Component
public class AuditLogConverter extends BaseConverter<AuditLogDO, AuditLogVO> {

    @Override
    protected AuditLogVO createTarget() {
        return AuditLogVO.builder().build();
    }

    @Override
    protected String[] ignoredFields() {
        return new String[0]; // AuditLogDO 无 audit 元数据字段
    }
}
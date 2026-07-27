package com.zzdzz.business.novel.api.dto;

import lombok.Builder;
import lombok.Data;

import java.io.Serializable;

/**
 * 项目列表查询入参（多条件分页）。
 *
 * <p>按 §3.6 强约束，QueryDTO 放 {@code api/dto/}，用于多表 JOIN / 复杂筛选。
 * <p>Mapper 禁止直接返回 DTO，必须由 Service 做 Entity → DTO 投影。
 */
@Data
@Builder(toBuilder = true)
public class NovelProjectQueryDTO implements Serializable {

    /** 模糊匹配：code / title（LIKE '%keyword%'） */
    private String keyword;

    /** 业务状态精确过滤 */
    private Short status;

    /** 当前页码（从 1 开始） */
    private Long current;

    /** 每页记录数 */
    private Long size;
}
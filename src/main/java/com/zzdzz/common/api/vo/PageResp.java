package com.zzdzz.common.api.vo;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 通用分页响应。
 *
 * @param <T> 记录类型
 */
@Value
@Builder(toBuilder = true)
public class PageResp<T> {
    List<T> records;
    Long total;
    Long current;
    Long size;
}
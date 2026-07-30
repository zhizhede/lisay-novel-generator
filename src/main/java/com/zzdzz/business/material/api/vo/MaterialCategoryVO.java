package com.zzdzz.business.material.api.vo;

import lombok.Builder;
import lombok.Value;

/**
 * 素材分类 VO（响应 DTO，不可变值对象）。
 *
 * <p>按规范 §3.2.4 VO 用 @Value + @Builder(toBuilder=true) 不可变。
 */
@Value
@Builder(toBuilder = true)
public class MaterialCategoryVO {

    Long id;
    String code;
    String name;
    Long parentId;
    Short sortOrder;
    String icon;
    String description;
    Short scopeType;
    Long ownerUserId;
    Integer version;
    String createTime;
    String updateTime;
}

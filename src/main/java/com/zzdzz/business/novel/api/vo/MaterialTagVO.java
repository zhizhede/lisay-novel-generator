package com.zzdzz.business.novel.api.vo;

import lombok.Builder;
import lombok.Value;

/**
 * 素材标签 VO。
 */
@Value
@Builder(toBuilder = true)
public class MaterialTagVO {
    Long id;
    String code;
    String name;
    String color;
}
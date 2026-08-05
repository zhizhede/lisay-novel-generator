package com.zzdzz.business.novel.api.form;

import lombok.Data;

import java.util.List;

/**
 * 更新素材请求表单。
 */
@Data
public class MaterialUpdateFormReq {

    String title;
    Long categoryId;
    String summary;
    String content;
    String payload;
    String keywords;
    String sourceType;
    String sourceRef;
    Short visibility;
    Short status;
    List<Long> tagIds;
}
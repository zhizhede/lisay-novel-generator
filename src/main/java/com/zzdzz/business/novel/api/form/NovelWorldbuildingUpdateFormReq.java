package com.zzdzz.business.novel.api.form;

import lombok.Data;

/**
 * 更新世界观请求表单。
 */
@Data
public class NovelWorldbuildingUpdateFormReq {

    String summary;
    String versionTag;
    Short status;
}
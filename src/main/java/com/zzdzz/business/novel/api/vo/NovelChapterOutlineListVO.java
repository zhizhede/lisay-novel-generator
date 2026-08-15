package com.zzdzz.business.novel.api.vo;

import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;

/**
 * 章节细纲列表 VO（精简字段）。
 *
 * <p>字段集与 {@link com.zzdzz.business.novel.persistence.entity.NovelChapterOutlineDO} 业务字段对齐：
 * <ul>
 *   <li>保留：id / projectId / outlineId / volumeId / chapterNo / title / status / createTime / updateTime</li>
 *   <li>省略：summary / conflict / emotionArc / keyScenes / charactersMentioned / povCharacterId
 *       / wordCountTarget / versionTag / errorMessage / deleted / version / createdBy / updatedBy
 *       （详情才用 / audit 元数据不进 VO）</li>
 * </ul>
 *
 * <p>对应 §3.2.6 第 13 项：Controller 返回类型禁止 DO，本 VO 由 {@code NovelChapterOutlineListConverter} 投影。
 *
 * @author novel-generator
 * @since P4 (2026-08-15)
 */
@Value
@Builder(toBuilder = true)
public class NovelChapterOutlineListVO {
    Long id;
    Long projectId;
    Long outlineId;
    Long volumeId;
    Integer chapterNo;
    String title;
    Short status;
    OffsetDateTime createTime;
    OffsetDateTime updateTime;
}
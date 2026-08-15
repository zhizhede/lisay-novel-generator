package com.zzdzz.business.novel.api.vo;

import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;

/**
 * 章节细纲详情 VO（含完整业务字段）。
 *
 * <p>字段集与 {@link com.zzdzz.business.novel.persistence.entity.NovelChapterOutlineDO} 业务字段对齐：
 * <ul>
 *   <li>保留：所有业务字段（id / projectId / outlineId / volumeId / chapterNo / title /
 *       summary / conflict / emotionArc / keyScenes / charactersMentioned / povCharacterId /
 *       wordCountTarget / versionTag / status / errorMessage / createTime / updateTime）</li>
 *   <li>省略：deleted / version / createdBy / updatedBy（audit 元数据不进 VO）</li>
 * </ul>
 *
 * <p>keyScenes / charactersMentioned 是 JSON 字符串，由前端按需反序列化。
 *
 * @author novel-generator
 * @since P4 (2026-08-15)
 */
@Value
@Builder(toBuilder = true)
public class NovelChapterOutlineDetailVO {
    Long id;
    Long projectId;
    Long outlineId;
    Long volumeId;
    Integer chapterNo;
    String title;
    String summary;
    String conflict;
    String emotionArc;
    String keyScenes;
    String charactersMentioned;
    Long povCharacterId;
    Integer wordCountTarget;
    String versionTag;
    Short status;
    String errorMessage;
    OffsetDateTime createTime;
    OffsetDateTime updateTime;
}
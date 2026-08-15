package com.zzdzz.business.novel.api.vo;

import lombok.Builder;
import lombok.Value;

/**
 * 角色列表 VO（精简，不含 4 层结构，按需懒加载）。
 *
 * <p>P4 修复 §3.6 强约束：{@code @Data → @Value @Builder(toBuilder = true)}（不可变 VO）。
 *
 * @author novel-generator
 * @since P4 (2026-08-15)
 */
@Value
@Builder(toBuilder = true)
public class NovelCharacterListVO {
    Long id;
    Long projectId;
    String name;
    String nickname;
    Short characterType;
    Short isAlive;
    Short status;
}
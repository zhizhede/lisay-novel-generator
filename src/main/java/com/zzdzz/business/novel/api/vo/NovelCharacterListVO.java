package com.zzdzz.business.novel.api.vo;

import lombok.Data;

/**
 * 角色列表 VO（不含 4 层结构，按需懒加载）。
 */
@Data
public class NovelCharacterListVO {

    Long id;
    Long projectId;
    String name;
    String nickname;
    Short characterType;
    Short isAlive;
    Short status;
}
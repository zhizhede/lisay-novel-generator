package com.zzdzz.business.novel.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.business.novel.persistence.entity.NovelWorldbuildingDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 世界观总表 Mapper（业务侧 §3 ② · P4 D-3）。
 *
 * <p>V1 阶段 Service 层用 LambdaQueryWrapper 实现 list/get/create/update/delete，
 * Mapper 仅承载 BaseMapper 通用能力。
 *
 * <p>V2 阶段若出现"按版本回溯""按项目+版本联合查询"，再升级为 xml 自定义 SQL。
 *
 * @author P3-novel-team
 */
@Mapper
public interface NovelWorldbuildingMapper extends BaseMapper<NovelWorldbuildingDO> {
}
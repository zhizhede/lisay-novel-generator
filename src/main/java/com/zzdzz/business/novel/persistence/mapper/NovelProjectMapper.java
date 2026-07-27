package com.zzdzz.business.novel.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.business.novel.persistence.entity.NovelProjectDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 小说项目 Mapper。
 *
 * <p>继承 MyBatis-Plus {@link BaseMapper}，自动获得 CRUD 能力。
 *
 * <p>V1 阶段业务方法（list / get / create / update / delete）均在 Service 层用
 * {@code LambdaQueryWrapper} 实现，Mapper 本身不写自定义 SQL（BaseMapper 已够用）。
 *
 * <p>V2 阶段若出现复杂查询（如按 genre + status 联表统计），再升级为 xml 自定义 SQL。
 *
 * <p>按 §3.2.4 红线，Mapper 只接受 DO 作返回类型，禁止返回 VO / DTO / FormReq。
 *
 * @author P3-novel-team
 */
@Mapper
public interface NovelProjectMapper extends BaseMapper<NovelProjectDO> {
}
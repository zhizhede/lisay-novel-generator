package com.zzdzz.business.novel.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.business.novel.persistence.entity.MaterialRelationDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;

/**
 * 素材关联表 Mapper（小说"接力式"生成链路 · P0 业务侧）。
 *
 * <p>详见 init-202-material-relation-tables.sql。
 *
 * <p>核心查询语义：
 * <ul>
 *   <li>{@link #selectByTarget} - 按 target 查素材（SPI L4 直接挂载查询）</li>
 *   <li>{@link #selectByTargetInheritance} - 按 target + 继承链查素材（SPI L4 沿继承链查询）</li>
 *   <li>{@link #selectByMaterial} - 按素材查被哪些 target 引用</li>
 *   <li>{@link #selectMaterialsByTarget} - 按 target 直接拉素材实体（JOIN material 表）</li>
 *   <li>{@link #selectMaterialsByTargetInheritance} - 按 target + 继承链直接拉素材实体</li>
 *   <li>{@link #selectByProject} - 按项目查全部素材挂载（自动挂载前查"该项目有哪些素材可挂"）</li>
 *   <li>{@link #insertBatch} - 批量插入（自动挂载 N 条素材时用）</li>
 * </ul>
 *
 * <p>排序约定：所有查询按 {@code sort_order ASC, create_time ASC} 排序（SPI L4 渲染按此顺序）。
 */
@Mapper
public interface MaterialRelationMapper extends BaseMapper<MaterialRelationDO> {

    /**
     * 按 target 查挂载关系（不含素材实体内容，仅关联）。
     *
     * @param targetType 目标实体类型
     * @param targetId   目标实体 id
     * @return 挂载关系列表（按 sortOrder ASC, createTime ASC 排序）
     */
    List<MaterialRelationDO> selectByTarget(@Param("targetType") String targetType,
                                              @Param("targetId") Long targetId);

    /**
     * 按 target + 继承链查挂载关系。
     *
     * <p>支持查询 target 自身挂载 + 任意附加 target（如沿 outline/chapter_outline 继承）。
     * 返回结果已去重（按 materialId 保序）。
     *
     * @param targetType        主目标实体类型（如 CHAPTER）
     * @param targetId          主目标实体 id
     * @param inheritanceTypes  继承链类型列表（如 [CHAPTER_OUTLINE, OUTLINE]）
     * @param inheritanceIds    继承链 id 列表（与 types 一一对应）
     * @return 挂载关系列表（去重，按 sortOrder ASC, createTime ASC 排序）
     */
    List<MaterialRelationDO> selectByTargetInheritance(@Param("targetType") String targetType,
                                                       @Param("targetId") Long targetId,
                                                       @Param("inheritanceTypes") List<String> inheritanceTypes,
                                                       @Param("inheritanceIds") List<Long> inheritanceIds);

    /**
     * 按素材 id 查所有引用关系（哪些 target 用了这个素材）。
     *
     * @param materialId 素材 id
     * @return 引用关系列表
     */
    List<MaterialRelationDO> selectByMaterial(@Param("materialId") Long materialId);

    /**
     * 按 target 直接拉素材实体（JOIN material 表，仅返回 status=2 已发布的素材）。
     *
     * <p>用于 SPI L4 渲染（直接挂载查询）。
     *
     * @param targetType 目标实体类型
     * @param targetId   目标实体 id
     * @return 素材实体列表
     */
    List<com.zzdzz.business.novel.persistence.entity.NovelMaterialDO> selectMaterialsByTarget(
        @Param("targetType") String targetType,
        @Param("targetId") Long targetId);

    /**
     * 按 target + 继承链直接拉素材实体（JOIN material 表 + 多 target 查询）。
     *
     * @param targetType        主目标实体类型
     * @param targetId          主目标实体 id
     * @param inheritanceTypes  继承链类型列表
     * @param inheritanceIds    继承链 id 列表
     * @return 素材实体列表（去重保序）
     */
    List<com.zzdzz.business.novel.persistence.entity.NovelMaterialDO> selectMaterialsByTargetInheritance(
        @Param("targetType") String targetType,
        @Param("targetId") Long targetId,
        @Param("inheritanceTypes") List<String> inheritanceTypes,
        @Param("inheritanceIds") List<Long> inheritanceIds);

    /**
     * 按项目 id 查所有素材（用于"自动挂载"前查询"该项目有哪些素材可挂"）。
     *
     * <p>只查 {@code status=2}（已生成/已发布）的素材，避免挂载草稿/失败状态的素材。
     *
     * @param projectId 项目 id
     * @return 素材实体列表（按 createTime DESC 排序，最新的在前）
     */
    List<com.zzdzz.business.novel.persistence.entity.NovelMaterialDO> selectMaterialsByProject(
        @Param("projectId") Long projectId);

    /**
     * 批量插入（用于自动挂载 N 条素材场景）。
     *
     * <p>由 Service 层在事务内调用，循环单条 insert 由本方法合并为批量，
     * 性能比 N 次单 insert 提升 ~10x。
     *
     * @param relations 挂载关系列表
     * @return 插入条数
     */
    int insertBatch(@Param("list") Collection<MaterialRelationDO> relations);

    /**
     * 删除指定 target + material 复合 key 的挂载关系。
     *
     * <p>用于"自动挂载前清理旧的自动挂载记录"（避免重复挂载）。
     *
     * @param targetType   目标类型
     * @param targetId     目标 id
     * @param materialIds  素材 id 列表
     * @param sourceType   挂载来源（通常传 GENERATED，保留 MANUAL 用户的挂载）
     * @return 删除条数
     */
    int deleteByTargetAndMaterials(@Param("targetType") String targetType,
                                    @Param("targetId") Long targetId,
                                    @Param("materialIds") Collection<Long> materialIds,
                                    @Param("sourceType") String sourceType);
}
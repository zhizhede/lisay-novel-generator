package com.zzdzz.business.novel.service.generation;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zzdzz.business.novel.api.dto.CharacterProfile;
import com.zzdzz.business.novel.common.NovelConstants;
import com.zzdzz.business.novel.persistence.entity.NovelChapterDO;
import com.zzdzz.business.novel.persistence.entity.NovelChapterOutlineDO;
import com.zzdzz.business.novel.persistence.entity.NovelChapterVersionDO;
import com.zzdzz.business.novel.persistence.entity.NovelCharacterDO;
import com.zzdzz.business.novel.persistence.entity.NovelOutlineDO;
import com.zzdzz.business.novel.persistence.entity.NovelProjectDO;
import com.zzdzz.business.novel.persistence.entity.NovelCharacterRelationshipDO;
import com.zzdzz.business.novel.persistence.entity.NovelWorldbuildingDO;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterOutlineMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterVersionMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelCharacterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelCharacterRelationshipMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelOutlineMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelProjectMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelWorldbuildingMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 章节生成上下文加载器（P4 · SPI L1/L2/L3 摘要压缩 + P5 P0 · SPI L4 素材上下文）。
 *
 * <p>P4 升级（详见 [`docs/plans/p4-character-template-design.md`](../../../../../../../docs/plans/p4-character-template-design.md)）：
 *
 * <p>从扁平字符串拼接升级为 SPI 三层结构：
 * <ul>
 *   <li><b>L1</b>：当前章节上下文（细纲 + 出场角色 4 层结构 + 关键字）—— 必带</li>
 *   <li><b>L2</b>：前 3 章关键摘要 + 前章末尾 800 字 —— 解决"第 5 章后失忆"</li>
 *   <li><b>L3</b>：项目 + 题材 + 世界观 7 维度 + 群像关系一句话 —— 全局约束</li>
 *   <li>附加：当前章节出场角色的写作禁令合并去重（P4 D-6 · 修复 T-2）</li>
 * </ul>
 *
 * <p>P5 P0 升级（新增 SPI L4）：
 * <ul>
 *   <li><b>L4</b>：素材上下文（CHARACTER 4 层卡 + 其他类型摘要）—— 沿生成链路自动继承</li>
 * </ul>
 *
 * <p>8000 token 预算分配（粗略）：
 * <ul>
 *   <li>L1 = 3000 token（细纲 500 + 4 层角色卡 2500，从原 3500 借 500 给 L4）</li>
 *   <li>L2 = 2500 token（3 章摘要各 500 + 前章末尾 800 字 ≈ 1000）</li>
 *   <li>L3 = 1500 token（项目 + 世界观 + 群像关系）</li>
 *   <li>L4 = 500 token（素材上下文，P0 新增，从 L1 借）</li>
 *   <li>写作禁令 = 500 token</li>
 * </ul>
 *
 * @author novel-generator
 * @since P3 Day 3 (2026-08-01)
 * @updated P4 Day 4 (2026-08-02) SPI L1/L2/L3 升级
 * @updated P5 P0 (2026-08-12) SPI L4 素材上下文
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChapterGenContextLoader {

    private final NovelProjectMapper projectMapper;
    private final NovelOutlineMapper outlineMapper;
    private final NovelChapterOutlineMapper chapterOutlineMapper;
    private final NovelCharacterMapper characterMapper;
    private final NovelCharacterRelationshipMapper characterRelationshipMapper;
    private final NovelChapterMapper chapterMapper;
    private final NovelChapterVersionMapper chapterVersionMapper;
    private final NovelWorldbuildingMapper worldbuildingMapper;
    private final ObjectMapper objectMapper;
    // P5 P0：素材上下文注入
    private final com.zzdzz.business.novel.service.MaterialRelationService materialRelationService;
    private final com.zzdzz.business.novel.service.generation.MaterialContextRenderer materialContextRenderer;

    // ====== SPI 配置常量 ======
    /** L2 前 N 章摘要（设计稿 §15 默认 3 章） */
    private static final int L2_PREVIOUS_CHAPTER_COUNT = 3;
    /** 前章末尾截断字符数（L2 细粒度衔接） */
    private static final int PREVIOUS_ENDING_MAX_CHARS = 800;
    /** 最多取角色数（L1 出场角色） */
    private static final int CHARACTERS_MAX_COUNT = 5;
    /** 每个角色 4 层结构最大字符数 */
    private static final int CHARACTER_PROFILE_MAX_CHARS = 1200;
    /** 群像关系最多取条数（L3） */
    private static final int RELATIONSHIPS_MAX_COUNT = 10;

    /**
     * CharacterProfile 反序列化专用 mapper（独立于 Spring 注入的 ObjectMapper）。
     *
     * <p>使用 {@link ParameterNamesModule} 才能正确反序列化 Lombok {@code @Value @Builder}
     * 生成的 final 字段（默认 ObjectMapper 不会自动注册）。
     *
     * <p>独立 mapper 的好处：
     * <ul>
     *   <li>不依赖 Spring 自动配置（测试环境构造时也能正常工作）</li>
     *   <li>关闭未知属性报错（payload 字段变化时不抛异常）</li>
     * </ul>
     */
    private static final ObjectMapper CHARACTER_PAYLOAD_MAPPER = new ObjectMapper()
        .registerModule(new com.fasterxml.jackson.module.paramnames.ParameterNamesModule())
        .configure(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    /**
     * 加载章节生成上下文（P4 SPI L1/L2/L3 + 写作禁令）。
     */
    public ChapterGenContext loadForChapter(Long chapterId, String userInput) {
        NovelChapterDO chapter = chapterMapper.selectById(chapterId);
        if (chapter == null) {
            throw new IllegalArgumentException("chapter not found: " + chapterId);
        }

        NovelProjectDO project = projectMapper.selectById(chapter.getProjectId());
        NovelOutlineDO outline = chapter.getChapterOutlineId() != null
            ? findOutlineForChapterOutline(chapter.getChapterOutlineId())
            : null;
        NovelChapterOutlineDO chapterOutline = chapter.getChapterOutlineId() != null
            ? chapterOutlineMapper.selectById(chapter.getChapterOutlineId())
            : null;
        String povCharacterName = povCharacterName(chapterOutline);

        // ============ SPI L1: 当前章节上下文 ============
        String activeCharacterProfiles = collectActiveCharacterProfilesWithProfile(
            chapter.getProjectId(), chapterOutline);
        String chapterOutlineText = serializeChapterOutline(chapterOutline);

        // ============ SPI L2: 前 N 章摘要 + 前章末尾 ============
        String previousSummaries = findPreviousChapterSummaries(chapter, L2_PREVIOUS_CHAPTER_COUNT);
        String previousEnding = findPreviousChapterEnding(chapter);

        // ============ SPI L3: 全文宏观 ============
        String macroContext = buildMacroContext(project, chapter.getProjectId());

        // ============ 写作禁令：出场角色合并去重（P4 D-6 修复 T-2）============
        String writingProhibitions = mergeWritingProhibitions(chapter.getProjectId(), chapterOutline);

        // ============ SPI L4：素材上下文（P5 P0 新增，从 L1 借 500 token）============
        // 渲染策略：直接挂载 + 沿细纲继承 + 沿大纲继承 → CHARACTER 4 层卡 / 其他类型摘要
        String materials;
        try {
            materials = materialContextRenderer.renderForChapter(chapter.getId());
        } catch (Exception e) {
            // L4 渲染失败不阻塞 L1/L2/L3 主流程
            log.warn("[SPI L4] 素材渲染失败 chapterId={}, err={}",
                chapter.getId(), e.getMessage());
            materials = "";
        }
        if (materials == null || materials.isBlank()) {
            materials = "（本章暂无关联素材）";
        }

        Integer wordCountTarget = chapterOutline == null || chapterOutline.getWordCountTarget() == null
            ? NovelConstants.DEFAULT_CHAPTER_TARGET_WORDS
            : chapterOutline.getWordCountTarget();

        return ChapterGenContext.builder()
            .projectTitle(safe(project == null ? null : project.getTitle()))
            .genre(safe(project == null ? null : project.getGenre()))
            .projectDescription(safe(project == null ? null : project.getDescription()))
            .outlineTitle(safe(outline == null ? null : outline.getTitle()))
            .outlineSummary(safe(outline == null ? null : outline.getSummary()))
            .chapterNo(chapter.getChapterNo())
            .chapterTitle(safe(chapter.getTitle()))
            .chapterSummary(safe(chapterOutline == null ? null : chapterOutline.getSummary()))
            .conflict(safe(chapterOutline == null ? null : chapterOutline.getConflict()))
            .emotionArc(safe(chapterOutline == null ? null : chapterOutline.getEmotionArc()))
            .keyScenes(safe(chapterOutline == null ? null : chapterOutline.getKeyScenes()))
            .povCharacterName(safe(povCharacterName))
            .activeCharacterProfiles(activeCharacterProfiles)
            .previousChapterSummaries(previousSummaries)
            .previousChapterEnding(previousEnding)
            .macroContext(macroContext)
            .writingProhibitions(writingProhibitions)
            .prohibitionCount(countLines(writingProhibitions))
            .materials(materials)
            .userInput(safe(userInput))
            .wordCountTarget(wordCountTarget)
            .wordCountMin(Math.max(1000, wordCountTarget * 4 / 5))
            .build();
    }

    /**
     * 加载细纲生成上下文（P4 SPI L1/L2/L3）。
     */
    public ChapterGenContext loadForChapterOutline(Long chapterOutlineId, String userInput) {
        NovelChapterOutlineDO chapterOutline = chapterOutlineMapper.selectById(chapterOutlineId);
        if (chapterOutline == null) {
            throw new IllegalArgumentException("chapterOutline not found: " + chapterOutlineId);
        }
        NovelProjectDO project = projectMapper.selectById(chapterOutline.getProjectId());
        NovelOutlineDO outline = chapterOutline.getOutlineId() != null
            ? outlineMapper.selectById(chapterOutline.getOutlineId())
            : null;
        String previousSummary = findPreviousChapterSummary(chapterOutline);

        // SPI L1/L3
        String activeCharacterProfiles = collectActiveCharacterProfilesWithProfile(
            chapterOutline.getProjectId(), chapterOutline);
        String macroContext = buildMacroContext(project, chapterOutline.getProjectId());

        return ChapterGenContext.builder()
            .projectTitle(safe(project == null ? null : project.getTitle()))
            .genre(safe(project == null ? null : project.getGenre()))
            .outlineTitle(safe(outline == null ? null : outline.getTitle()))
            .outlineSummary(safe(outline == null ? null : outline.getSummary()))
            .chapterNo(chapterOutline.getChapterNo())
            .chapterTitle(safe(chapterOutline.getTitle()))
            .previousChapterSummary(previousSummary)
            .activeCharacterProfiles(activeCharacterProfiles)
            .macroContext(macroContext)
            .userInput(safe(userInput))
            .wordCountTarget(chapterOutline.getWordCountTarget() == null
                ? NovelConstants.DEFAULT_CHAPTER_TARGET_WORDS
                : chapterOutline.getWordCountTarget())
            .build();
    }

    // ============================================================
    // 私有辅助方法
    // ============================================================

    private NovelOutlineDO findOutlineForChapterOutline(Long chapterOutlineId) {
        NovelChapterOutlineDO co = chapterOutlineMapper.selectById(chapterOutlineId);
        if (co == null || co.getOutlineId() == null) {
            return null;
        }
        return outlineMapper.selectById(co.getOutlineId());
    }

    private String povCharacterName(NovelChapterOutlineDO co) {
        if (co == null || co.getPovCharacterId() == null) {
            return null;
        }
        NovelCharacterDO ch = characterMapper.selectById(co.getPovCharacterId());
        return ch == null ? null : ch.getName();
    }

    /**
     * SPI L1：收集出场角色 4 层结构 JSON（P4 升级：含 characterProfile 完整 4 层）。
     */
    private String collectActiveCharacterProfilesWithProfile(Long projectId, NovelChapterOutlineDO co) {
        List<Long> charIds = null;
        if (co != null && co.getCharactersMentioned() != null && !co.getCharactersMentioned().isBlank()) {
            charIds = parseCharacterIds(co.getCharactersMentioned());
        }
        List<NovelCharacterDO> characters;
        if (charIds != null && !charIds.isEmpty()) {
            characters = charIds.stream()
                .limit(CHARACTERS_MAX_COUNT)
                .map(characterMapper::selectById)
                .filter(c -> c != null)
                .collect(Collectors.toList());
        } else {
            characters = characterMapper.selectList(new LambdaQueryWrapper<NovelCharacterDO>()
                .eq(NovelCharacterDO::getProjectId, projectId)
                .last("LIMIT " + CHARACTERS_MAX_COUNT));
        }
        if (characters.isEmpty()) {
            return "（暂无出场角色）";
        }
        StringBuilder sb = new StringBuilder();
        for (NovelCharacterDO ch : characters) {
            if (sb.length() > CHARACTER_PROFILE_MAX_CHARS * 2) {
                sb.append("……");
                break;
            }
            sb.append("=== ").append(safe(ch.getName()));
            if (ch.getCharacterType() != null) {
                sb.append("（").append(characterTypeName(ch.getCharacterType())).append("）");
            }
            sb.append(" ===\n");

            // 4 层结构（P4 · 优先于旧零散字段）
            if (ch.getCharacterProfile() != null && !ch.getCharacterProfile().isBlank()) {
                // 截断防爆 prompt
                String profile = ch.getCharacterProfile();
                if (profile.length() > CHARACTER_PROFILE_MAX_CHARS) {
                    profile = profile.substring(0, CHARACTER_PROFILE_MAX_CHARS) + "……";
                }
                sb.append("[4 层结构] ").append(profile).append("\n");
            } else {
                // 退化到旧字段（兼容 P3 数据）
                if (ch.getPersonality() != null) {
                    sb.append("[性格] ").append(ch.getPersonality()).append("\n");
                }
                if (ch.getSpeechStyle() != null) {
                    sb.append("[说话方式] ").append(ch.getSpeechStyle()).append("\n");
                }
                if (ch.getBackground() != null) {
                    sb.append("[背景] ").append(ch.getBackground()).append("\n");
                }
            }
            sb.append("\n");
        }
        return sb.toString().trim();
    }

    /**
     * SPI L2：收集前 N 章关键摘要（剧情连贯用）。
     */
    private String findPreviousChapterSummaries(NovelChapterDO chapter, int count) {
        if (chapter.getChapterNo() == null || chapter.getChapterNo() <= 1) {
            return "（这是第一章，无前章）";
        }
        int fromNo = Math.max(1, chapter.getChapterNo() - count);
        List<NovelChapterDO> prevChapters = chapterMapper.selectList(
            new LambdaQueryWrapper<NovelChapterDO>()
                .eq(NovelChapterDO::getProjectId, chapter.getProjectId())
                .between(NovelChapterDO::getChapterNo, fromNo, chapter.getChapterNo() - 1)
                .orderByAsc(NovelChapterDO::getChapterNo));
        if (prevChapters.isEmpty()) {
            return "（前章尚未生成）";
        }
        StringBuilder sb = new StringBuilder();
        for (NovelChapterDO prev : prevChapters) {
            String content = null;
            if (prev.getCurrentVersionId() != null) {
                NovelChapterVersionDO ver = chapterVersionMapper.selectById(prev.getCurrentVersionId());
                if (ver != null && ver.getContent() != null) {
                    // 摘要：取内容前 200 字作为"摘要"
                    content = ver.getContent().length() > 200
                        ? ver.getContent().substring(0, 200) + "……"
                        : ver.getContent();
                }
            }
            sb.append("第").append(prev.getChapterNo()).append("章 ")
              .append(safe(prev.getTitle())).append("：")
              .append(content != null ? content : "（本章尚未生成正文）")
              .append("\n\n");
        }
        return sb.toString().trim();
    }

    /**
     * SPI L3：构建全文宏观上下文（项目 + 题材 + 世界观 + 群像关系）。
     */
    private String buildMacroContext(NovelProjectDO project, Long projectId) {
        StringBuilder sb = new StringBuilder();
        if (project != null) {
            sb.append("《").append(safe(project.getTitle())).append("》(")
              .append(safe(project.getGenre())).append(")");
            if (project.getDescription() != null) {
                sb.append("：").append(truncate(project.getDescription(), 200));
            }
            sb.append("\n");
        }

        // 世界观一句话
        NovelWorldbuildingDO wb = worldbuildingMapper.selectOne(
            new LambdaQueryWrapper<NovelWorldbuildingDO>()
                .eq(NovelWorldbuildingDO::getProjectId, projectId)
                .eq(NovelWorldbuildingDO::getStatus, (short) 1)
                .orderByDesc(NovelWorldbuildingDO::getUpdateTime)
                .last("LIMIT 1"));
        if (wb != null && wb.getSummary() != null) {
            sb.append("[世界观] ").append(wb.getSummary()).append("\n");
        }

        // 群像关系（前 N 条）
        List<NovelCharacterRelationshipDO> relations = characterRelationshipMapper.selectList(
            new LambdaQueryWrapper<NovelCharacterRelationshipDO>()
                .eq(NovelCharacterRelationshipDO::getProjectId, projectId)
                .last("LIMIT " + RELATIONSHIPS_MAX_COUNT));
        if (!relations.isEmpty()) {
            sb.append("[群像关系]\n");
            for (NovelCharacterRelationshipDO rel : relations) {
                NovelCharacterDO src = characterMapper.selectById(rel.getSourceCharacterId());
                NovelCharacterDO tgt = characterMapper.selectById(rel.getTargetCharacterId());
                sb.append("- ").append(src != null ? src.getName() : "?")
                  .append(" → ").append(tgt != null ? tgt.getName() : "?")
                  .append("：").append(safe(rel.getRelationType()));
                if (rel.getRelationSubtype() != null) {
                    sb.append("（").append(rel.getRelationSubtype()).append("）");
                }
                sb.append("\n");
            }
        }

        if (sb.length() == 0) {
            return "（暂无宏观设定）";
        }
        return sb.toString().trim();
    }

    /**
     * P4 D-6：合并出场角色写作禁令（去重，5-6 条）。
     */
    private String mergeWritingProhibitions(Long projectId, NovelChapterOutlineDO co) {
        List<Long> charIds = null;
        if (co != null && co.getCharactersMentioned() != null && !co.getCharactersMentioned().isBlank()) {
            charIds = parseCharacterIds(co.getCharactersMentioned());
        }
        List<NovelCharacterDO> characters;
        if (charIds != null && !charIds.isEmpty()) {
            characters = charIds.stream()
                .limit(CHARACTERS_MAX_COUNT)
                .map(characterMapper::selectById)
                .filter(c -> c != null)
                .collect(Collectors.toList());
        } else {
            characters = characterMapper.selectList(new LambdaQueryWrapper<NovelCharacterDO>()
                .eq(NovelCharacterDO::getProjectId, projectId)
                .last("LIMIT " + CHARACTERS_MAX_COUNT));
        }

        // 用 LinkedHashSet 去重保持顺序
        LinkedHashSet<String> prohibitions = new LinkedHashSet<>();
        for (NovelCharacterDO ch : characters) {
            if (ch.getCharacterProfile() == null || ch.getCharacterProfile().isBlank()) {
                continue;
            }
            try {
                CharacterProfile profile = CHARACTER_PAYLOAD_MAPPER.readValue(ch.getCharacterProfile(), CharacterProfile.class);
                if (profile.getWritingProhibitions() != null) {
                    prohibitions.addAll(profile.getWritingProhibitions());
                }
            } catch (Exception e) {
                log.debug("parse prohibitions failed for char {}: {}", ch.getId(), e.getMessage());
            }
        }

        if (prohibitions.isEmpty()) {
            return "（当前章节出场角色暂无写作禁令）";
        }

        // 输出 5-6 条（如果 > 6，取前 6；如果 < 5 警告但不阻断）
        int max = Math.min(prohibitions.size(), 6);
        StringBuilder sb = new StringBuilder();
        int idx = 0;
        for (String p : prohibitions) {
            if (idx >= max) break;
            sb.append(++idx).append(". ").append(p).append("\n");
        }
        if (idx < 5) {
            log.warn("[ChapterGenContextLoader] 出场角色合并后写作禁令仅 {} 条（推荐 ≥ 5 条）", idx);
        }
        return sb.toString().trim();
    }

    private String serializeChapterOutline(NovelChapterOutlineDO co) {
        if (co == null) return "（无细纲）";
        StringBuilder sb = new StringBuilder();
        sb.append("章节 ").append(co.getChapterNo() != null ? co.getChapterNo() : "?")
          .append("：").append(safe(co.getTitle())).append("\n");
        if (co.getSummary() != null) sb.append("简介：").append(co.getSummary()).append("\n");
        if (co.getConflict() != null) sb.append("冲突：").append(co.getConflict()).append("\n");
        if (co.getEmotionArc() != null) sb.append("情感弧线：").append(co.getEmotionArc()).append("\n");
        if (co.getKeyScenes() != null) sb.append("关键场景：").append(co.getKeyScenes()).append("\n");
        return sb.toString().trim();
    }

    private List<Long> parseCharacterIds(String json) {
        try {
            return objectMapper.readValue(json, new TypeReference<List<Long>>() {});
        } catch (Exception e) {
            log.debug("[ChapterGenContextLoader] parseCharacterIds failed: {}", e.getMessage());
            return java.util.Collections.emptyList();
        }
    }

    private String findPreviousChapterEnding(NovelChapterDO chapter) {
        if (chapter.getChapterNo() == null || chapter.getChapterNo() <= 1) {
            return "（这是第一章，无前章）";
        }
        NovelChapterDO prev = chapterMapper.selectOne(new LambdaQueryWrapper<NovelChapterDO>()
            .eq(NovelChapterDO::getProjectId, chapter.getProjectId())
            .eq(NovelChapterDO::getChapterNo, chapter.getChapterNo() - 1)
            .last("LIMIT 1"));
        if (prev == null || prev.getCurrentVersionId() == null) {
            return "（前章尚未生成）";
        }
        NovelChapterVersionDO prevVer = chapterVersionMapper.selectById(prev.getCurrentVersionId());
        if (prevVer == null || prevVer.getContent() == null) {
            return "（前章内容为空）";
        }
        String content = prevVer.getContent();
        int from = Math.max(0, content.length() - PREVIOUS_ENDING_MAX_CHARS);
        return content.substring(from);
    }

    private String findPreviousChapterSummary(NovelChapterOutlineDO co) {
        if (co.getChapterNo() == null || co.getChapterNo() <= 1) {
            return "（这是第一章，无前章）";
        }
        NovelChapterOutlineDO prev = chapterOutlineMapper.selectOne(new LambdaQueryWrapper<NovelChapterOutlineDO>()
            .eq(NovelChapterOutlineDO::getProjectId, co.getProjectId())
            .eq(NovelChapterOutlineDO::getChapterNo, co.getChapterNo() - 1)
            .last("LIMIT 1"));
        if (prev == null) {
            return "（前章细纲尚未生成）";
        }
        return "第" + prev.getChapterNo() + "章 " + safe(prev.getTitle())
            + "：" + safe(prev.getSummary());
    }

    private static String characterTypeName(Short type) {
        if (type == null) return "未知";
        return switch (type.intValue()) {
            case 1 -> "主角";
            case 2 -> "配角";
            case 3 -> "反派";
            case 4 -> "工具人";
            default -> "未知";
        };
    }

    private static String safe(String s) {
        return s == null ? "（无）" : s;
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() > max ? s.substring(0, max) + "……" : s;
    }

    private static int countLines(String s) {
        if (s == null || s.isBlank()) return 0;
        return (int) s.lines().filter(l -> !l.isBlank()).count();
    }
}
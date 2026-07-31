package com.zzdzz.business.novel.service.generation;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zzdzz.business.novel.common.NovelConstants;
import com.zzdzz.business.novel.persistence.entity.NovelChapterDO;
import com.zzdzz.business.novel.persistence.entity.NovelChapterOutlineDO;
import com.zzdzz.business.novel.persistence.entity.NovelChapterVersionDO;
import com.zzdzz.business.novel.persistence.entity.NovelCharacterDO;
import com.zzdzz.business.novel.persistence.entity.NovelOutlineDO;
import com.zzdzz.business.novel.persistence.entity.NovelProjectDO;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterOutlineMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterVersionMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelCharacterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelOutlineMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelProjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 章节生成上下文加载器。
 *
 * <p>从 DB 拉取：项目 + 大纲 + 细纲 + 出场角色 + 前章末尾 → 装进 {@link ChapterGenContext}。
 *
 * <p>设计要点：
 * <ul>
 *   <li>空数据容忍：任何上游缺失都给"无"占位（避免 prompt 出现 ${null}）</li>
 *   <li>前章末尾截断 800 字（避免 prompt 超长）</li>
 *   <li>角色卡取前 5 个，截断 1200 字（避免角色过多塞爆 prompt）</li>
 * </ul>
 *
 * @author novel-generator
 * @since P3 Day 3 (2026-08-01)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChapterGenContextLoader {

    private final NovelProjectMapper projectMapper;
    private final NovelOutlineMapper outlineMapper;
    private final NovelChapterOutlineMapper chapterOutlineMapper;
    private final NovelCharacterMapper characterMapper;
    private final NovelChapterMapper chapterMapper;
    private final NovelChapterVersionMapper chapterVersionMapper;

    /** 最大前章末尾字符数 */
    private static final int PREVIOUS_ENDING_MAX_CHARS = 800;
    /** 最大出场角色卡字符总数 */
    private static final int CHARACTERS_MAX_CHARS = 1200;
    /** 最多取角色数 */
    private static final int CHARACTERS_MAX_COUNT = 5;

    /**
     * 加载章节生成上下文。
     *
     * @param chapterId 目标章节 ID
     * @param userInput 用户额外指令（可空）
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

        // 角色卡（从细纲的 charactersMentioned 取 ID 列表，没有则取项目下前 N 个）
        String charactersText = collectCharactersText(chapter.getProjectId(), chapterOutline);

        // 前章末尾
        String previousEnding = findPreviousChapterEnding(chapter);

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
            .characters(charactersText)
            .previousChapterEnding(previousEnding)
            .userInput(safe(userInput))
            .wordCountTarget(wordCountTarget)
            .wordCountMin(Math.max(1000, wordCountTarget * 4 / 5))  // 80% 下限
            .build();
    }

    /**
     * 加载细纲生成上下文（用于 {@link NovelChapterOutlineGenerationService}）。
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
        String charactersText = collectCharactersText(chapterOutline.getProjectId(), chapterOutline);

        return ChapterGenContext.builder()
            .projectTitle(safe(project == null ? null : project.getTitle()))
            .genre(safe(project == null ? null : project.getGenre()))
            .outlineTitle(safe(outline == null ? null : outline.getTitle()))
            .outlineSummary(safe(outline == null ? null : outline.getSummary()))
            .chapterNo(chapterOutline.getChapterNo())
            .chapterTitle(safe(chapterOutline.getTitle()))
            .previousChapterSummary(previousSummary)
            .characters(charactersText)
            .userInput(safe(userInput))
            .wordCountTarget(chapterOutline.getWordCountTarget() == null
                ? NovelConstants.DEFAULT_CHAPTER_TARGET_WORDS
                : chapterOutline.getWordCountTarget())
            .build();
    }

    // ============================================================
    // 私有辅助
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
     * 从细纲的 charactersMentioned JSON 取 ID 列表，组装角色卡文本。
     * 若没有 charactersMentioned，回退到项目下前 N 个角色。
     */
    private String collectCharactersText(Long projectId, NovelChapterOutlineDO co) {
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
            // 回退：取项目下前 N 个
            characters = characterMapper.selectList(new LambdaQueryWrapper<NovelCharacterDO>()
                .eq(NovelCharacterDO::getProjectId, projectId)
                .last("LIMIT " + CHARACTERS_MAX_COUNT));
        }
        if (characters.isEmpty()) {
            return "（暂无出场角色）";
        }
        StringBuilder sb = new StringBuilder();
        for (NovelCharacterDO ch : characters) {
            if (sb.length() > CHARACTERS_MAX_CHARS) {
                sb.append("……");
                break;
            }
            sb.append("- ").append(safe(ch.getName()));
            if (ch.getCharacterType() != null) {
                sb.append("（").append(characterTypeName(ch.getCharacterType())).append("）");
            }
            if (ch.getPersonality() != null) {
                sb.append("：").append(ch.getPersonality());
            }
            if (ch.getSpeechStyle() != null) {
                sb.append(" | 说话方式：").append(ch.getSpeechStyle());
            }
            sb.append("\n");
        }
        return sb.toString().trim();
    }

    /** 解析细纲的 charactersMentioned JSON 字符串为 ID 列表。 */
    private List<Long> parseCharacterIds(String json) {
        try {
            // 简单 JSON 数组解析（避免引入额外依赖）
            String trimmed = json.trim();
            if (!trimmed.startsWith("[")) {
                return java.util.Collections.emptyList();
            }
            String inner = trimmed.substring(1, trimmed.length() - 1);
            return java.util.Arrays.stream(inner.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(Long::parseLong)
                .collect(Collectors.toList());
        } catch (Exception e) {
            log.warn("[ChapterGenContextLoader] parseCharacterIds failed: {}", e.getMessage());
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
}
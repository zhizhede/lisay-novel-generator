package com.zzdzz.business.novel.service.generation;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.zzdzz.business.novel.persistence.entity.NovelChapterDO;
import com.zzdzz.business.novel.persistence.entity.NovelChapterOutlineDO;
import com.zzdzz.business.novel.persistence.entity.NovelMaterialDO;
import com.zzdzz.business.novel.persistence.entity.NovelOutlineDO;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterOutlineMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelMaterialMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelOutlineMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;

/**
 * 生成中状态超时恢复兜底。
 *
 * <p>背景：流式生成（{@link StreamedGenerationService}）把实体置为
 * {@code status=1(生成中)} 后立即提交（不在事务内，逐条自动提交）；若进程在 AI
 * 调用期间崩溃 / 被杀，状态将永久卡在"生成中"，用户再也无法重新生成。本任务
 * 定时扫描超时未结束的"生成中"记录，重置为"失败"，让用户可重试。
 *
 * <p>覆盖范围：章节、细纲、大纲、素材四类生成实体。素材（{@code material}）的
 * {@code status} 已统一为生成流语义（{@code 0-5}），故可安全纳入扫描。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GenerationTimeoutRecoveryService {

    /** 生成中状态超过该时长（分钟）仍未结束，判定为卡死。 */
    private static final long TIMEOUT_MINUTES = 10;

    private final NovelChapterMapper chapterMapper;
    private final NovelChapterOutlineMapper chapterOutlineMapper;
    private final NovelOutlineMapper outlineMapper;
    private final NovelMaterialMapper materialMapper;

    /**
     * 定时扫描（默认 60s 一次，可用 {@code novel.generation.timeout-scan-ms} 覆盖）。
     */
    @Scheduled(fixedDelayString = "${novel.generation.timeout-scan-ms:60000}")
    public void recoverStuckGenerating() {
        OffsetDateTime threshold = OffsetDateTime.now().minusMinutes(TIMEOUT_MINUTES);
        int chapters = recoverChapters(threshold);
        int chapterOutlines = recoverChapterOutlines(threshold);
        int outlines = recoverOutlines(threshold);
        int materials = recoverMaterials(threshold);
        if (chapters + chapterOutlines + outlines + materials > 0) {
            log.warn("生成超时恢复：章节 {} 条、细纲 {} 条、大纲 {} 条、素材 {} 条已重置为失败",
                    chapters, chapterOutlines, outlines, materials);
        }
    }

    private int recoverChapters(OffsetDateTime threshold) {
        return chapterMapper.update(null, new LambdaUpdateWrapper<NovelChapterDO>()
                .set(NovelChapterDO::getStatus, (short) 5)
                .set(NovelChapterDO::getErrorMessage, "生成超时，请重试")
                .eq(NovelChapterDO::getStatus, (short) 1)
                .lt(NovelChapterDO::getUpdateTime, threshold));
    }

    private int recoverChapterOutlines(OffsetDateTime threshold) {
        return chapterOutlineMapper.update(null, new LambdaUpdateWrapper<NovelChapterOutlineDO>()
                .set(NovelChapterOutlineDO::getStatus, (short) 5)
                .set(NovelChapterOutlineDO::getErrorMessage, "生成超时，请重试")
                .eq(NovelChapterOutlineDO::getStatus, (short) 1)
                .lt(NovelChapterOutlineDO::getUpdateTime, threshold));
    }

    private int recoverOutlines(OffsetDateTime threshold) {
        return outlineMapper.update(null, new LambdaUpdateWrapper<NovelOutlineDO>()
                .set(NovelOutlineDO::getStatus, (short) 5)
                .set(NovelOutlineDO::getErrorMessage, "生成超时，请重试")
                .eq(NovelOutlineDO::getStatus, (short) 1)
                .lt(NovelOutlineDO::getUpdateTime, threshold));
    }

    private int recoverMaterials(OffsetDateTime threshold) {
        return materialMapper.update(null, new LambdaUpdateWrapper<NovelMaterialDO>()
                .set(NovelMaterialDO::getStatus, (short) 5)
                .set(NovelMaterialDO::getErrorMessage, "生成超时，请重试")
                .eq(NovelMaterialDO::getStatus, (short) 1)
                .lt(NovelMaterialDO::getUpdateTime, threshold));
    }
}

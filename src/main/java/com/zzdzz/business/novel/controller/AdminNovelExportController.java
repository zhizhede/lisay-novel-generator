package com.zzdzz.business.novel.controller;

import com.zzdzz.business.novel.service.NovelExportService;
import com.zzdzz.business.novel.service.NovelExportService.ExportResult;
import com.zzdzz.common.annotation.RequiresPermission;
import com.zzdzz.common.web.BaseController;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Admin 端导出 Controller（V1：txt / md）。
 *
 * <p>端点：
 * <ul>
 *   <li>{@code GET /api/admin/novel/projects/{projectId}/export?format=txt|md&status=&volumeIds=}</li>
 * </ul>
 *
 * <p>实现要点：
 * <ul>
 *   <li>文件下载不走 {@code Result<T>} 包装，直接返回 {@link ResponseEntity}{@code <byte[]>}</li>
 *   <li>{@code Content-Disposition: attachment; filename*=UTF-8''<encoded-name>} —— RFC 5987</li>
 *   <li>{@code Content-Type} 显式声明 charset=UTF-8（浏览器按本地编码避免乱码）</li>
 * </ul>
 *
 * <p>权限码：{@code novel:chapter:export}（与 list 同段位，复用粒度）。
 *
 * @author novel-generator
 * @since P3 Day 1 (2026-07-31)
 */
@Slf4j
@RestController
@RequiredArgsConstructor
public class AdminNovelExportController extends BaseController {

    private final NovelExportService exportService;

    /**
     * 导出项目为 txt / md 文件。
     *
     * @param projectId 项目 ID
     * @param format    {@code txt} / {@code md}（大小写不敏感，默认 txt）
     * @param status    章节状态过滤；null = 4 已发布
     * @param volumeIds 卷 ID 过滤（可选，逗号分隔）
     */
    @GetMapping("/api/admin/novel/projects/{projectId}/export")
    @RequiresPermission("novel:chapter:list")
    public ResponseEntity<byte[]> exportProject(
            @PathVariable Long projectId,
            @RequestParam(defaultValue = "txt") String format,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) List<Long> volumeIds) {

        ExportResult result = exportService.exportProject(projectId, format, status, volumeIds);

        // RFC 5987: filename*=UTF-8''<percent-encoded-name>
        String encoded = URLEncoder.encode(result.filename(), StandardCharsets.UTF_8)
            .replace("+", "%20");
        String contentDisposition = "attachment; filename=\"" + asciiFallback(result.filename())
            + "\"; filename*=UTF-8''" + encoded;

        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(result.contentType()))
            .contentLength(result.bytes().length)
            .header(HttpHeaders.CONTENT_DISPOSITION, contentDisposition)
            .body(result.bytes());
    }

    /**
     * ASCII 兼容的 filename fallback（去除非 ASCII），用于 HTTP/1.1 兼容老浏览器。
     */
    private String asciiFallback(String s) {
        return s.replaceAll("[^\\x20-\\x7e]", "_");
    }
}
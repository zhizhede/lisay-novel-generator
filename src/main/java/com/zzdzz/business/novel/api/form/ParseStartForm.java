package com.zzdzz.business.novel.api.form;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import org.springframework.web.multipart.MultipartFile;

/**
 * 小说解析 - 启动任务表单。
 *
 * <p>设计文档 §A.1：</p>
 * <pre>
 * POST /api/client/parser/parse
 * Content-Type: multipart/form-data
 * file: 《凡人修仙传》.txt
 * projectId: 123  (必填，或传 createProject=true 自动创建)
 * </pre>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
@Data
public class ParseStartForm {

    /** 上传的 TXT 文件 */
    @NotNull(message = "文件不能为空")
    private MultipartFile file;

    /** 关联项目 id */
    @NotNull(message = "项目 id 不能为空")
    private Long projectId;

    /** 是否自动创建项目（true 时用 fileName 作为项目名） */
    private Boolean createProject = false;

    /** 自定义项目名（仅 createProject=true 时生效） */
    @Size(max = 64, message = "项目名长度不能超过 64")
    private String projectName;

    /** LLM 模型 id（可选；为空则用项目默认模型） */
    private Long llmModelId;

    /** 最大章节数（可选；为空则不限） */
    private Integer maxChapters;

    /** 审核倒计时秒数（可选；默认 30） */
    private Integer reviewTimeoutSeconds = 30;

    /** 是否启用 RAG 索引（默认 true） */
    private Boolean enableRag = true;
}
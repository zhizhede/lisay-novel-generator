package com.zzdzz.ai.api.form;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;
import java.util.Map;

/**
 * Model 新增/修改请求体（admin 端 / client 端共用，通过调用方决定 scope_type / owner）。
 *
 * <p>按 DEVELOPMENT-STANDARDS §3.2.4：FormReq 用 {@code @Data + @Valid} 可变。
 *
 * <p>P2-now 隔离（2026-07-26）：
 * <ul>
 *   <li>admin 端：{@link #scopeType} / {@link #ownerUserId} 服务端覆写为 GLOBAL/0</li>
 *   <li>client 端：服务端从登录上下文取当前 userId 强制覆写为 USER/owner=currentUserId；前端不可传</li>
 * </ul>
 */
@Data
public class AiModelFormReq implements Serializable {

    /** URL path 取的 code，body 不必传。 */
    /**
     * Model code。
     * <ul>
     *   <li>Create（POST /）：<b>必须</b>在 body 传，作为新记录的主键</li>
     *   <li>Update（PUT /{modelCode}）：URL path 会注入，body 传了也被忽略（Controller 显式覆盖）</li>
     * </ul>
     */
    private String modelCode;

    @NotBlank(message = "modelName 不能为空")
    @Size(max = 128)
    private String modelName;

    @NotBlank(message = "providerCode 不能为空")
    @Size(max = 64)
    private String providerCode;

    /** modelType：CHAT / EMBED / RERANK / VISION。 */
    @NotBlank
    @Pattern(regexp = "^(CHAT|EMBED|RERANK|VISION)$", message = "modelType 取值非法")
    private String modelType;

    private Integer maxTokens;
    private Integer priority;
    private Double temperature;
    private Double topP;
    private Map<String, Object> extraParams;

    /** 1=启用 / 0=禁用。 */
    private Integer status;

    /** 是否默认 Model（仅 GLOBAL 行可设 1）。 */
    private Boolean isDefault;

    @Size(max = 512)
    private String remark;

    // ──────── 服务端覆写字段（前端不可传）────────

    @JsonIgnore
    private Integer scopeType;

    @JsonIgnore
    private Long ownerUserId;
}
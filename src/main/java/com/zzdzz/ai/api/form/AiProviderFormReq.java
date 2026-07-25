package com.zzdzz.ai.api.form;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.zzdzz.ai.common.ModelScope;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;

/**
 * Provider 新增/修改请求体（admin 端）。
 *
 * <p>按 DEVELOPMENT-STANDARDS §3.2.4：FormReq 用 {@code @Data + @Valid} 可变。
 *
 * <p>P2-now 隔离（2026-07-26）：
 * <ul>
 *   <li>admin 端永远只能创建 {@code scope_type=GLOBAL, owner_user_id=0}；{@link #scopeType} / {@link #ownerUserId} 由服务端覆写</li>
 *   <li>apiKey 必须明文传输（连通性测试需要），写入 DB 前端不做校验；前端表单留空表示不改</li>
 * </ul>
 */
@Data
public class AiProviderFormReq implements Serializable {

    /**
     * Provider code。
     * <ul>
     *   <li>Create（POST /）：<b>必须</b>在 body 传，作为新记录的主键</li>
     *   <li>Update（PUT /{providerCode}）：URL path 会注入，body 传了也被忽略（Controller 显式覆盖）</li>
     * </ul>
     */
    private String providerCode;

    @NotBlank(message = "baseUrl 不能为空")
    @Size(max = 512)
    @Pattern(regexp = "^https?://.+", message = "baseUrl 必须以 http(s):// 开头")
    private String baseUrl;

    /**
     * 明文 apiKey。新增时必填；编辑时留空=不改（避免覆盖）。
     * <p>注：留空由 Service 层用 {@link com.zzdzz.ai.internal.util.ApiKeyMasker#isMasked(String)}
     * 做兜底校验——若前端误传 mask 字符串（{@code sk-***xxxx}），视为非法输入。
     */
    private String apiKey;

    @Size(max = 128)
    private String defaultModel;

    /** 超时（毫秒），默认 60000。 */
    private Integer timeoutMillis;

    /** 1=启用 / 0=禁用。 */
    private Integer status;

    @Size(max = 512)
    private String remark;

    // ──────── 服务端覆写字段（前端不可传）────────
    /** 服务端覆写：永远设成 {@link ModelScope#GLOBAL}（admin 端仅允许 GLOBAL）。 */
    @JsonIgnore
    private Integer scopeType;

    /** 服务端覆写：永远设成 0。 */
    @JsonIgnore
    private Long ownerUserId;
}
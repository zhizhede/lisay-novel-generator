package com.zzdzz.business.novel.api.vo;

import lombok.Builder;
import lombok.Data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 角色档案流式生成结果（P4 D-10 / D-13）。
 *
 * <p>5 层生成可能部分成功（部分层失败），返回时包含：
 * <ul>
 *   <li>{@code generatedLayers} - 已成功生成的层（按 layer 1~5 顺序）</li>
 *   <li>{@code failedLayers} - 失败的层（含原因）</li>
 *   <li>{@code status} - COMPLETE | PARTIAL | FAILED</li>
 *   <li>{@code violations} - ajv 校验失败的条目</li>
 * </ul>
 */
@Data
@Builder(toBuilder = true)
public class CharacterProfileStreamResult {

    /** 完成状态 */
    public enum Status { COMPLETE, PARTIAL, FAILED }

    @Builder.Default
    private Status status = Status.FAILED;

    /** 已生成的层 (layerNo -> jsonText) */
    @Builder.Default
    private Map<Integer, String> generatedLayers = new LinkedHashMap<>();

    /** 失败的层 */
    @Builder.Default
    private List<FailedLayer> failedLayers = new ArrayList<>();

    /** ajv 校验失败的条目 */
    @Builder.Default
    private List<String> violations = new ArrayList<>();

    @Data
    @Builder(toBuilder = true)
    public static class FailedLayer {
        private int layerNo;
        private String layerCode;
        private String errorMessage;
        private List<String> violations;
    }
}
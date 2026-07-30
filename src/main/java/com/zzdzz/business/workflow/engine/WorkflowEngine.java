package com.zzdzz.business.workflow.engine;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zzdzz.business.workflow.api.vo.WorkflowNodeInstanceVO;
import com.zzdzz.business.workflow.constants.WorkflowConstants;
import com.zzdzz.business.workflow.entity.WorkflowInstanceDO;
import com.zzdzz.business.workflow.entity.WorkflowNodeInstanceDO;
import com.zzdzz.business.workflow.mapper.WorkflowInstanceMapper;
import com.zzdzz.business.workflow.mapper.WorkflowNodeInstanceMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 工作流引擎（P3 业务 2026-07-31，V1 简化版）。
 *
 * <p>职责：
 * <ul>
 *   <li>{@link #parseNodeConfig} - 解析 definition.node_config JSONB 为节点列表</li>
 *   <li>{@link #advanceInstance} - 推进 instance 状态（找下一个活跃节点 / COMPLETED）</li>
 *   <li>{@link #mockAiReply} - V1 离线版 AI 回复（用于 AI 调用失败的兜底）</li>
 *   <li>{@link AiChatResult} - AI 对话结果 record</li>
 * </ul>
 *
 * <p>V1 简化：
 * <ul>
 *   <li>节点执行模型：线性（按 seq 升序），不支持 DAG 并行</li>
 *   <li>AI 调用：直接同步调用 SkillEngine，不异步，不重试（由 Service 层保证）</li>
 *   <li>无超时、无重试（V2 加 Quarkus 风格的并行度控制）</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WorkflowEngine {

    private final ObjectMapper json;
    private final WorkflowInstanceMapper instMapper;
    private final WorkflowNodeInstanceMapper nodeMapper;

    /**
     * 解析 definition.node_config JSONB 字符串为节点列表。
     *
     * <p>支持的格式（简化）：
     * <pre>
     * [
     *   {"key": "outline", "name": "大纲", "type": 0, "promptTemplate": "..."},
     *   {"key": "detail", "name": "细纲", "type": 0, "dependsOn": "outline"},
     *   {"key": "chapter", "name": "章节", "type": 0}
     * ]
     * </pre>
     *
     * @param nodeConfigJson JSONB 字符串（NULL 或空 = 空列表）
     * @return 节点列表（顺序 = JSON 数组顺序）
     */
    public List<WorkflowNodeInstanceVO> parseNodeConfig(String nodeConfigJson) {
        List<WorkflowNodeInstanceVO> result = new ArrayList<>();
        if (nodeConfigJson == null || nodeConfigJson.isBlank() || "[]".equals(nodeConfigJson.trim())) {
            return result;
        }
        try {
            List<Map<String, Object>> raw = json.readValue(nodeConfigJson,
                new TypeReference<List<Map<String, Object>>>() {});
            int seq = 0;
            for (Map<String, Object> m : raw) {
                WorkflowNodeInstanceVO v = WorkflowNodeInstanceVO.builder()
                    .nodeKey(stringValue(m, "key"))
                    .nodeType(shortValue(m, "type", (short) WorkflowConstants.NODE_TYPE_GENERATE))
                    .name(stringValue(m, "name"))
                    .seq(seq++)
                    .status((short) WorkflowConstants.NODE_PENDING)
                    .build();
                // 注意：此时只是构造配置预览，不入库；id/instanceId 在 Service 层补
                // 用 toBuilder().id(null) 是 VO 不可变的常规处理，id 留给上层
                if (v.getNodeKey() == null || v.getNodeKey().isBlank()) {
                    log.warn("[Workflow] node config 缺 key，跳过：{}", m);
                    continue;
                }
                if (v.getName() == null || v.getName().isBlank()) {
                    // name 缺省回落到 key
                    result.add(v.toBuilder().name(v.getNodeKey()).build());
                } else {
                    result.add(v);
                }
            }
        } catch (Exception e) {
            log.error("[Workflow] parseNodeConfig 解析失败: {}", e.getMessage());
        }
        return result;
    }

    /**
     * 推进 instance 状态机。
     *
     * <p>逻辑：
     * <ol>
     *   <li>查当前节点列表（按 seq ASC）</li>
     *   <li>找第一个 status=PENDING 或=RUNNING 的节点 → 设为 currentNodeKey</li>
     *   <li>如果所有节点 status≥5（SKIPPED/COMPLETED/FAILED）→ instance=COMPLETED</li>
     *   <li>如果存在 status=FAILED 节点 → instance=FAILED</li>
     * </ol>
     */
    public void advanceInstance(Long instanceId) {
        WorkflowInstanceDO inst = instMapper.selectById(instanceId);
        if (inst == null || inst.getDeleted() != 0) {
            return;
        }
        if (WorkflowConstants.INST_COMPLETED == inst.getStatus()
                || WorkflowConstants.INST_FAILED == inst.getStatus()
                || WorkflowConstants.INST_CANCELED == inst.getStatus()) {
            return;
        }
        List<WorkflowNodeInstanceDO> nodes = nodeMapper.selectList(
            new LambdaQueryWrapper<WorkflowNodeInstanceDO>()
                .eq(WorkflowNodeInstanceDO::getInstanceId, instanceId)
                .eq(WorkflowNodeInstanceDO::getDeleted, (short) 0)
                .orderByAsc(WorkflowNodeInstanceDO::getSeq));

        boolean foundActive = false;
        boolean anyFailed = false;
        String currentKey = null;
        int completedCount = 0;
        int totalCount = nodes.size();

        for (WorkflowNodeInstanceDO n : nodes) {
            short s = n.getStatus();
            if (s == WorkflowConstants.NODE_FAILED) {
                anyFailed = true;
            }
            if (s == WorkflowConstants.NODE_PENDING || s == WorkflowConstants.NODE_RUNNING) {
                if (!foundActive) {
                    currentKey = n.getNodeKey();
                    foundActive = true;
                }
            } else if (s == WorkflowConstants.NODE_SKIPPED
                    || s == WorkflowConstants.NODE_COMPLETED
                    || s == WorkflowConstants.NODE_APPROVED) {
                completedCount++;
            }
        }

        inst.setCurrentNodeKey(currentKey);
        if (anyFailed) {
            inst.setStatus(WorkflowConstants.INST_FAILED);
            inst.setFinishedAt(OffsetDateTime.now());
        } else if (totalCount > 0 && completedCount >= totalCount) {
            inst.setStatus(WorkflowConstants.INST_COMPLETED);
            inst.setFinishedAt(OffsetDateTime.now());
            inst.setCurrentNodeKey(null);
        } else if (foundActive) {
            inst.setStatus(WorkflowConstants.INST_RUNNING);
        }
        instMapper.updateById(inst);
        log.debug("[Workflow] advance instance={} status={} current={} done={}/{}",
            instanceId, inst.getStatus(), currentKey, completedCount, totalCount);
    }

    /**
     * V1 离线版 AI 回复（用于 AI 调用失败的兜底）。
     */
    public static String mockAiReply(String userInput) {
        if (userInput == null || userInput.isBlank()) {
            return "[Mock AI] 你好，我是工作流节点 AI 助手。";
        }
        return "[Mock AI Reply] 收到输入，长度=" + userInput.length() + "，摘录：\""
            + userInput.substring(0, Math.min(30, userInput.length()))
            + (userInput.length() > 30 ? "..." : "")
            + "\"。这是 V1 mock 回复，后续将接入真实 Skill 生成。";
    }

    /**
     * AI 对话结果 record（V1：仅 reply + error 信息）。
     */
    public record AiChatResult(String reply, String errorInfo) {}

    // =========================================================
    //  Helper - Map 取值（容错：key 缺失返回默认值）
    // =========================================================
    private static String stringValue(Map<String, Object> m, String key) {
        Object v = m.get(key);
        return v == null ? null : v.toString();
    }

    private static Short shortValue(Map<String, Object> m, String key, Short defaultValue) {
        Object v = m.get(key);
        if (v == null) return defaultValue;
        if (v instanceof Number n) return n.shortValue();
        try {
            return Short.parseShort(v.toString());
        } catch (Exception ignore) {
            return defaultValue;
        }
    }
}

package com.zzdzz.business.workflow.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zzdzz.ai.skill.engine.SkillEngine;
import com.zzdzz.ai.skill.model.SkillRequest;
import com.zzdzz.ai.skill.model.SkillResponse;
import com.zzdzz.business.workflow.api.form.WorkflowChatFormReq;
import com.zzdzz.business.workflow.api.form.WorkflowReviewFormReq;
import com.zzdzz.business.workflow.api.form.WorkflowStartFormReq;
import com.zzdzz.business.workflow.api.vo.WorkflowDefinitionVO;
import com.zzdzz.business.workflow.api.vo.WorkflowInstanceDetailVO;
import com.zzdzz.business.workflow.api.vo.WorkflowNodeChatMessageVO;
import com.zzdzz.business.workflow.api.vo.WorkflowNodeInstanceVO;
import com.zzdzz.business.workflow.api.vo.WorkflowNodeReviewVO;
import com.zzdzz.business.workflow.constants.WorkflowConstants;
import com.zzdzz.business.workflow.engine.WorkflowEngine;
import com.zzdzz.business.workflow.entity.WorkflowDefinitionDO;
import com.zzdzz.business.workflow.entity.WorkflowInstanceDO;
import com.zzdzz.business.workflow.entity.WorkflowNodeChatMessageDO;
import com.zzdzz.business.workflow.entity.WorkflowNodeInstanceDO;
import com.zzdzz.business.workflow.entity.WorkflowNodeReviewDO;
import com.zzdzz.business.workflow.mapper.WorkflowDefinitionMapper;
import com.zzdzz.business.workflow.mapper.WorkflowInstanceMapper;
import com.zzdzz.business.workflow.mapper.WorkflowNodeChatMessageMapper;
import com.zzdzz.business.workflow.mapper.WorkflowNodeInstanceMapper;
import com.zzdzz.business.workflow.mapper.WorkflowNodeReviewMapper;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 工作流 Service（P3 业务 2026-07-31）。
 *
 * <p>V1 实现：
 * <ul>
 *   <li>start(req) - 启动实例（创建 instance + 节点实例 + 触发第一个 GENERATE 节点 AI 生成）</li>
 *   <li>getInstance(id) - 查实例详情（含节点 + 最近评审 + chats）</li>
 *   <li>listDefinitions() - 列可见定义（GLOBAL ∪ PRIVATE own）</li>
 *   <li>reviewNode(nodeId, req) - 节点评审（APPROVED 推到下一节点，REJECTED 标 status=REJECTED）</li>
 *   <li>chatWithNode(nodeId, req) - 节点对话（USER 消息 → AI 回复消息，都入库）</li>
 * </ul>
 *
 * <p>V1 简化：
 * <ul>
 *   <li>REQUEST_CHANGES 暂不支持（抛 6421）</li>
 *   <li>AI 调用同步走 SkillEngine（V2 改异步 + 回调）</li>
 *   <li>V1 只用 hello-world skill 演示（V2 按节点 promptTemplate 选 skill）</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkflowService {

    private final WorkflowDefinitionMapper defMapper;
    private final WorkflowInstanceMapper instMapper;
    private final WorkflowNodeInstanceMapper nodeMapper;
    private final WorkflowNodeReviewMapper reviewMapper;
    private final WorkflowNodeChatMessageMapper chatMapper;
    private final WorkflowEngine engine;
    private final SkillEngine skillEngine;

    // =========================================================
    //  1. 启动工作流实例
    // =========================================================
    /**
     * 启动一个工作流实例（创建 instance + 节点实例 + 触发第一个节点 AI 生成）。
     */
    @Transactional
    public WorkflowInstanceDetailVO start(WorkflowStartFormReq req) {
        Long userId = currentUserId();

        // 1) 查 definition
        WorkflowDefinitionDO def = defMapper.selectOne(new LambdaQueryWrapper<WorkflowDefinitionDO>()
                .eq(WorkflowDefinitionDO::getCode, req.getDefinitionCode())
                .eq(WorkflowDefinitionDO::getDeleted, (short) 0));
        if (def == null) {
            throw new BizException(ResultCode.WORKFLOW_DEFINITION_NOT_FOUND,
                "definition code 不存在: " + req.getDefinitionCode());
        }
        // PRIVATE 时校验所有权
        if (WorkflowConstants.SCOPE_PRIVATE == def.getScopeType()) {
            if (def.getOwnerUserId() == null || !def.getOwnerUserId().equals(userId)) {
                throw new BizException(ResultCode.NOVEL_PROJECT_ACCESS_DENIED,
                    "无权访问该私有工作流定义: " + def.getCode());
            }
        }
        // 仅 PUBLISHED 可启动
        if (WorkflowConstants.DEF_PUBLISHED != def.getStatus()) {
            throw new BizException(ResultCode.WORKFLOW_DEFINITION_NOT_PUBLISHED,
                "definition 未发布: status=" + def.getStatus());
        }

        // 2) 创建 instance
        WorkflowInstanceDO inst = new WorkflowInstanceDO();
        inst.setDefinitionId(def.getId());
        inst.setDefinitionCode(def.getCode());
        inst.setDefinitionVersion(def.getDefVersion());
        inst.setProjectId(req.getProjectId());
        // 实例名临时值，insert 回填 id 后再覆盖
        inst.setName(req.getName() == null || req.getName().isBlank()
                ? def.getName() + "-pending"
                : req.getName());
        inst.setStatus(WorkflowConstants.INST_RUNNING);
        inst.setContext(req.getContext() == null || req.getContext().isBlank()
                ? "{}"
                : req.getContext());
        inst.setStartedBy(userId);
        inst.setStartedAt(OffsetDateTime.now());
        instMapper.insert(inst);
        Long instId = inst.getId();
        // 校正 name（如缺省自动生成）
        if (inst.getName().endsWith("-pending")) {
            inst.setName(def.getName() + "-" + instId);
            instMapper.updateById(inst);
        }

        // 3) 按 node_config 同步创建节点实例（status=PENDING）
        List<WorkflowNodeInstanceVO> nodeConfigs = engine.parseNodeConfig(def.getNodeConfig());
        List<WorkflowNodeInstanceDO> nodeDOs = new ArrayList<>(nodeConfigs.size());
        for (int i = 0; i < nodeConfigs.size(); i++) {
            WorkflowNodeInstanceVO n = nodeConfigs.get(i);
            WorkflowNodeInstanceDO ndo = new WorkflowNodeInstanceDO();
            ndo.setInstanceId(instId);
            ndo.setNodeKey(n.getNodeKey());
            ndo.setNodeType(n.getNodeType());
            ndo.setName(n.getName());
            ndo.setSeq(i);
            ndo.setStatus(WorkflowConstants.NODE_PENDING);
            ndo.setInput("{}");
            nodeMapper.insert(ndo);
            nodeDOs.add(ndo);
        }
        log.info("[Workflow] instance created id={} definition={} nodes={}",
            instId, def.getCode(), nodeDOs.size());

        // 4) 触发第一个节点（如果是 GENERATE）
        if (!nodeDOs.isEmpty()) {
            WorkflowNodeInstanceDO firstNode = nodeDOs.get(0);
            if (WorkflowConstants.NODE_TYPE_GENERATE == firstNode.getNodeType()) {
                tryGenerateNode(firstNode, instId, userId);
                engine.advanceInstance(instId);
            }
        }

        // 5) 返回详情（重新查一次拿最新状态）
        return getInstance(instId);
    }

    // =========================================================
    //  2. 查实例详情
    // =========================================================
    public WorkflowInstanceDetailVO getInstance(Long instanceId) {
        Long userId = currentUserId();
        WorkflowInstanceDO inst = instMapper.selectById(instanceId);
        if (inst == null || inst.getDeleted() != 0) {
            throw new BizException(ResultCode.WORKFLOW_INSTANCE_NOT_FOUND,
                "instance 不存在: " + instanceId);
        }
        // 隔离：private 实例只能 owner 看（V1 简化：admin 可看所有）
        String userType = safeGet(UserContext::getUserType);
        if (!"ADMIN".equalsIgnoreCase(userType) && !inst.getStartedBy().equals(userId)) {
            throw new BizException(ResultCode.NOVEL_PROJECT_ACCESS_DENIED,
                "无权访问该工作流实例: " + instanceId);
        }

        // 节点列表（按 seq ASC）
        List<WorkflowNodeInstanceDO> nodes = nodeMapper.selectList(
            new LambdaQueryWrapper<WorkflowNodeInstanceDO>()
                .eq(WorkflowNodeInstanceDO::getInstanceId, instanceId)
                .eq(WorkflowNodeInstanceDO::getDeleted, (short) 0)
                .orderByAsc(WorkflowNodeInstanceDO::getSeq));
        List<WorkflowNodeInstanceVO> nodeVOs = new ArrayList<>();
        for (WorkflowNodeInstanceDO n : nodes) {
            nodeVOs.add(toNodeInstanceVO(n, /*withChats*/ true));
        }

        // 全部 chat 消息（按时间 ASC）
        List<WorkflowNodeChatMessageDO> chats = chatMapper.selectList(
            new LambdaQueryWrapper<WorkflowNodeChatMessageDO>()
                .eq(WorkflowNodeChatMessageDO::getInstanceId, instanceId)
                .eq(WorkflowNodeChatMessageDO::getDeleted, (short) 0)
                .orderByAsc(WorkflowNodeChatMessageDO::getCreateTime));
        List<WorkflowNodeChatMessageVO> chatVOs = chats.stream().map(this::toChatVO).toList();

        return WorkflowInstanceDetailVO.builder()
            .id(inst.getId())
            .definitionId(inst.getDefinitionId())
            .definitionCode(inst.getDefinitionCode())
            .definitionVersion(inst.getDefinitionVersion())
            .projectId(inst.getProjectId())
            .name(inst.getName())
            .status(inst.getStatus())
            .currentNodeKey(inst.getCurrentNodeKey())
            .context(inst.getContext())
            .startedBy(inst.getStartedBy())
            .startedAt(toStr(inst.getStartedAt()))
            .finishedAt(toStr(inst.getFinishedAt()))
            .errorMessage(inst.getErrorMessage())
            .nodes(nodeVOs)
            .chats(chatVOs)
            .createTime(toStr(inst.getCreateTime()))
            .updateTime(toStr(inst.getUpdateTime()))
            .build();
    }

    // =========================================================
    //  3. 列出可见定义
    // =========================================================
    public List<WorkflowDefinitionVO> listDefinitions() {
        Long userId = currentUserId();
        List<WorkflowDefinitionDO> all = defMapper.selectList(
            new LambdaQueryWrapper<WorkflowDefinitionDO>()
                .eq(WorkflowDefinitionDO::getDeleted, (short) 0)
                .orderByAsc(WorkflowDefinitionDO::getStatus, WorkflowDefinitionDO::getCode));
        List<WorkflowDefinitionVO> result = new ArrayList<>();
        for (WorkflowDefinitionDO d : all) {
            if (WorkflowConstants.SCOPE_GLOBAL == d.getScopeType()
                    || (d.getOwnerUserId() != null && d.getOwnerUserId().equals(userId))) {
                result.add(toDefinitionVO(d));
            }
        }
        return result;
    }

    // =========================================================
    //  4. 节点评审
    // =========================================================
    @Transactional
    public WorkflowInstanceDetailVO reviewNode(Long nodeId, WorkflowReviewFormReq req) {
        Long userId = currentUserId();
        String userType = safeGet(UserContext::getUserType);

        WorkflowNodeInstanceDO node = nodeMapper.selectById(nodeId);
        if (node == null || node.getDeleted() != 0) {
            throw new BizException(ResultCode.WORKFLOW_NODE_NOT_FOUND, "节点不存在: " + nodeId);
        }
        // 校验 node 状态：AWAITING_REVIEW 才能评审
        if (WorkflowConstants.NODE_AWAITING_REVIEW != node.getStatus()) {
            throw new BizException(ResultCode.WORKFLOW_NODE_INVALID_STATE_FOR_REVIEW,
                "节点当前 status=" + node.getStatus() + "，不允许评审");
        }
        // 校验 instance 所有权（非 admin 仅 owner）
        WorkflowInstanceDO inst = instMapper.selectById(node.getInstanceId());
        if (inst == null || inst.getDeleted() != 0) {
            throw new BizException(ResultCode.WORKFLOW_INSTANCE_NOT_FOUND,
                "instance 不存在: " + node.getInstanceId());
        }
        if (!"ADMIN".equalsIgnoreCase(userType) && !inst.getStartedBy().equals(userId)) {
            throw new BizException(ResultCode.NOVEL_PROJECT_ACCESS_DENIED,
                "无权评审该节点: " + nodeId);
        }

        Short decision = req.getDecision();
        if (WorkflowConstants.DECISION_REQUEST_CHANGES == decision) {
            // V1 暂不支持 - 抛错引导用户用 chat 沟通
            throw new BizException(ResultCode.WORKFLOW_NODE_INVALID_STATE_FOR_REVIEW,
                "V1 暂不支持 REQUEST_CHANGES，请用 chat 沟通调整");
        }

        // 1) 写评审记录
        WorkflowNodeReviewDO r = new WorkflowNodeReviewDO();
        r.setNodeInstanceId(nodeId);
        r.setInstanceId(node.getInstanceId());
        r.setDecision(decision);
        r.setComment(req.getComment());
        r.setReviewerId(userId);
        r.setReviewerName(safeGet(UserContext::getUsername));
        r.setReviewedAt(OffsetDateTime.now());
        reviewMapper.insert(r);

        // 2) 更新 node 状态
        node.setFinishedAt(OffsetDateTime.now());
        if (WorkflowConstants.DECISION_APPROVED == decision) {
            node.setStatus(WorkflowConstants.NODE_APPROVED);
        } else {
            node.setStatus(WorkflowConstants.NODE_REJECTED);
        }
        nodeMapper.updateById(node);

        // 3) 推进 instance（找下一个节点；无则 COMPLETED）
        engine.advanceInstance(node.getInstanceId());

        log.info("[Workflow] review node={} decision={} reviewer={}", nodeId, decision, userId);
        return getInstance(node.getInstanceId());
    }

    // =========================================================
    //  5. 节点对话
    // =========================================================
    @Transactional
    public WorkflowInstanceDetailVO chatWithNode(Long nodeId, WorkflowChatFormReq req) {
        Long userId = currentUserId();
        String userType = safeGet(UserContext::getUserType);

        WorkflowNodeInstanceDO node = nodeMapper.selectById(nodeId);
        if (node == null || node.getDeleted() != 0) {
            throw new BizException(ResultCode.WORKFLOW_NODE_NOT_FOUND, "节点不存在: " + nodeId);
        }
        // 校验状态：GENERATE 节点 PENDING/RUNNING/AWAITING_REVIEW 都允许 chat
        short s = node.getStatus();
        boolean chatable = (s == WorkflowConstants.NODE_RUNNING
                || s == WorkflowConstants.NODE_AWAITING_REVIEW
                || s == WorkflowConstants.NODE_PENDING
                || s == WorkflowConstants.NODE_APPROVED);
        if (!chatable) {
            throw new BizException(ResultCode.WORKFLOW_NODE_INVALID_STATE_FOR_CHAT,
                "节点当前 status=" + s + "，不允许对话");
        }
        // 校验所有权
        WorkflowInstanceDO inst = instMapper.selectById(node.getInstanceId());
        if (inst == null || inst.getDeleted() != 0) {
            throw new BizException(ResultCode.WORKFLOW_INSTANCE_NOT_FOUND,
                "instance 不存在: " + node.getInstanceId());
        }
        if (!"ADMIN".equalsIgnoreCase(userType) && !inst.getStartedBy().equals(userId)) {
            throw new BizException(ResultCode.NOVEL_PROJECT_ACCESS_DENIED,
                "无权对话该节点: " + nodeId);
        }

        // 1) 写 USER 消息
        WorkflowNodeChatMessageDO userMsg = new WorkflowNodeChatMessageDO();
        userMsg.setNodeInstanceId(nodeId);
        userMsg.setInstanceId(node.getInstanceId());
        userMsg.setRole(WorkflowConstants.ROLE_USER);
        userMsg.setContent(req.getContent());
        chatMapper.insert(userMsg);

        // 2) 调 SkillEngine 拿 AI 回复（V1：用 novel.outline skill 演示）
        WorkflowEngine.AiChatResult aiResult;
        try {
            SkillRequest sr = SkillRequest.builder()
                .skillCode("novel.outline")
                .userInput(req.getContent())
                .userId(userId)
                .userType(userType)
                .build();
            SkillResponse aiResp = skillEngine.invoke(sr);
            aiResult = new WorkflowEngine.AiChatResult(aiResp.getContent(), null);
        } catch (Exception ex) {
            log.warn("[Workflow] AI 调用失败，写入 fallback 消息: {}", ex.getMessage());
            aiResult = new WorkflowEngine.AiChatResult(
                "[AI fallback] " + WorkflowEngine.mockAiReply(req.getContent()),
                ex.getMessage());
        }

        // 3) 写 ASSISTANT 消息
        WorkflowNodeChatMessageDO aiMsg = new WorkflowNodeChatMessageDO();
        aiMsg.setNodeInstanceId(nodeId);
        aiMsg.setInstanceId(node.getInstanceId());
        aiMsg.setRole(WorkflowConstants.ROLE_ASSISTANT);
        aiMsg.setContent(aiResult.reply());
        chatMapper.insert(aiMsg);

        // 4) 第一次 chat → 节点进入 AWAITING_REVIEW（如果还是 PENDING）
        if (WorkflowConstants.NODE_PENDING == node.getStatus()
                || WorkflowConstants.NODE_RUNNING == node.getStatus()) {
            node.setStatus(WorkflowConstants.NODE_AWAITING_REVIEW);
            node.setOutput(aiResult.reply());
            nodeMapper.updateById(node);
            engine.advanceInstance(node.getInstanceId());
        }

        log.info("[Workflow] chat node={} user_len={} ai_len={}", nodeId,
            req.getContent() == null ? 0 : req.getContent().length(),
            aiResult.reply() == null ? 0 : aiResult.reply().length());
        return getInstance(node.getInstanceId());
    }

    // =========================================================
    //  内部：触发 GENERATE 节点 AI 生成
    // =========================================================
    private void tryGenerateNode(WorkflowNodeInstanceDO node, Long instId, Long userId) {
        node.setStatus(WorkflowConstants.NODE_RUNNING);
        node.setStartedAt(OffsetDateTime.now());
        nodeMapper.updateById(node);

        String aiOutput;
        try {
            // V1：用 hello-world skill 演示，input 是 context 摘要
            SkillRequest sr = SkillRequest.builder()
                .skillCode("novel.outline")
                .userInput("Workflow 自动生成节点 " + node.getNodeKey()
                    + " (instance=" + instId + ")")
                .userId(userId)
                .build();
            aiOutput = skillEngine.invoke(sr).getContent();
        } catch (Exception ex) {
            log.warn("[Workflow] AI 生成失败: {}", ex.getMessage());
            aiOutput = WorkflowEngine.mockAiReply("node " + node.getNodeKey());
        }

        node.setOutput(aiOutput);
        node.setStatus(WorkflowConstants.NODE_AWAITING_REVIEW);
        nodeMapper.updateById(node);

        // 写 ASSISTANT 系统消息
        WorkflowNodeChatMessageDO aiMsg = new WorkflowNodeChatMessageDO();
        aiMsg.setNodeInstanceId(node.getId());
        aiMsg.setInstanceId(instId);
        aiMsg.setRole(WorkflowConstants.ROLE_ASSISTANT);
        aiMsg.setContent(aiOutput);
        chatMapper.insert(aiMsg);
    }

    // =========================================================
    //  VO 转换
    // =========================================================
    private WorkflowDefinitionVO toDefinitionVO(WorkflowDefinitionDO d) {
        return WorkflowDefinitionVO.builder()
            .id(d.getId())
            .code(d.getCode())
            .name(d.getName())
            .defVersion(d.getDefVersion())
            .description(d.getDescription())
            .nodeConfig(d.getNodeConfig())
            .status(d.getStatus())
            .scopeType(d.getScopeType())
            .ownerUserId(d.getOwnerUserId())
            .createTime(toStr(d.getCreateTime()))
            .updateTime(toStr(d.getUpdateTime()))
            .build();
    }

    private WorkflowNodeInstanceVO toNodeInstanceVO(WorkflowNodeInstanceDO n, boolean withChats) {
        // 最新一条评审（按 reviewed_at DESC，取第 1 条）
        WorkflowNodeReviewVO latestReview = null;
        List<WorkflowNodeReviewDO> reviews = reviewMapper.selectList(
            new LambdaQueryWrapper<WorkflowNodeReviewDO>()
                .eq(WorkflowNodeReviewDO::getNodeInstanceId, n.getId())
                .eq(WorkflowNodeReviewDO::getDeleted, (short) 0)
                .orderByDesc(WorkflowNodeReviewDO::getReviewedAt)
                .last("LIMIT 1"));
        if (!reviews.isEmpty()) {
            latestReview = toReviewVO(reviews.get(0));
        }

        List<WorkflowNodeChatMessageVO> recentChats = List.of();
        if (withChats) {
            List<WorkflowNodeChatMessageDO> chats = chatMapper.selectList(
                new LambdaQueryWrapper<WorkflowNodeChatMessageDO>()
                    .eq(WorkflowNodeChatMessageDO::getNodeInstanceId, n.getId())
                    .eq(WorkflowNodeChatMessageDO::getDeleted, (short) 0)
                    .orderByAsc(WorkflowNodeChatMessageDO::getCreateTime));
            recentChats = chats.stream().map(this::toChatVO).toList();
        }

        return WorkflowNodeInstanceVO.builder()
            .id(n.getId())
            .instanceId(n.getInstanceId())
            .nodeKey(n.getNodeKey())
            .nodeType(n.getNodeType())
            .name(n.getName())
            .seq(n.getSeq())
            .status(n.getStatus())
            .input(n.getInput())
            .output(n.getOutput())
            .errorMessage(n.getErrorMessage())
            .startedAt(toStr(n.getStartedAt()))
            .finishedAt(toStr(n.getFinishedAt()))
            .latestReview(latestReview)
            .recentChats(recentChats)
            .build();
    }

    private WorkflowNodeReviewVO toReviewVO(WorkflowNodeReviewDO r) {
        return WorkflowNodeReviewVO.builder()
            .id(r.getId())
            .nodeInstanceId(r.getNodeInstanceId())
            .instanceId(r.getInstanceId())
            .decision(r.getDecision())
            .comment(r.getComment())
            .reviewerId(r.getReviewerId())
            .reviewerName(r.getReviewerName())
            .reviewedAt(toStr(r.getReviewedAt()))
            .build();
    }

    private WorkflowNodeChatMessageVO toChatVO(WorkflowNodeChatMessageDO c) {
        return WorkflowNodeChatMessageVO.builder()
            .id(c.getId())
            .nodeInstanceId(c.getNodeInstanceId())
            .instanceId(c.getInstanceId())
            .role(c.getRole())
            .content(c.getContent())
            .toolCalls(c.getToolCalls())
            .toolCallId(c.getToolCallId())
            .createTime(toStr(c.getCreateTime()))
            .build();
    }

    private String toStr(OffsetDateTime t) {
        return t == null ? null : t.toString();
    }

    private Long currentUserId() {
        return safeGet(UserContext::getUserId);
    }

    private <T> T safeGet(java.util.function.Supplier<T> supplier) {
        try {
            return supplier.get();
        } catch (Exception ignore) {
            return null;
        }
    }
}

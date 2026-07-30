package com.zzdzz.business.workflow.controller;

import com.zzdzz.business.workflow.api.form.WorkflowChatFormReq;
import com.zzdzz.business.workflow.api.form.WorkflowReviewFormReq;
import com.zzdzz.business.workflow.api.form.WorkflowStartFormReq;
import com.zzdzz.business.workflow.api.vo.WorkflowDefinitionVO;
import com.zzdzz.business.workflow.api.vo.WorkflowInstanceDetailVO;
import com.zzdzz.business.workflow.service.WorkflowService;
import com.zzdzz.common.result.Result;
import com.zzdzz.common.web.BaseController;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 工作流 Controller（P3 业务 2026-07-31）。
 *
 * <p>路径前缀：{@code /api/admin/workflow}（V1 阶段只用 admin 端点）
 * <p>V2 阶段按 userType 区分（/api/admin/... 和 /api/client/...）。
 *
 * <p>核心端点：
 * <ul>
 *   <li>{@code POST /api/admin/workflow/start} - 启动实例</li>
 *   <li>{@code GET /api/admin/workflow/definition} - 列出可见定义（GLOBAL ∪ PRIVATE own）</li>
 *   <li>{@code GET /api/admin/workflow/instance/{id}} - 实例详情</li>
 *   <li>{@code POST /api/admin/workflow/node/{id}/review} - 节点评审</li>
 *   <li>{@code POST /api/admin/workflow/node/{id}/chat} - 节点对话</li>
 * </ul>
 *
 * <p>继承 {@link BaseController}（2026-07-30 重构基建，强制规范）。
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/workflow")
@RequiredArgsConstructor
public class WorkflowController extends BaseController {

    private final WorkflowService service;

    /** 启动工作流实例（创建 instance + 节点实例 + 触发第一个 GENERATE 节点 AI 生成） */
    @PostMapping("/start")
    public Result<WorkflowInstanceDetailVO> start(@Valid @RequestBody WorkflowStartFormReq req) {
        log.info("[Workflow] start request: definitionCode={} user={}",
            req.getDefinitionCode(), currentUserId());
        return ok(service.start(req));
    }

    /** 列出当前用户可见的工作流定义（GLOBAL ∪ PRIVATE own） */
    @GetMapping("/definition")
    public Result<List<WorkflowDefinitionVO>> listDefinitions() {
        return ok(service.listDefinitions());
    }

    /** 查实例详情（含所有节点实例 + 各节点最近评审 + 所有 chats） */
    @GetMapping("/instance/{id}")
    public Result<WorkflowInstanceDetailVO> getInstance(@PathVariable Long id) {
        return ok(service.getInstance(id));
    }

    /** 节点评审（0=APPROVED→COMPLETED；1=REJECTED→REJECTED；2=REQUEST_CHANGES 暂未实现） */
    @PostMapping("/node/{id}/review")
    public Result<WorkflowInstanceDetailVO> reviewNode(
            @PathVariable("id") Long nodeId,
            @Valid @RequestBody WorkflowReviewFormReq req) {
        log.info("[Workflow] review nodeId={} decision={}", nodeId, req.getDecision());
        return ok(service.reviewNode(nodeId, req));
    }

    /** 节点对话（USER 消息 → SkillEngine AI 回复，都入库；节点 PENDING/RUNNING 时推进至 AWAITING_REVIEW） */
    @PostMapping("/node/{id}/chat")
    public Result<WorkflowInstanceDetailVO> chatWithNode(
            @PathVariable("id") Long nodeId,
            @Valid @RequestBody WorkflowChatFormReq req) {
        log.info("[Workflow] chat nodeId={} content_len={}", nodeId,
            req.getContent() == null ? 0 : req.getContent().length());
        return ok(service.chatWithNode(nodeId, req));
    }
}

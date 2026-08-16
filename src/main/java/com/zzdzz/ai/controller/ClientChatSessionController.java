package com.zzdzz.ai.controller;

import com.zzdzz.ai.api.form.ChatSessionCreateFormReq;
import com.zzdzz.ai.api.vo.ChatSessionListItemVO;
import com.zzdzz.ai.api.vo.ChatSessionVO;
import com.zzdzz.ai.service.ChatSessionService;
import com.zzdzz.common.annotation.RequiresPermission;
import com.zzdzz.common.result.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Client 端 - ChatSession CRUD（P3 Day 3 client-ui 持久化，2026-07-29）。
 *
 * <p>路径前缀 {@code /api/client/ai/chat/session}。
 *
 * <p>端点：
 * <ul>
 *   <li>POST   /            → create（创建新会话）</li>
 *   <li>GET    /            → list（侧边栏：当前用户最近 100 条）</li>
 *   <li>GET    /{id}        → detail</li>
 *   <li>DELETE /{id}        → soft delete</li>
 * </ul>
 *
 * <p>权限：{@code novel:my-ai-chat:invoke}（AI 对话实验室入口权限，init-140 §1 已绑给 USER/VIP）。
 */
@RestController
@RequestMapping("/api/client/ai/chat/session")
@RequiredArgsConstructor
public class ClientChatSessionController {

    private final ChatSessionService chatSessionService;

    @PostMapping
    @RequiresPermission("novel:my-ai-chat:invoke")
    public Result<ChatSessionVO> create(@Valid @RequestBody ChatSessionCreateFormReq req) {
        return Result.success(chatSessionService.create(req));
    }

    @GetMapping
    @RequiresPermission("novel:my-ai-chat:invoke")
    public Result<List<ChatSessionListItemVO>> list() {
        return Result.success(chatSessionService.list());
    }

    @GetMapping("/{id}")
    @RequiresPermission("novel:my-ai-chat:invoke")
    public Result<ChatSessionVO> detail(@PathVariable Long id) {
        return Result.success(chatSessionService.detail(id));
    }

    @DeleteMapping("/{id}")
    @RequiresPermission("novel:my-ai-chat:invoke")
    public Result<Void> delete(@PathVariable Long id) {
        chatSessionService.delete(id);
        return Result.success(null);
    }
}
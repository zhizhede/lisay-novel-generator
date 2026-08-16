package com.zzdzz.ai.controller;

import com.zzdzz.ai.api.form.ChatMessageCreateFormReq;
import com.zzdzz.ai.api.vo.ChatMessageVO;
import com.zzdzz.ai.service.ChatMessageService;
import com.zzdzz.common.annotation.RequiresPermission;
import com.zzdzz.common.result.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Client 端 - ChatMessage CRUD（P3 Day 3 client-ui 持久化，2026-07-29）。
 *
 * <p>路径前缀 {@code /api/client/ai/chat/message}。
 *
 * <p>端点：
 * <ul>
 *   <li>POST  /append       → 追加任意 role 消息（user/assistant/tool）</li>
 *   <li>GET   /{sessionId}  → 列出某会话的所有消息（按时间序）</li>
 * </ul>
 *
 * <p>注意：assistant 消息由 {@link ClientChatController#invoke} 内部自动 append，
 * 前端通常不需要手动调用 POST /append（除非要存 tool 消息）。
 */
@RestController
@RequestMapping("/api/client/ai/chat/message")
@RequiredArgsConstructor
public class ClientChatMessageController {

    private final ChatMessageService chatMessageService;

    @PostMapping("/append")
    @RequiresPermission("novel:my-ai-chat:invoke")
    public Result<ChatMessageVO> append(@Valid @RequestBody ChatMessageCreateFormReq req) {
        return Result.success(chatMessageService.append(req));
    }

    @GetMapping("/{sessionId}")
    @RequiresPermission("novel:my-ai-chat:invoke")
    public Result<List<ChatMessageVO>> list(@PathVariable Long sessionId) {
        return Result.success(chatMessageService.list(sessionId));
    }
}
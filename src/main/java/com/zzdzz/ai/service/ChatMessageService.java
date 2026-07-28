package com.zzdzz.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.zzdzz.ai.api.form.ChatMessageCreateFormReq;
import com.zzdzz.ai.api.vo.ChatMessageVO;
import com.zzdzz.ai.persistence.entity.ChatMessageDO;
import com.zzdzz.ai.persistence.entity.ChatSessionDO;
import com.zzdzz.ai.persistence.mapper.ChatMessageMapper;
import com.zzdzz.ai.persistence.mapper.ChatSessionMapper;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.stream.Collectors;

/**
 * ChatMessage 服务（P3 Day 3 client-ui 持久化，2026-07-29）。
 *
 * <p>3 端点：append / list / saveAssistant（内部用）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChatMessageService {

    private final ChatMessageMapper messageMapper;
    private final ChatSessionMapper sessionMapper;
    private final ChatSessionService chatSessionService;

    @Transactional
    public ChatMessageVO append(ChatMessageCreateFormReq req) {
        Long uid = requireUserId();
        // 校验 session 归属
        ChatSessionDO s = sessionMapper.selectById(req.getSessionId());
        if (s == null || !s.getUserId().equals(uid)) {
            throw new BizException(ResultCode.DATA_NOT_FOUND);
        }
        ChatMessageDO m = new ChatMessageDO();
        m.setSessionId(req.getSessionId());
        m.setRole(req.getRole());
        m.setContent(req.getContent());
        m.setToolName(req.getToolName());
        m.setToolCallId(req.getToolCallId());
        m.setToolCalls(req.getToolCalls());
        // createdBy / updatedBy 由 MetaObjectHandler 自动填充
        messageMapper.insert(m);

        // 更新 session 统计
        chatSessionService.bumpLastMessage(req.getSessionId(),
                "user".equals(req.getRole()) ? req.getContent() : null);

        return toVO(m);
    }

    /** 内部使用：保存 assistant 响应（含 tokens 等元数据）。 */
    @Transactional
    public ChatMessageVO saveAssistant(Long sessionId, String content,
                                          String usedModel, Integer promptTokens,
                                          Integer completionTokens, Integer totalTokens,
                                          Integer latencyMs, String finishReason) {
        Long uid = requireUserId();
        ChatSessionDO s = sessionMapper.selectById(sessionId);
        if (s == null || !s.getUserId().equals(uid)) {
            throw new BizException(ResultCode.DATA_NOT_FOUND);
        }
        ChatMessageDO m = new ChatMessageDO();
        m.setSessionId(sessionId);
        m.setRole("assistant");
        m.setContent(content);
        m.setUsedModel(usedModel);
        m.setPromptTokens(promptTokens);
        m.setCompletionTokens(completionTokens);
        m.setTotalTokens(totalTokens);
        m.setLatencyMs(latencyMs);
        m.setFinishReason(finishReason);
        messageMapper.insert(m);

        chatSessionService.bumpLastMessage(sessionId, null);
        return toVO(m);
    }

    public List<ChatMessageVO> list(Long sessionId) {
        Long uid = requireUserId();
        ChatSessionDO s = sessionMapper.selectById(sessionId);
        if (s == null || !s.getUserId().equals(uid)) {
            throw new BizException(ResultCode.DATA_NOT_FOUND);
        }
        QueryWrapper<ChatMessageDO> w = new QueryWrapper<>();
        w.eq("session_id", sessionId).eq("deleted", 0)
                .orderByAsc("create_time");
        return messageMapper.selectList(w).stream().map(this::toVO).collect(Collectors.toList());
    }

    private Long requireUserId() {
        Long uid = UserContext.getUserId();
        if (uid == null) throw new BizException(ResultCode.UNAUTHORIZED);
        return uid;
    }

    private ChatMessageVO toVO(ChatMessageDO m) {
        return ChatMessageVO.builder()
                .id(m.getId())
                .sessionId(m.getSessionId())
                .role(m.getRole())
                .content(m.getContent())
                .toolName(m.getToolName())
                .toolCalls(m.getToolCalls())
                .usedModel(m.getUsedModel())
                .totalTokens(m.getTotalTokens())
                .latencyMs(m.getLatencyMs())
                .finishReason(m.getFinishReason())
                .errorMessage(m.getErrorMessage())
                .createTime(m.getCreateTime())
                .build();
    }
}
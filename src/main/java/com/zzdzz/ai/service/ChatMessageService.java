package com.zzdzz.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.zzdzz.ai.api.form.ChatMessageCreateFormReq;
import com.zzdzz.ai.api.vo.ChatMessageVO;
import com.zzdzz.ai.persistence.entity.ChatMessageDO;
import com.zzdzz.ai.persistence.entity.ChatSessionDO;
import com.zzdzz.ai.persistence.mapper.ChatMessageMapper;
import com.zzdzz.ai.persistence.mapper.ChatSessionMapper;
import com.zzdzz.common.cache.redis.annotation.RedisCacheEvict;
import com.zzdzz.common.cache.redis.annotation.RedisCacheable;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

/**
 * ChatMessage 服务（P3 Day 3 client-ui 持久化；P3 V2 cache-aside + 延迟双删注解驱动，2026-07-30）。
 *
 * <p><b>缓存策略</b>（项目级原则）：
 * <ul>
 *   <li>读路径 {@link #listRecentMessages}：{@code @RedisCacheable}，cache miss → DB → 回填</li>
 *   <li>写路径 {@link #appendInternal} / {@link #saveAssistant}：{@code @RedisCacheEvict(delay=true)}，
 *       同步删 cache → 改 DB → 延迟 500ms 再删 cache（覆盖并发脏写窗口）</li>
 * </ul>
 *
 * <p><b>Key 设计</b>：{@code chat:recent:{uid}:{sessionId}}（uid 隔离 + sessionId 定位）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChatMessageService {

    /** 缓存命名空间（cacheName 末尾保留 ":" 让 SpEL 直接拼 uid）。 */
    public static final String CACHE_NAME = "chat:recent:";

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

    /**
     * 内部使用：保存用户消息（不需要 form req 包装，供 {@code ClientChatController.invoke} 直接调）。
     *
     * <p>写后通过 {@code @RedisCacheEvict}（同步删）触发缓存失效：
     * 下次 {@link #listRecentMessages} 调用会 cache miss → DB（包含新写的）→ 自动回填。
     *
     * <p><b>为什么不用 delay=true</b>：append 后立即会再次调 listRecentMessages 拿上下文，
     * 延迟双删会让 cache 永远空（延迟任务每次都会清空 cache），命中率归零。
     * 延迟双删（{@code delay=true}）只用于显式删除场景（删消息/删会话）以覆盖并发脏写。
     */
    @RedisCacheEvict(cacheName = CACHE_NAME, key = "#uid + ':' + #sessionId", delay = false)
    @Transactional
    public ChatMessageDO appendInternal(Long sessionId, String role, String content) {
        Long uid = requireUserId();
        ChatSessionDO s = sessionMapper.selectById(sessionId);
        if (s == null || !s.getUserId().equals(uid)) {
            throw new BizException(ResultCode.DATA_NOT_FOUND);
        }
        ChatMessageDO m = new ChatMessageDO();
        m.setSessionId(sessionId);
        m.setRole(role);
        m.setContent(content);
        messageMapper.insert(m);
        chatSessionService.bumpLastMessage(sessionId, "user".equals(role) ? content : null);
        return m;
    }

    /**
     * 内部使用：保存 assistant 响应（含 tokens 等元数据）。
     *
     * <p>写后通过 {@code @RedisCacheEvict}（同步删）触发缓存失效。
     * 延迟双删（{@code delay=true}）只用于显式删除场景。
     */
    @RedisCacheEvict(cacheName = CACHE_NAME, key = "#uid + ':' + #sessionId", delay = false)
    @Transactional
    public ChatMessageDO saveAssistant(Long sessionId, String content,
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
        return m;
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

    /**
     * 取最近 N 条历史消息（按时间升序）。仅 role in (user, assistant)。
     *
     * <p>供 {@code ClientChatController.invoke} 拼装 LLM 多轮上下文使用。
     * 不抛 BizException（调用方决定如何降级——无上下文模式单轮调用）。
     *
     * <p>缓存策略：{@code @RedisCacheable}，cache miss → 走本方法 DB 查询 → 自动回填 cache（TTL 1h）。
     *
     * @param sessionId session id
     * @param uid 当前用户 id（用于权限校验，无权则返回空列表）
     * @param limit 取最近多少条
     * @return 历史消息列表（升序：旧 → 新）
     */
    @RedisCacheable(
            cacheName = CACHE_NAME,
            key = "#uid + ':' + #sessionId",
            ttl = 3600,
            unless = "#result == null || #result.isEmpty()"
    )
    public List<ChatMessageDO> listRecentMessages(Long sessionId, Long uid, int limit) {
        if (sessionId == null || uid == null) return java.util.Collections.emptyList();
        ChatSessionDO s = sessionMapper.selectById(sessionId);
        if (s == null || !s.getUserId().equals(uid)) {
            return java.util.Collections.emptyList();  // 权限不通过 → 静默返回空
        }
        QueryWrapper<ChatMessageDO> w = new QueryWrapper<>();
        w.eq("session_id", sessionId).eq("deleted", 0)
                .in("role", "user", "assistant")
                .orderByDesc("create_time")
                .last("LIMIT " + limit);
        List<ChatMessageDO> desc = messageMapper.selectList(w);
        java.util.Collections.reverse(desc);  // 升序
        return desc;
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
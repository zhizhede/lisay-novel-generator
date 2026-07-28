package com.zzdzz.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.zzdzz.ai.api.form.ChatSessionCreateFormReq;
import com.zzdzz.ai.api.vo.ChatSessionListItemVO;
import com.zzdzz.ai.api.vo.ChatSessionVO;
import com.zzdzz.ai.persistence.entity.ChatSessionDO;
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
 * ChatSession 服务（P3 Day 3 client-ui 持久化，2026-07-29）。
 *
 * <p>5 端点：create / list / detail / delete + bumpLastMessage（内部用）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChatSessionService {

    private final ChatSessionMapper sessionMapper;

    @Transactional
    public ChatSessionVO create(ChatSessionCreateFormReq req) {
        Long uid = requireUserId();
        ChatSessionDO s = new ChatSessionDO();
        s.setUserId(uid);
        s.setUserType("CLIENT");
        s.setModelCode(req.getModelCode());
        s.setTitle(req.getTitle() == null || req.getTitle().isBlank() ? "新对话" : req.getTitle());
        s.setMessageCount(0);
        s.setLastMessageAt(OffsetDateTime.now());
        s.setStatus((short) 1);
        // createdBy / updatedBy / createTime / updateTime 由 MetaObjectHandler 自动填充
        sessionMapper.insert(s);
        return toVO(s);
    }

    public List<ChatSessionListItemVO> list() {
        Long uid = requireUserId();
        QueryWrapper<ChatSessionDO> w = new QueryWrapper<>();
        w.eq("user_id", uid).eq("deleted", 0).eq("status", 1)
                .orderByDesc("last_message_at").last("LIMIT 100");
        return sessionMapper.selectList(w).stream().map(this::toListItem).collect(Collectors.toList());
    }

    public ChatSessionVO detail(Long sessionId) {
        Long uid = requireUserId();
        ChatSessionDO s = sessionMapper.selectById(sessionId);
        if (s == null || !s.getUserId().equals(uid)) {
            throw new BizException(ResultCode.DATA_NOT_FOUND);
        }
        return toVO(s);
    }

    @Transactional
    public void delete(Long sessionId) {
        Long uid = requireUserId();
        ChatSessionDO s = sessionMapper.selectById(sessionId);
        if (s == null || !s.getUserId().equals(uid)) {
            throw new BizException(ResultCode.DATA_NOT_FOUND);
        }
        // 走 MyBatis-Plus 软删除（logic-delete-field: deleted）
        s.setStatus((short) 0);
        sessionMapper.updateById(s);
        sessionMapper.deleteById(sessionId);
    }

    /** 内部使用：append message 后调用，更新 session 统计。 */
    @Transactional
    public void bumpLastMessage(Long sessionId, String firstUserMsg) {
        Long uid = requireUserId();
        ChatSessionDO s = sessionMapper.selectById(sessionId);
        if (s == null || !s.getUserId().equals(uid)) return;
        s.setLastMessageAt(OffsetDateTime.now());
        s.setMessageCount(s.getMessageCount() + 1);
        // 自动取标题（首条 user 消息前 20 字符）
        if ((s.getTitle() == null || s.getTitle().equals("新对话")) && firstUserMsg != null) {
            s.setTitle(firstUserMsg.length() > 20 ? firstUserMsg.substring(0, 20) : firstUserMsg);
        }
        sessionMapper.updateById(s);
    }

    private Long requireUserId() {
        Long uid = UserContext.getUserId();
        if (uid == null) throw new BizException(ResultCode.UNAUTHORIZED);
        return uid;
    }

    private ChatSessionVO toVO(ChatSessionDO s) {
        return ChatSessionVO.builder()
                .id(s.getId())
                .title(s.getTitle())
                .summary(s.getSummary())
                .modelCode(s.getModelCode())
                .messageCount(s.getMessageCount())
                .lastMessageAt(s.getLastMessageAt())
                .status(s.getStatus())
                .createTime(s.getCreateTime())
                .build();
    }

    private ChatSessionListItemVO toListItem(ChatSessionDO s) {
        return ChatSessionListItemVO.builder()
                .id(s.getId())
                .title(s.getTitle())
                .modelCode(s.getModelCode())
                .messageCount(s.getMessageCount())
                .lastMessageAt(s.getLastMessageAt())
                .build();
    }
}
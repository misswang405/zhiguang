package com.tongji.chat.service.impl;

import com.tongji.chat.mapper.ConversationMemberMapper;
import com.tongji.chat.model.ConversationMember;
import com.tongji.chat.service.ChatAccessService;
import com.tongji.common.exception.BusinessException;
import com.tongji.common.exception.ErrorCode;
import com.tongji.user.domain.User;
import com.tongji.user.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 复用成员与账号查询，集中处理创建会话、发送消息和上传图片前的访问校验。 */
@Service
@RequiredArgsConstructor
public class ChatAccessServiceImpl implements ChatAccessService {
    private final ConversationMemberMapper members;
    private final UserMapper users;

    @Override
    public ConversationMember member(long conversationId, long userId) {
        ConversationMember member = members.find(conversationId, userId);
        if (member == null) {
            throw new BusinessException(ErrorCode.DM_CONVERSATION_NOT_FOUND);
        }
        return member;
    }

    @Override
    public void recipient(long userId, long recipientId) {
        User peer = users.findById(recipientId);
        if (peer == null) {
            throw new BusinessException(ErrorCode.DM_PEER_NOT_FOUND);
        }
        // 禁用表按账号记录限制，任一方显式禁用都应阻止新的发送。
        if (members.countDisabledAccounts(userId, recipientId) > 0) {
            throw new BusinessException(ErrorCode.DM_PEER_UNAVAILABLE);
        }
    }
}

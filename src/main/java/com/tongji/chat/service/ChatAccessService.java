package com.tongji.chat.service;

import com.tongji.chat.model.ConversationMember;

/** 统一校验私信成员身份和双方账号的私信可用状态。 */
public interface ChatAccessService {
    /** 按会话和用户查找有效成员。无成员记录时按会话不存在处理，避免暴露他人会话。 */
    ConversationMember member(long conversationId, long userId);

    /** 检查接收人是否存在以及双方是否被禁用私信。此检查不替代会话成员校验。 */
    void recipient(long userId, long recipientId);
}

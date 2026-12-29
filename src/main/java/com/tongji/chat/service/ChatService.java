package com.tongji.chat.service;

import com.tongji.chat.api.dto.ChatConversationCreatedResponse;
import com.tongji.chat.api.dto.ChatConversationPageResponse;
import com.tongji.chat.api.dto.ChatConversationResponse;
import com.tongji.chat.api.dto.ChatMessagePageResponse;
import com.tongji.chat.api.dto.ChatReadResponse;
import com.tongji.chat.api.dto.ChatSendMessageResponse;
import com.tongji.chat.api.dto.ChatUnreadSummaryResponse;
import com.tongji.chat.api.dto.ChatWsTicketResponse;
import com.tongji.chat.api.dto.SendMessageRequest;

import java.time.Instant;

/** 单聊业务入口。userId 表示当前认证用户，客户端不能代替其他成员发送或标记已读。 */
public interface ChatService {
    /**
     * 按双方用户 ID 获取唯一会话，并在首次创建时建立双方的成员记录。
     *
     * @param userId 当前用户 ID
     * @param peerUserId 对端用户 ID
     * @return 当前用户视角的会话及新建标记
     */
    ChatConversationCreatedResponse getOrCreateConversation(long userId, long peerUserId);
    /**
     * 按最近消息时间和会话 ID 倒序查询有消息的会话。
     *
     * @param userId 当前用户 ID
     * @param cursor 上页返回的游标，首页传 null
     * @param limit 每页数量，范围 1 至 50
     * @return 会话列表及下一页游标，末页游标为空
     */
    ChatConversationPageResponse listConversations(long userId, String cursor, int limit);
    /** 按成员身份读取会话摘要，包含双方已读位置和最近一条消息。 */
    ChatConversationResponse getConversation(long userId, long conversationId);
    /** 查询会话详情。opened 为 true 时额外统计打开次数，读取详情不会推进已读位置。 */
    ChatConversationResponse getConversation(long userId, long conversationId, boolean opened);
    /** 签发一次性连接票据。expiresAt 取自登录凭证，限制连接授权的有效期。 */
    ChatWsTicketResponse issueWsTicket(long userId, Instant expiresAt);
    /**
     * 查询历史消息或补齐断线期间的消息，返回结果均按会话内序号升序排列。
     *
     * @param userId 当前用户 ID
     * @param conversationId 目标会话 ID
     * @param before 向前查询的消息 ID，不包含该条
     * @param after 向后查询的消息 ID，0 表示从头开始，与 before 互斥
     * @param limit 历史查询最多 50 条，向后补齐最多 200 条
     * @return 消息列表和对应方向的续查游标
     */
    ChatMessagePageResponse listMessages(long userId, long conversationId, Long before, Long after, int limit);
    /**
     * 发送文本或图片消息。相同客户端标识、相同内容的重试返回首次保存的消息。
     *
     * @param userId 当前发送人 ID
     * @param request 会话、客户端消息标识、消息类型及相应内容
     * @return 已持久化的消息及是否命中重复请求
     * @throws com.tongji.common.exception.BusinessException 权限不足、参数错误、幂等冲突或触发限流
     */
    ChatSendMessageResponse sendMessage(long userId, SendMessageRequest request);
    /**
     * 将已读位置推进到指定消息，迟到的旧回执不会导致位置回退。
     *
     * @param userId 当前阅读者 ID
     * @param conversationId 所属会话 ID
     * @param messageId 已看到的最后一条消息 ID
     * @return 确认后的已读位置、会话未读数和用户总未读数
     */
    ChatReadResponse markRead(long userId, long conversationId, long messageId);
    /** 仅汇总有效成员记录，分别统计未读消息数与存在未读的会话数。 */
    ChatUnreadSummaryResponse unreadSummary(long userId);
}

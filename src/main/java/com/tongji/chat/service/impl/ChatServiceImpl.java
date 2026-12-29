package com.tongji.chat.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tongji.chat.api.dto.ChatConversationCreatedResponse;
import com.tongji.chat.api.dto.ChatConversationPageResponse;
import com.tongji.chat.api.dto.ChatConversationResponse;
import com.tongji.chat.api.dto.ChatLastMessageResponse;
import com.tongji.chat.api.dto.ChatMessagePageResponse;
import com.tongji.chat.api.dto.ChatMessageResponse;
import com.tongji.chat.api.dto.ChatPeerResponse;
import com.tongji.chat.api.dto.ChatReadResponse;
import com.tongji.chat.api.dto.ChatSendMessageResponse;
import com.tongji.chat.api.dto.ChatUnreadSummaryResponse;
import com.tongji.chat.api.dto.ChatWsTicketResponse;
import com.tongji.chat.api.dto.SendMessageRequest;
import com.tongji.chat.event.ChatOutboxWriter;
import com.tongji.chat.event.DmMessageCreatedEvent;
import com.tongji.chat.mapper.ConversationMapper;
import com.tongji.chat.mapper.ConversationMemberMapper;
import com.tongji.chat.mapper.MessageMapper;
import com.tongji.chat.metrics.ChatMetrics;
import com.tongji.chat.model.Conversation;
import com.tongji.chat.model.ConversationMember;
import com.tongji.chat.model.ConversationView;
import com.tongji.chat.model.Message;
import com.tongji.chat.realtime.RedisPushSubscriber;
import com.tongji.chat.realtime.WsTicketStore;
import com.tongji.chat.service.ChatAccessService;
import com.tongji.chat.service.ChatMediaService;
import com.tongji.chat.ratelimit.ChatSendLimiter;
import com.tongji.chat.service.ChatService;
import com.tongji.common.exception.BusinessException;
import com.tongji.common.exception.ErrorCode;
import com.tongji.knowpost.id.SnowflakeIdGenerator;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** 协调会话、成员、消息和事件写入。会话行锁串行化同一会话的发送与已读更新。 */
@Service
@RequiredArgsConstructor
public class ChatServiceImpl implements ChatService {
    private final ConversationMapper conversations;
    private final ConversationMemberMapper members;
    private final MessageMapper messages;
    private final SnowflakeIdGenerator ids;
    private final TransactionTemplate transactions;
    private final ChatAccessService access;
    private final ChatSendLimiter limiter;
    private final ChatMediaService media;
    private final ChatOutboxWriter outbox;
    private final RedisPushSubscriber push;
    private final ObjectMapper json;
    private final ChatMetrics metrics;
    private final WsTicketStore tickets;

    @Override
    public ChatConversationCreatedResponse getOrCreateConversation(long userId, long peerUserId) {
        if (userId == peerUserId) {
            throw new BusinessException(ErrorCode.DM_SELF_CHAT_NOT_ALLOWED);
        }
        access.recipient(userId, peerUserId);
        // 双方按 ID 排序组成统一的唯一键，使双方互相发起时定位到同一条会话。
        long low = Math.min(userId, peerUserId);
        long high = Math.max(userId, peerUserId);
        Conversation conversation = conversations.findByPair(low, high);
        boolean created = false;
        if (conversation == null) {
            Instant now = Instant.now();
            Conversation candidate = Conversation.builder().id(ids.nextId()).userLowId(low).userHighId(high)
                    .createdAt(now).updatedAt(now).build();
            try {
                // 会话及两条成员记录必须一起提交，避免只有一方能读取新会话。
                transactions.executeWithoutResult(status -> {
                    conversations.insert(candidate);
                    insertMember(candidate.getId(), low, high, now);
                    insertMember(candidate.getId(), high, low, now);
                });
                conversation = candidate;
                created = true;
            } catch (DuplicateKeyException conflict) {
                // 并发创建可能由另一请求先提交。仅查到同一对用户的会话时才将冲突视为成功。
                conversation = conversations.findByPair(low, high);
                if (conversation == null) {
                    throw conflict;
                }
            }
        }
        return new ChatConversationCreatedResponse(getConversation(userId, conversation.getId()), created);
    }

    private void insertMember(long conversation, long user, long peer, Instant now) {
        members.insert(ConversationMember.builder().id(ids.nextId()).conversationId(conversation)
                .userId(user).peerUserId(peer).createdAt(now).updatedAt(now).build());
    }

    @Override
    public ChatConversationPageResponse listConversations(long userId, String cursor, int limit) {
        requireLimit(limit, 50);
        Instant at = null;
        Long id = null;
        if (cursor != null) {
            try {
                String[] parts = cursor.split("_", -1);
                if (parts.length != 2 || !cursor.matches("[0-9]{1,16}_[1-9][0-9]{0,18}")) {
                    throw new NumberFormatException();
                }
                at = Instant.ofEpochMilli(Long.parseLong(parts[0]));
                id = Long.parseLong(parts[1]);
                if (at.isAfter(Instant.parse("9999-12-31T00:00:00Z"))) {
                    throw new NumberFormatException();
                }
            } catch (NumberFormatException invalid) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "会话游标无效");
            }
        }
        // 多取一条判断是否还有下一页。游标取自实际返回的末条，避免跳过探测行。
        List<ConversationView> rows = members.listByUser(userId, at, id, limit + 1);
        String next = null;
        if (rows.size() > limit) {
            rows = rows.subList(0, limit);
            ConversationView last = rows.getLast();
            next = last.getLastMessageAt().toEpochMilli() + "_" + last.getConversationId();
        }
        return new ChatConversationPageResponse(rows.stream().map(this::conversationResponse).toList(), next);
    }

    @Override
    public ChatWsTicketResponse issueWsTicket(long userId, Instant expiresAt) {
        return tickets.issue(userId, expiresAt);
    }

    @Override
    public ChatConversationResponse getConversation(long userId, long conversationId, boolean opened) {
        ChatConversationResponse result = getConversation(userId, conversationId);
        if (opened) {
            metrics.opened();
        }
        return result;
    }

    @Override
    public ChatConversationResponse getConversation(long userId, long conversationId) {
        ConversationView view = members.view(conversationId, userId);
        if (view == null) {
            throw new BusinessException(ErrorCode.DM_CONVERSATION_NOT_FOUND);
        }
        return conversationResponse(view);
    }

    @Override
    public ChatMessagePageResponse listMessages(long userId, long conversationId, Long before, Long after, int limit) {
        access.member(conversationId, userId);
        requireLimit(limit, after == null ? 50 : 200);
        if (before != null && after != null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "历史和增量游标不能同时传入");
        }
        // 消息 ID 只用于定位，会话内序号决定先后顺序。历史页倒序取最近的记录，再翻转供展示。
        List<Message> rows = after == null
                ? messages.pageBefore(conversationId, before == null ? null : position(conversationId, before).getSeq(), limit + 1)
                : messages.pageAfter(conversationId, after == 0 ? 0 : position(conversationId, after).getSeq(), limit + 1);
        boolean more = rows.size() > limit;
        List<Message> page = new ArrayList<>(rows.subList(0, Math.min(limit, rows.size())));
        if (after == null) {
            Collections.reverse(page);
        }
        String nextBefore = more && after == null ? page.getFirst().getId().toString() : null;
        String nextAfter = more && after != null ? page.getLast().getId().toString() : null;
        return new ChatMessagePageResponse(page.stream().map(this::messageResponse).toList(), more, nextBefore, nextAfter);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ChatSendMessageResponse sendMessage(long userId, SendMessageRequest request) {
        long conversationId = request.conversationId();
        Conversation conversation = lockForMember(conversationId, userId);
        long recipient = conversation.getUserLowId() == userId ? conversation.getUserHighId() : conversation.getUserLowId();
        validate(request);
        // 先识别已落库的重试，再扣发送额度和绑定媒体。相同标识携带不同内容属于冲突。
        Message saved = messages.findByClientMsgId(conversationId, userId, request.clientMsgId());
        if (saved != null) {
            if (!Objects.equals(saved.getMsgType(), request.type()) || !Objects.equals(saved.getContent(), request.content())
                    || !Objects.equals(saved.getMediaId(), request.mediaId())) {
                throw new BusinessException(ErrorCode.DM_IDEMPOTENCY_CONFLICT);
            }
            return new ChatSendMessageResponse(messageResponse(saved), true);
        }
        metrics.attempt(userId, conversationId, request.clientMsgId());
        access.member(conversationId, recipient);
        access.recipient(userId, recipient);
        limiter.reserve(userId);
        Map<String, Object> payload = request.mediaId() == null ? null
                : media.bind(conversationId, userId, request.clientMsgId(), request.mediaId());
        // 以数据库时钟为准。发生时钟回拨时保留上一条消息的时间，防止会话列表排序倒退。
        Instant now = Instant.ofEpochMilli(conversations.databaseTime());
        if (conversation.getLastMessageAt() != null && now.isBefore(conversation.getLastMessageAt())) {
            now = conversation.getLastMessageAt();
        }
        Message message = Message.builder().id(ids.nextId()).conversationId(conversationId)
                .seq(conversation.getLastMessageSeq() + 1).senderId(userId).receiverId(recipient)
                .clientMsgId(request.clientMsgId()).msgType(request.type()).content(request.content())
                .mediaId(request.mediaId()).payload(serialize(payload)).status(Message.STATUS_NORMAL).createdAt(now).build();
        messages.insert(message);
        conversations.updateLastMessage(conversationId, message.getId(), message.getSeq(), now);
        members.updateLastMessageAt(conversationId, now);
        members.incrementUnread(conversationId, recipient);
        // 事件与消息同事务持久化。实时通知放到提交后，避免客户端收到通知时还查不到消息。
        outbox.writeMessageCreated(message.getId(),
                new DmMessageCreatedEvent(conversationId, message.getId(), userId, recipient, now));
        ChatMessageResponse response = messageResponse(message);
        afterCommit(() -> {
            metrics.stored();
            push.publish(List.of(userId, recipient), "msg.new", response, Instant.now());
            push.publish(List.of(userId, recipient), "conversation.updated", Map.of("conversationId", response.conversationId()), null);
        });
        return new ChatSendMessageResponse(response, false);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ChatReadResponse markRead(long userId, long conversationId, long messageId) {
        lockForMember(conversationId, userId);
        ConversationMember member = access.member(conversationId, userId);
        Message seen = position(conversationId, messageId);
        int remaining = member.getUnreadCount();
        long seq = member.getLastReadSeq();
        Long confirmedId = member.getLastReadMessageId();
        // 不同设备的回执可能乱序。只扣除新覆盖区间内发给当前用户的消息，保留更晚的未读消息。
        if (seen.getSeq() > seq) {
            remaining -= messages.countRead(conversationId, userId, seq, seen.getSeq());
            seq = seen.getSeq();
            confirmedId = seen.getId();
            members.markRead(conversationId, userId, confirmedId, seq, remaining, Instant.now());
            Map<String, String> data = Map.of("conversationId", Long.toString(conversationId),
                    "readerId", Long.toString(userId), "lastReadMessageId", confirmedId.toString(),
                    "lastReadSequence", Long.toString(seq));
            afterCommit(() -> {
                metrics.read();
                push.publish(List.of(userId, member.getPeerUserId()), "msg.read", data, null);
                push.publish(List.of(userId), "conversation.updated", Map.of("conversationId", Long.toString(conversationId)), null);
            });
        }
        return new ChatReadResponse(string(confirmedId), seq == 0 ? null : Long.toString(seq), remaining,
                unreadSummary(userId).total());
    }

    @Override
    public ChatUnreadSummaryResponse unreadSummary(long userId) {
        return members.unreadSummary(userId);
    }

    private Conversation lockForMember(long conversationId, long userId) {
        Conversation conversation = conversations.lock(conversationId, userId);
        if (conversation == null) {
            throw new BusinessException(ErrorCode.DM_CONVERSATION_NOT_FOUND);
        }
        return conversation;
    }

    private Message position(long conversationId, long id) {
        Message message = messages.findById(conversationId, id);
        if (message == null) {
            throw new BusinessException(ErrorCode.DM_INVALID_MESSAGE_POSITION);
        }
        return message;
    }

    private void validate(SendMessageRequest request) {
        switch (request.type()) {
            case "text" -> {
                if (request.mediaId() != null) {
                    throw new BusinessException(ErrorCode.BAD_REQUEST);
                }
                String content = request.content();
                if (content == null || content.codePoints().allMatch(c -> Character.isWhitespace(c) || Character.isSpaceChar(c))) {
                    throw new BusinessException(ErrorCode.DM_EMPTY_MESSAGE);
                }
                if (content.codePointCount(0, content.length()) > 2000) {
                    throw new BusinessException(ErrorCode.DM_MESSAGE_TOO_LONG);
                }
            }
            case "image" -> {
                if (request.mediaId() == null || request.content() != null) {
                    throw new BusinessException(ErrorCode.BAD_REQUEST);
                }
            }
            default -> throw new BusinessException(ErrorCode.DM_UNSUPPORTED_TYPE);
        }
    }

    private void requireLimit(int limit, int max) {
        if (limit < 1 || limit > max) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "分页数量超出范围");
        }
    }

    private ChatConversationResponse conversationResponse(ConversationView row) {
        ChatLastMessageResponse last = row.getLastMessageId() == null ? null
                : new ChatLastMessageResponse(row.getLastMessageId().toString(), string(row.getLastSenderId()),
                        row.getLastType(), row.getPreview(), row.getLastMessageAt());
        ChatPeerResponse peer = new ChatPeerResponse(row.getPeerUserId().toString(),
                row.getNickname() == null ? "用户不可用" : row.getNickname(), row.getAvatar(), row.getZgId());
        return new ChatConversationResponse(row.getConversationId().toString(), peer, row.getUnreadCount(),
                string(row.getLastReadMessageId()), row.getLastReadSeq() == 0 ? null : Long.toString(row.getLastReadSeq()),
                string(row.getPeerLastReadMessageId()), row.getPeerLastReadSeq() == 0 ? null : Long.toString(row.getPeerLastReadSeq()),
                last, row.getLastMessageAt());
    }

    private ChatMessageResponse messageResponse(Message message) {
        Map<String, Object> metadata = null;
        // 旧图片的正文或载荷可能带公网地址。迁移前不下发旧链接，迁移后只返回媒体元数据。
        // 撤回后保留定位和排序信息，历史查询、增量补查与幂等重试共用这一出口。
        boolean visible = Integer.valueOf(Message.STATUS_NORMAL).equals(message.getStatus());
        boolean image = "image".equals(message.getMsgType());
        if (visible && message.getPayload() != null && (!image || message.getMediaId() != null)) {
            try {
                metadata = json.readValue(message.getPayload(), new TypeReference<>() {});
            } catch (JsonProcessingException invalid) {
                throw new IllegalStateException("Invalid stored chat metadata", invalid);
            }
        }
        return new ChatMessageResponse(message.getId().toString(), message.getConversationId().toString(),
                Long.toString(message.getSeq()), message.getSenderId().toString(), message.getReceiverId().toString(),
                message.getClientMsgId(), message.getMsgType(), visible && !image ? message.getContent() : null,
                metadata, visible ? "normal" : "withdrawn", message.getCreatedAt());
    }

    private String serialize(Map<String, Object> payload) {
        try {
            return payload == null ? null : json.writeValueAsString(payload);
        } catch (JsonProcessingException invalid) {
            throw new IllegalStateException("Cannot serialize chat metadata", invalid);
        }
    }

    private static String string(Long value) {
        return value == null ? null : value.toString();
    }

    /** 把依赖已提交数据的操作注册为事务回调，事务回滚时不执行。 */
    private void afterCommit(Runnable action) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }
}

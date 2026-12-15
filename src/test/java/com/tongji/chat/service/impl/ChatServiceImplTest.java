package com.tongji.chat.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tongji.chat.api.dto.ChatUnreadSummaryResponse;
import com.tongji.chat.api.dto.SendMessageRequest;
import com.tongji.chat.event.ChatOutboxWriter;
import com.tongji.chat.mapper.ConversationMapper;
import com.tongji.chat.mapper.ConversationMemberMapper;
import com.tongji.chat.mapper.MessageMapper;
import com.tongji.chat.metrics.ChatMetrics;
import com.tongji.chat.model.Conversation;
import com.tongji.chat.model.ConversationMember;
import com.tongji.chat.model.Message;
import com.tongji.chat.realtime.RedisPushSubscriber;
import com.tongji.chat.realtime.WsTicketStore;
import com.tongji.chat.service.ChatAccessService;
import com.tongji.chat.service.ChatMediaService;
import com.tongji.chat.ratelimit.ChatSendLimiter;
import com.tongji.knowpost.id.SnowflakeIdGenerator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ChatServiceImplTest {
    private final ConversationMapper conversations = mock(ConversationMapper.class);
    private final ConversationMemberMapper members = mock(ConversationMemberMapper.class);
    private final MessageMapper messages = mock(MessageMapper.class);
    private final ChatAccessService access = mock(ChatAccessService.class);
    private final ChatSendLimiter limiter = mock(ChatSendLimiter.class);
    private final ChatOutboxWriter outbox = mock(ChatOutboxWriter.class);
    private final ChatServiceImpl chat = new ChatServiceImpl(conversations, members, messages,
            mock(SnowflakeIdGenerator.class), mock(TransactionTemplate.class), access, limiter, mock(ChatMediaService.class),
            outbox, mock(RedisPushSubscriber.class), new ObjectMapper(), mock(ChatMetrics.class), mock(WsTicketStore.class));

    @AfterEach
    void clearTransaction() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void partialReadRetainsMessagesAfterTheReportedPosition() {
        TransactionSynchronizationManager.initSynchronization();
        when(conversations.lock(7, 10)).thenReturn(conversation());
        when(access.member(7, 10)).thenReturn(ConversationMember.builder()
                .userId(10L).peerUserId(20L).unreadCount(2).lastReadSeq(2).lastReadMessageId(900L).build());
        when(messages.findById(7, 850)).thenReturn(message(850, 3));
        when(messages.countRead(7, 10, 2, 3)).thenReturn(1);
        when(members.unreadSummary(10)).thenReturn(new ChatUnreadSummaryResponse(3, 2));

        var read = chat.markRead(10, 7, 850);

        assertThat(read.lastReadMessageId()).isEqualTo("850");
        assertThat(read.lastReadSequence()).isEqualTo("3");
        assertThat(read.unreadCount()).isEqualTo(1);
        assertThat(read.totalUnread()).isEqualTo(3);
        verify(members).markRead(eq(7L), eq(10L), eq(850L), eq(3L), eq(1), any(Instant.class));
    }

    @Test
    void savedMessageReplayDoesNotConsumeQuotaOrEmitAnotherEvent() {
        when(conversations.lock(7, 10)).thenReturn(conversation());
        when(messages.findByClientMsgId(7, 10, "client-id")).thenReturn(message(850, 3));

        var replay = chat.sendMessage(10, new SendMessageRequest(7L, "client-id", "text", "hello", null));

        assertThat(replay.duplicated()).isTrue();
        assertThat(replay.message().id()).isEqualTo("850");
        verifyNoInteractions(limiter, outbox, members);
    }

    @Test
    void historyUsesConversationSequenceEvenWhenIdsSortInTheOtherDirection() {
        when(messages.findById(7, 850)).thenReturn(message(850, 3));
        when(messages.pageBefore(7, 3L, 3)).thenReturn(List.of(message(900, 2), message(910, 1)));

        var history = chat.listMessages(10, 7, 850L, null, 2);

        assertThat(history.items()).extracting("id").containsExactly("910", "900");
        assertThat(history.hasMore()).isFalse();
    }

    @Test
    void historyDoesNotExposeLegacyImageLinks() {
        Message image = message(850, 3);
        image.setMsgType("image");
        image.setContent("https://example.org/legacy");
        image.setPayload("{\"url\":\"https://example.org/legacy\"}");
        when(messages.pageBefore(7, null, 3)).thenReturn(List.of(image));

        var result = chat.listMessages(10, 7, null, null, 2).items().getFirst();

        assertThat(result.content()).isNull();
        assertThat(result.payload()).isNull();
    }

    @Test
    void withdrawnTextStaysHiddenInHistoryAndOnReplay() {
        var withdrawn = message(850, 3);
        withdrawn.setStatus(2);
        when(messages.pageBefore(7, null, 3)).thenReturn(List.of(withdrawn));
        when(conversations.lock(7, 10)).thenReturn(conversation());
        when(messages.findByClientMsgId(7, 10, "client-id")).thenReturn(withdrawn);

        var history = chat.listMessages(10, 7, null, null, 2).items().getFirst();
        var replay = chat.sendMessage(10, new SendMessageRequest(7L, "client-id", "text", "hello", null));

        assertThat(history.id()).isEqualTo("850");
        assertThat(history.sequence()).isEqualTo("3");
        assertThat(history.status()).isEqualTo("withdrawn");
        assertThat(history.content()).isNull();
        assertThat(history.payload()).isNull();
        assertThat(replay.message()).isEqualTo(history);
        verifyNoInteractions(limiter, outbox);
    }

    @Test
    void withdrawnImageSkipsPayloadEvenWhenLegacyMetadataIsInvalid() {
        var image = message(850, 3);
        image.setStatus(2);
        image.setMsgType("image");
        image.setMediaId(12L);
        image.setPayload("invalid legacy JSON");
        when(messages.pageAfter(7, 0, 3)).thenReturn(List.of(image));

        var result = chat.listMessages(10, 7, null, 0L, 2).items().getFirst();

        assertThat(result.status()).isEqualTo("withdrawn");
        assertThat(result.content()).isNull();
        assertThat(result.payload()).isNull();
    }

    private Conversation conversation() {
        return Conversation.builder().id(7L).userLowId(10L).userHighId(20L).lastMessageSeq(5).build();
    }

    private Message message(long id, long sequence) {
        return Message.builder().id(id).conversationId(7L).seq(sequence).senderId(10L).receiverId(20L)
                .clientMsgId("client-id").msgType("text").content("hello").status(1).createdAt(Instant.EPOCH).build();
    }
}

package com.tongji.chat.service.impl;

import com.tongji.chat.config.ChatProperties;
import com.tongji.chat.mapper.ChatMediaMapper;
import com.tongji.chat.mapper.MessageMapper;
import com.tongji.chat.model.ConversationMember;
import com.tongji.chat.model.Message;
import com.tongji.chat.ratelimit.ChatSendLimiter;
import com.tongji.chat.service.ChatAccessService;
import com.tongji.chat.storage.ChatImageStorage;
import com.tongji.common.exception.BusinessException;
import com.tongji.common.exception.ErrorCode;
import com.tongji.knowpost.id.SnowflakeIdGenerator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class ChatMediaServiceImplTest {
    private final ChatAccessService access = mock(ChatAccessService.class);
    private final MessageMapper messages = mock(MessageMapper.class);
    private final ChatMediaMapper media = mock(ChatMediaMapper.class);
    private final RedissonClient redis = mock(RedissonClient.class);
    private final ChatImageStorage storage = mock(ChatImageStorage.class);
    private final ChatSendLimiter limiter = mock(ChatSendLimiter.class);
    private final ChatProperties properties = new ChatProperties();
    private final ChatMediaServiceImpl service = new ChatMediaServiceImpl(access, messages, media,
            mock(SnowflakeIdGenerator.class), redis, storage, limiter, properties, mock(TransactionTemplate.class));

    @Test
    void pendingQuotaRejectsBeforeDecodingAndReleasesLocks() throws InterruptedException {
        var user = mock(RLock.class);
        var upload = mock(RLock.class);
        when(access.member(7, 10)).thenReturn(ConversationMember.builder().peerUserId(20L).build());
        when(redis.getLock("dm:upload:user:10")).thenReturn(user);
        when(redis.getLock("dm:upload:7:10:id")).thenReturn(upload);
        when(user.tryLock()).thenReturn(true);
        when(upload.tryLock(5, TimeUnit.SECONDS)).thenReturn(true);
        when(media.countPending(10)).thenReturn(properties.getMedia().getMaxPending());

        assertThatThrownBy(() -> service.upload(7, 10, "id", 1, new ByteArrayInputStream(new byte[1])))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.DM_RATE_LIMITED);
        verify(limiter).reserveUpload(10);
        verify(user).unlock();
        verify(upload).unlock();
        verifyNoInteractions(storage);
    }

    @Test
    void migrationStopsBeforeWritingOnHashMismatch(@TempDir Path directory) throws IOException {
        when(storage.configured()).thenReturn(true);
        when(messages.legacyImages(0)).thenReturn(List.of(Message.builder().id(42L).build()));
        Files.writeString(directory.resolve("42.img"), "invalid");
        Files.writeString(directory.resolve("42.sha256"), "0".repeat(64));

        assertThatThrownBy(() -> service.migrateLegacyImages(directory))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("42");
        verifyNoInteractions(media, redis, limiter);
    }
}

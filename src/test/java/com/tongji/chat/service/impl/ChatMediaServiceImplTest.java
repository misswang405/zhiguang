package com.tongji.chat.service.impl;

import com.tongji.chat.config.ChatProperties;
import com.tongji.chat.mapper.ChatMediaMapper;
import com.tongji.chat.mapper.MessageMapper;
import com.tongji.chat.model.ChatMedia;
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

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.stream.LongStream;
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
    private final SnowflakeIdGenerator ids = mock(SnowflakeIdGenerator.class);
    private final ChatProperties properties = new ChatProperties();
    private final ChatMediaServiceImpl service = new ChatMediaServiceImpl(access, messages, media,
            ids, redis, storage, limiter, properties, mock(TransactionTemplate.class));

    private final RLock userLock = mock(RLock.class);
    private final RLock uploadLock = mock(RLock.class);

    private void prepareUpload() throws InterruptedException {
        when(access.member(7, 10)).thenReturn(ConversationMember.builder().peerUserId(20L).build());
        when(redis.getLock("dm:upload:user:10")).thenReturn(userLock);
        when(redis.getLock("dm:upload:7:10:id")).thenReturn(uploadLock);
        when(userLock.tryLock()).thenReturn(true);
        when(uploadLock.tryLock(5, TimeUnit.SECONDS)).thenReturn(true);
    }

    @Test
    void pendingQuotaRejectsBeforeDecodingAndReleasesLocks() throws InterruptedException {
        prepareUpload();
        when(storage.configured()).thenReturn(true);
        when(media.countPending(10)).thenReturn(properties.getMedia().getMaxPending());

        assertThatThrownBy(() -> service.upload(7, 10, "id", 1, new ByteArrayInputStream(new byte[1])))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.DM_RATE_LIMITED);
        verify(limiter).reserveUpload(10);
        verify(userLock).unlock();
        verify(uploadLock).unlock();
        verify(storage, never()).write(any(), any(), any());
    }

    @Test
    void withdrawnImageCannotBeDownloadedInEitherSize() {
        when(messages.findById(7, 850)).thenReturn(Message.builder()
                .msgType("image").status(2).mediaId(42L).build());
        for (String variant : List.of("original", "thumbnail")) {
            assertThatThrownBy(() -> service.read(7, 850, 10, variant))
                    .isInstanceOf(BusinessException.class)
                    .extracting("errorCode").isEqualTo(ErrorCode.DM_MEDIA_NOT_FOUND);
        }
        verifyNoInteractions(media, storage);
    }

    @Test
    void missingPrivateBucketDoesNotConsumePendingQuota() throws InterruptedException {
        prepareUpload();
        assertThatThrownBy(() -> service.upload(7, 10, "id", 1, new ByteArrayInputStream(new byte[1])))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.DM_STORAGE_UNAVAILABLE);
        verify(media, never()).insert(any());
        verifyNoInteractions(limiter);
    }

    @Test
    void partialWriteLeavesARecoverableRecordOutsidePendingQuota() throws Exception {
        prepareUpload();
        when(storage.configured()).thenReturn(true);
        when(ids.nextId()).thenReturn(42L);
        doThrow(new BusinessException(ErrorCode.DM_STORAGE_UNAVAILABLE)).when(storage).write(any(), any(), any());

        assertThatThrownBy(this::uploadImage).isInstanceOf(BusinessException.class);

        verify(media).insert(any());
        verify(media).markDeleting(42L);
        verify(media, never()).markReady(anyLong());
        verify(media, never()).deleteClaimed(anyLong());
    }

    @Test
    void failedReadyTransitionAlsoSchedulesCleanup() throws Exception {
        prepareUpload();
        when(storage.configured()).thenReturn(true);
        when(ids.nextId()).thenReturn(42L);
        when(media.markReady(42L)).thenReturn(0);
        assertThatThrownBy(this::uploadImage).isInstanceOf(BusinessException.class);
        verify(storage).write(any(), any(), any());
        verify(media).markDeleting(42L);
    }

    private void uploadImage() throws IOException {
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", output);
        service.upload(7, 10, "id", output.size(), new ByteArrayInputStream(output.toByteArray()));
    }

    @Test
    void fullPageOfFailedDeletesDoesNotStarveLaterRows() {
        when(storage.configured()).thenReturn(true);
        var lock = mock(RLock.class);
        when(redis.getLock(anyString())).thenReturn(lock);
        when(lock.tryLock()).thenReturn(true);
        Instant expired = Instant.EPOCH;
        var rows = LongStream.rangeClosed(1, 150).mapToObj(id -> ChatMedia.builder()
                .id(id).conversationId(7L).uploaderId(10L).clientMsgId("id-" + id)
                .state("deleting").expiresAt(expired).build()).toList();
        when(media.findExpired(null, 0, 100)).thenReturn(rows.subList(0, 100));
        when(media.findExpired(expired, 100, 100)).thenReturn(rows.subList(100, 150));
        when(media.findById(anyLong())).thenAnswer(call -> rows.get(call.getArgument(0, Long.class).intValue() - 1));
        doThrow(new IllegalStateException("OSS unavailable")).when(storage)
                .delete(argThat(row -> row.getId() <= 100));

        service.cleanup();

        verify(media, times(100)).deferCleanup(anyLong());
        verify(media, times(50)).deleteClaimed(anyLong());
        verify(media).deleteClaimed(150L);
        verify(media, never()).deleteClaimed(1L);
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

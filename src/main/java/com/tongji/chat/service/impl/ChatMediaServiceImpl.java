package com.tongji.chat.service.impl;

import com.tongji.chat.api.dto.ChatMediaResponse;
import com.tongji.chat.config.ChatProperties;
import com.tongji.chat.mapper.ChatMediaMapper;
import com.tongji.chat.mapper.MessageMapper;
import com.tongji.chat.model.ChatMedia;
import com.tongji.chat.model.Message;
import com.tongji.chat.ratelimit.ChatSendLimiter;
import com.tongji.chat.service.ChatAccessService;
import com.tongji.chat.service.ChatMediaService;
import com.tongji.chat.storage.ChatImageStorage;
import com.tongji.common.exception.BusinessException;
import com.tongji.common.exception.ErrorCode;
import com.tongji.knowpost.id.SnowflakeIdGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** 管理私信图片生命周期。临时对象写入后可绑定消息，只有已绑定的图片允许按消息读取。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChatMediaServiceImpl implements ChatMediaService {
    private static final int FILE_LIMIT = 10 * 1024 * 1024;
    private static final long PIXEL_LIMIT = 25_000_000L;
    private static final int CLEANUP_BATCH_SIZE = 100;
    private static final int MAX_CLEANUP_BATCHES = 5;
    private static final long CLEANUP_BUDGET_NANOS = TimeUnit.SECONDS.toNanos(30);
    private final ChatAccessService access;
    private final MessageMapper messages;
    private final ChatMediaMapper mediaMapper;
    private final SnowflakeIdGenerator ids;
    private final RedissonClient redis;
    private final ChatImageStorage storage;
    private final ChatSendLimiter limiter;
    private final ChatProperties properties;
    private final TransactionTemplate transactions;

    @Override
    public Upload upload(long conversation, long user, String clientId, long size, InputStream file) {
        long peer = access.member(conversation, user).getPeerUserId();
        if (size > FILE_LIMIT) {
            throw new BusinessException(ErrorCode.DM_MEDIA_TOO_LARGE);
        }
        // 同一用户跨会话串行上传，防止多个请求同时通过待发送数量检查。
        RLock userLock = redis.getLock("dm:upload:user:" + user);
        if (!userLock.tryLock()) {
            throw new BusinessException(ErrorCode.DM_RATE_LIMITED);
        }
        try {
            return storeImage(conversation, user, clientId, readBytes(file), peer);
        } finally {
            userLock.unlock();
        }
    }

    private byte[] readBytes(InputStream file) {
        byte[] bytes;
        try {
            // 额外读取一个字节判断实际内容是否超限，不依赖客户端声明的文件长度。
            bytes = file.readNBytes(FILE_LIMIT + 1);
        } catch (IOException invalid) {
            throw new BusinessException(ErrorCode.DM_MEDIA_INVALID);
        }
        if (bytes.length > FILE_LIMIT) {
            throw new BusinessException(ErrorCode.DM_MEDIA_TOO_LARGE);
        }
        return bytes;
    }

    /** 上传和离线迁移共用指纹校验、缩略图生成和存储逻辑。仅迁移已存在的历史消息时 peer 为空。 */
    private Upload storeImage(long conversation, long user, String clientId, byte[] bytes, Long peer) {
        String fingerprint = fingerprint(bytes);
        RLock lock = lock(conversation, user, clientId);
        acquire(lock);
        try {
            // 客户端标识定位同一次上传，指纹确保重试内容一致。已绑定或仍有效的图片可直接复用。
            ChatMedia old = mediaMapper.findByClientId(conversation, user, clientId);
            if (old != null && !old.getFingerprint().equals(fingerprint)) {
                throw new BusinessException(ErrorCode.DM_IDEMPOTENCY_CONFLICT);
            }
            if (old != null && ("bound".equals(old.getState())
                    || ("ready".equals(old.getState()) && old.getExpiresAt().isAfter(Instant.now())))) {
                return new Upload(response(old), false);
            }

            // 允许命中已绑定的幂等重试，但配置无效时绝不插入新的临时记录。
            if (!storage.configured()) {
                throw new BusinessException(ErrorCode.DM_STORAGE_UNAVAILABLE);
            }
            if (peer != null) {
                access.recipient(user, peer);
                limiter.reserveUpload(user);
                // 重试尚未过期的 uploading 记录时，它已经占用一个名额，替换时不重复计数。
                if (mediaMapper.countPending(user) >= properties.getMedia().getMaxPending()
                        && (old == null || !"uploading".equals(old.getState())
                        || !old.getExpiresAt().isAfter(Instant.now()))) {
                    throw new BusinessException(ErrorCode.DM_RATE_LIMITED);
                }
            }
            Image image = decode(bytes);
            if (old != null) {
                if (!discard(old)) {
                    throw new BusinessException(ErrorCode.DM_STORAGE_UNAVAILABLE);
                }
            }
            long mediaId = ids.nextId();
            String key = "dm/" + conversation + "/" + mediaId;
            Instant expires = Instant.now().plus(24, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MILLIS);
            ChatMedia row = ChatMedia.builder().id(mediaId).conversationId(conversation).uploaderId(user)
                    .clientMsgId(clientId).fingerprint(fingerprint).objectKey(key + "/original")
                    .thumbnailKey(key + "/thumbnail.png").contentType(image.type()).sizeBytes(bytes.length)
                    .width(image.width()).height(image.height()).state("uploading").expiresAt(expires).build();
            // 先记录两个对象键再写存储。写入中断时仍能定位残留对象，只有两者写完才标记 ready。
            mediaMapper.insert(row);
            try {
                storage.write(row, bytes, image.thumbnail());
                if (mediaMapper.markReady(mediaId) != 1) {
                    throw new BusinessException(ErrorCode.DM_STORAGE_UNAVAILABLE);
                }
            } catch (RuntimeException failure) {
                // 释放待发送名额，保留对象键供异步清理。条件更新不会误删已绑定的媒体。
                try {
                    mediaMapper.markDeleting(mediaId);
                } catch (RuntimeException compensationFailure) {
                    failure.addSuppressed(compensationFailure);
                    log.error("私信图片上传补偿失败，等待原始过期时间回收，媒体 ID {}", mediaId, compensationFailure);
                }
                throw failure;
            }
            return new Upload(response(row), true);
        } finally {
            lock.unlock();
        }
    }

    @Override
    public Map<String, Object> bind(long conversation, long user, String clientId, long mediaId) {
        // 条件更新同时验证归属、状态和过期时间。只有本次成功绑定一行才能继续写消息。
        int changed = mediaMapper.bind(mediaId, conversation, user, clientId);
        if (changed != 1) {
            throw new BusinessException(ErrorCode.DM_MEDIA_NOT_FOUND);
        }
        ChatMedia row = mediaMapper.findById(mediaId);
        return Map.of("mediaId", Long.toString(mediaId), "contentType", row.getContentType(),
                "sizeBytes", row.getSizeBytes(), "width", row.getWidth(), "height", row.getHeight());
    }

    @Override
    public Download read(long conversation, long messageId, long user, String variant) {
        access.member(conversation, user);
        boolean thumbnail = switch (variant) {
            case "thumbnail" -> true;
            case "original" -> false;
            default -> throw new BusinessException(ErrorCode.BAD_REQUEST, "图片参数不合法");
        };
        Message message = messages.findById(conversation, messageId);
        if (message == null || !Integer.valueOf(Message.STATUS_NORMAL).equals(message.getStatus())
                || !"image".equals(message.getMsgType()) || message.getMediaId() == null) {
            throw new BusinessException(ErrorCode.DM_MEDIA_NOT_FOUND);
        }
        ChatMedia row = mediaMapper.findById(message.getMediaId());
        if (row == null || !"bound".equals(row.getState()) || row.getConversationId() != conversation) {
            throw new BusinessException(ErrorCode.DM_MEDIA_NOT_FOUND);
        }

        String key = thumbnail ? row.getThumbnailKey() : row.getObjectKey();
        return new Download(thumbnail ? "image/png" : row.getContentType(), storage.read(key));
    }

    @Override
    public void migrateLegacyImages(Path directory) {
        if (!storage.configured() || !Files.isDirectory(directory)) {
            throw new IllegalStateException("请检查私信图片迁移目录和私有存储配置");
        }
        long after = 0;
        while (true) {
            // 按消息 ID 分批扫描，成功绑定后记录退出待迁移集合，重启时可跳过已完成的消息。
            var batch = messages.legacyImages(after);
            if (batch.isEmpty()) break;
            for (Message message : batch) {
                after = message.getId();
                try {
                    migrateImage(directory, message);
                } catch (IOException | RuntimeException failure) {
                    throw new IllegalStateException("私信图片迁移失败，消息 ID " + after, failure);
                }
            }
        }
        long invalid = messages.invalidImageCount();
        if (invalid != 0) {
            throw new IllegalStateException("私信图片关联校验未通过，异常记录数 " + invalid);
        }
        log.info("私信图片迁移和关联校验已完成");
    }

    /** 仅从本地目录读取原图和摘要，避免按历史消息中的外部地址下载文件。 */
    private void migrateImage(Path directory, Message message) throws IOException {
        String name = message.getId().toString();
        byte[] bytes;
        try (InputStream input = Files.newInputStream(directory.resolve(name + ".img"))) {
            bytes = readBytes(input);
        }
        String expected = Files.readString(directory.resolve(name + ".sha256")).trim();
        if (!fingerprint(bytes).equalsIgnoreCase(expected)) {
            throw new IllegalStateException("原图校验失败");
        }
        long conversation = message.getConversationId();
        long user = message.getSenderId();
        String clientId = message.getClientMsgId();
        Upload upload = storeImage(conversation, user, clientId, bytes, null);
        long mediaId = Long.parseLong(upload.image().mediaId());
        // 上传在事务外完成，绑定和消息回填在同一事务中提交。回填失败时媒体仍可重试或回收。
        transactions.executeWithoutResult(status -> {
            bind(conversation, user, clientId, mediaId);
            if (messages.migrateImage(message, mediaId) != 1) {
                throw new IllegalStateException("消息已变更，取消图片绑定");
            }
        });
    }

    /** 清理任务与上传共用同一把客户端消息锁。其他实例正在处理的记录留待下一轮。 */
    @Scheduled(fixedDelay = 600_000)
    @Override
    public void cleanup() {
        if (!storage.configured()) {
            return;
        }
        Instant after = null;
        long afterId = 0;
        long started = System.nanoTime();
        for (int batch = 0; batch < MAX_CLEANUP_BATCHES; batch++) {
            var rows = mediaMapper.findExpired(after, afterId, CLEANUP_BATCH_SIZE);
            for (ChatMedia row : rows) {
                // 按查询时的排序键推进，不因删除、退避或其他实例持锁而跳过下一批。
                if (System.nanoTime() - started >= CLEANUP_BUDGET_NANOS) {
                    return;
                }
                after = row.getExpiresAt();
                afterId = row.getId();
                try {
                    cleanupExpired(row);
                } catch (RuntimeException failure) {
                    log.warn("私信图片回收异常，媒体 ID {}", row.getId(), failure);
                }
            }
            if (rows.size() < CLEANUP_BATCH_SIZE) {
                return;
            }
        }
    }

    private void cleanupExpired(ChatMedia row) {
        RLock lock = lock(row.getConversationId(), row.getUploaderId(), row.getClientMsgId());
        if (!lock.tryLock()) {
            return;
        }
        try {
            // 重新核对任务快照，避免另一个实例刚安排退避后立即重复删除。
            ChatMedia current = mediaMapper.findById(row.getId());
            if (current != null && row.getExpiresAt().equals(current.getExpiresAt())) {
                discard(current);
            }
        } finally {
            lock.unlock();
        }
    }

    /** 先将未绑定记录更新为 deleting，再清理存储和数据库。若消息绑定已抢先完成，禁止删除。 */
    private boolean discard(ChatMedia row) {
        if (mediaMapper.markDeleting(row.getId()) == 0) {
            ChatMedia current = mediaMapper.findById(row.getId());
            if (current == null) {
                return true;
            }
            if (!"deleting".equals(current.getState())) {
                return false;
            }
        }
        try {
            storage.delete(row);
            mediaMapper.deleteClaimed(row.getId());
            return true;
        } catch (RuntimeException failure) {
            log.warn("私信图片删除失败，媒体 ID {}", row.getId(), failure);
            mediaMapper.deferCleanup(row.getId());
            return false;
        }
    }

    private ChatMediaResponse response(ChatMedia image) {
        return new ChatMediaResponse(image.getId().toString(), image.getContentType(), image.getSizeBytes(),
                image.getWidth(), image.getHeight(), image.getExpiresAt());
    }

    private RLock lock(long conversation, long user, String clientId) {
        return redis.getLock("dm:upload:" + conversation + ":" + user + ":" + clientId);
    }

    private void acquire(RLock lock) {
        try {
            if (lock.tryLock(5, TimeUnit.SECONDS)) {
                return;
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
        throw new BusinessException(ErrorCode.DM_STORAGE_UNAVAILABLE);
    }

    private String fingerprint(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException(unavailable);
        }
    }

    private Image decode(byte[] bytes) {
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new BusinessException(ErrorCode.DM_MEDIA_INVALID);
            }
            ImageReader reader = readers.next();
            try {
                return thumbnail(reader, input);
            } finally {
                reader.dispose();
            }
        } catch (IOException | IllegalArgumentException invalid) {
            throw new BusinessException(ErrorCode.DM_MEDIA_INVALID);
        }
    }

    /** 先校验原图尺寸再解码，限制解码内存开销。缩略图按原比例缩放，最长边不超过 480 像素。 */
    private Image thumbnail(ImageReader reader, MemoryCacheImageInputStream input) throws IOException {
        String type = switch (reader.getFormatName().toLowerCase(java.util.Locale.ROOT)) {
            case "jpg", "jpeg" -> "image/jpeg";
            case "png" -> "image/png";
            case "webp" -> "image/webp";
            default -> throw new BusinessException(ErrorCode.DM_MEDIA_INVALID);
        };
        reader.setInput(input, true, true);
        int width = reader.getWidth(0);
        int height = reader.getHeight(0);
        if (width < 1 || height < 1 || (long) width * height > PIXEL_LIMIT) {
            throw new BusinessException(ErrorCode.DM_MEDIA_INVALID);
        }
        BufferedImage source = reader.read(0);
        double scale = Math.min(1, 480.0 / Math.max(width, height));
        int w = Math.max(1, (int) Math.round(width * scale));
        int h = Math.max(1, (int) Math.round(height * scale));
        BufferedImage small = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        var graphics = small.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.drawImage(source, 0, 0, w, h, null);
        } finally {
            graphics.dispose();
        }
        var output = new ByteArrayOutputStream();
        ImageIO.write(small, "png", output);
        return new Image(type, width, height, output.toByteArray());
    }

    private record Image(String type, int width, int height, byte[] thumbnail) {}
}

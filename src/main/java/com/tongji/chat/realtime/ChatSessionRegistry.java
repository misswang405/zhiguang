package com.tongji.chat.realtime;

import com.tongji.chat.config.ChatProperties;
import com.tongji.chat.metrics.ChatMetrics;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;

import java.io.IOException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/** 维护本机连接。会话 ID 用于心跳和断开处理，用户 ID 用于向该用户的所有在线设备推送。 */
@Component
@RequiredArgsConstructor
public class ChatSessionRegistry {
    private final ConcurrentHashMap<String, Connection> sessions = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, ConcurrentHashMap<String, Connection>> byUser = new ConcurrentHashMap<>();
    private final ChatProperties properties;
    private final ChatMetrics metrics;

    /** 在同一临界区更新两份索引。重新注册同一连接 ID 时，先清除旧的用户映射。 */
    public synchronized void register(WsTicketStore.Grant grant, WebSocketSession session) {
        String id = session.getId();
        remove(id);
        Connection connection = new Connection(grant,
                new ConcurrentWebSocketSessionDecorator(session, 5000, 64 * 1024),
                new AtomicLong(System.currentTimeMillis()), new LinkedHashMap<>(), new AtomicBoolean());
        sessions.put(id, connection);
        byUser.computeIfAbsent(grant.userId(), ignored -> new ConcurrentHashMap<>()).put(id, connection);
    }

    public synchronized void remove(String id) {
        Connection connection = sessions.get(id);
        if (connection != null) unregister(connection);
    }

    /** 仅删除与传入连接相符的记录，避免旧连接的延迟关闭误删已替换的新连接。 */
    private synchronized boolean unregister(Connection connection) {
        String id = connection.session().getId();
        if (!sessions.remove(id, connection)) return false;
        long userId = connection.grant().userId();
        var connections = byUser.get(userId);
        connections.remove(id);
        if (connections.isEmpty()) byUser.remove(userId);
        return true;
    }

    public void touch(String id) {
        Connection connection = sessions.get(id);
        if (connection != null) {
            connection.lastPing().set(System.currentTimeMillis());
        }
    }

    public void send(String id, String event) {
        Connection connection = sessions.get(id);
        if (connection != null) {
            deliver(connection, event);
        }
    }

    /** 仅遍历目标用户的设备。提供回执标识时，先记下提交时间再发送，以便匹配心跳携带的投递样本。 */
    public void sendToUser(long userId, String event, String receiptId, Instant committedAt) {
        var connections = byUser.get(userId);
        if (connections == null) return;
        connections.values().forEach(connection -> {
            if (receiptId != null) remember(connection, receiptId, committedAt);
            deliver(connection, event);
        });
    }

    public void observe(String sessionId, String messageId, Instant receivedAt) {
        Connection connection = sessions.get(sessionId);
        if (connection == null) return;
        Instant committedAt;
        synchronized (connection.receipts()) {
            committedAt = connection.receipts().remove(messageId);
        }
        if (committedAt != null) metrics.receive(messageId, receivedAt.toEpochMilli() - committedAt.toEpochMilli());
    }

    public void recordReconnect(String sessionId) {
        Connection connection = sessions.get(sessionId);
        if (connection != null && connection.reconnectRecorded().compareAndSet(false, true)) metrics.reconnected();
    }

    /** 每条连接最多保留最近 128 条待确认的投递时间，防止长期不回报的客户端持续占用内存。 */
    private void remember(Connection connection, String messageId, Instant committedAt) {
        synchronized (connection.receipts()) {
            connection.receipts().put(messageId, committedAt);
            if (connection.receipts().size() > 128) {
                connection.receipts().pollFirstEntry();
            }
        }
    }

    private void deliver(Connection connection, String event) {
        if (!connection.grant().expiresAt().isAfter(Instant.now()) || !connection.session().isOpen()) {
            close(connection);
            return;
        }
        try {
            connection.session().sendMessage(new TextMessage(event));
        } catch (IOException | RuntimeException failure) {
            close(connection);
        }
    }

    /** 周期检查授权到期与心跳超时。关闭连接前先从两份索引移除，避免继续接收推送。 */
    @Scheduled(fixedDelay = 5000)
    public void expireIdle() {
        long oldestPing = System.currentTimeMillis() - 1000L * properties.getWs().getHeartbeatSeconds();
        Instant now = Instant.now();
        sessions.values().forEach(connection -> {
            if (!connection.grant().expiresAt().isAfter(now) || connection.lastPing().get() < oldestPing) {
                close(connection);
            }
        });
    }

    private void close(Connection connection) {
        if (unregister(connection)) {
            try {
                connection.session().close(CloseStatus.POLICY_VIOLATION);
            } catch (IOException ignored) {
                // The socket is already being released.
            }
        }
    }

    private record Connection(WsTicketStore.Grant grant, WebSocketSession session, AtomicLong lastPing,
                              LinkedHashMap<String, Instant> receipts, AtomicBoolean reconnectRecorded) {}
}

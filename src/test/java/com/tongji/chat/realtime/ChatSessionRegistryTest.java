package com.tongji.chat.realtime;

import com.tongji.chat.config.ChatProperties;
import com.tongji.chat.metrics.ChatMetrics;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ChatSessionRegistryTest {
    private final ChatSessionRegistry registry = new ChatSessionRegistry(new ChatProperties(), mock(ChatMetrics.class));

    @Test
    void deliversOnlyToActiveDevicesOfRecipient() throws IOException {
        var first = register("first", 1);
        var second = register("second", 1);
        var other = register("other", 2);
        registry.sendToUser(1, "one", null, null);
        registry.remove("first");
        registry.sendToUser(1, "two", null, null);
        registry.remove("second");
        registry.sendToUser(1, "three", null, null);

        verify(first).sendMessage(any());
        verify(second, times(2)).sendMessage(any());
        verify(other, never()).sendMessage(any());
    }

    private WebSocketSession register(String id, long user) {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getId()).thenReturn(id);
        when(session.isOpen()).thenReturn(true);
        registry.register(new WsTicketStore.Grant(user, Instant.now().plusSeconds(60)), session);
        return session;
    }
}

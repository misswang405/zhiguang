package com.tongji.chat.config;

import com.tongji.chat.realtime.ChatHandshakeInterceptor;
import com.tongji.chat.realtime.ChatWebSocketHandler;
import com.tongji.chat.realtime.RedisPushSubscriber;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.support.OriginHandshakeInterceptor;

import java.nio.charset.StandardCharsets;

/** 注册私信握手路径和来源限制，订阅跨实例推送频道，并启用心跳及媒体清理等定时任务。 */
@Configuration
@EnableWebSocket
@EnableScheduling
@EnableConfigurationProperties(ChatProperties.class)
@RequiredArgsConstructor
public class ChatWebSocketConfig implements WebSocketConfigurer {
    private final ChatWebSocketHandler handler;
    private final ChatHandshakeInterceptor handshake;
    private final ChatProperties properties;

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        var ws = properties.getWs();
        registry.addHandler(handler, ws.getPath())
                .addInterceptors(new OriginHandshakeInterceptor(ws.getAllowedOrigins()), handshake)
                .setAllowedOrigins(ws.getAllowedOrigins().toArray(String[]::new));
    }

    /** 每个实例都接收频道事件，随后只向本机持有的目标用户连接投递。 */
    @Bean
    RedisMessageListenerContainer chatRedisListener(RedisConnectionFactory factory, RedisPushSubscriber subscriber) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(factory);
        container.addMessageListener((message, pattern) ->
                        subscriber.onMessage(new String(message.getBody(), StandardCharsets.UTF_8)),
                new ChannelTopic(RedisPushSubscriber.CHANNEL));
        return container;
    }
}

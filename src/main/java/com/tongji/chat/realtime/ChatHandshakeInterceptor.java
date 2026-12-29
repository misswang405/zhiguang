package com.tongji.chat.realtime;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.Map;

/** 握手时一次性消费票据。仅把服务端确认的身份和授权截止时间传给连接处理器。 */
@Component
@RequiredArgsConstructor
public class ChatHandshakeInterceptor implements HandshakeInterceptor {
    static final String GRANT = "chatGrant";
    private final WsTicketStore tickets;

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                   WebSocketHandler handler, Map<String, Object> attributes) {
        String ticket = UriComponentsBuilder.fromUri(request.getURI()).build().getQueryParams().getFirst("ticket");
        WsTicketStore.Grant grant = tickets.consume(ticket);
        if (grant == null) {
            response.setStatusCode(HttpStatus.UNAUTHORIZED);
            return false;
        }
        // 连接建立后从会话属性取得授权信息，无需信任客户端帧中声明的用户身份。
        attributes.put(GRANT, grant);
        return true;
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                               WebSocketHandler handler, Exception exception) {
    }
}

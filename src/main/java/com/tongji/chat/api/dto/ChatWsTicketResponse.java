package com.tongji.chat.api.dto;

/**
 * 短时有效的 WebSocket 握手凭据。
 *
 * @param ticket 仅能消费一次的随机票据
 * @param expiresInSeconds 票据有效秒数，与连接授权时长分开计算
 * @param wsUrl 握手路径，客户端需附加 ticket 查询参数
 */
public record ChatWsTicketResponse(
        String ticket,
        int expiresInSeconds,
        String wsUrl
) {}

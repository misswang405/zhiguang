package com.tongji.chat.api.dto;

/**
 * 仅包含会话需要展示的用户资料，不返回手机号或邮箱。
 *
 * @param id 对端用户 ID
 * @param nickname 对端昵称
 * @param avatar 对端头像地址
 * @param zgId 对端用户的公开账号
 */
public record ChatPeerResponse(
        String id,
        String nickname,
        String avatar,
        String zgId
) {}

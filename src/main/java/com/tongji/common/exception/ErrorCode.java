package com.tongji.common.exception;

import lombok.Getter;

@Getter
public enum ErrorCode {
    IDENTIFIER_EXISTS("IDENTIFIER_EXISTS", "账号已存在"),
    IDENTIFIER_NOT_FOUND("IDENTIFIER_NOT_FOUND", "账号不存在"),
    ZGID_EXISTS("ZGID_EXISTS", "知光号已存在"),
    VERIFICATION_RATE_LIMIT("VERIFICATION_RATE_LIMIT", "验证码发送过于频繁"),
    VERIFICATION_DAILY_LIMIT("VERIFICATION_DAILY_LIMIT", "验证码发送次数超限"),
    VERIFICATION_NOT_FOUND("VERIFICATION_NOT_FOUND", "验证码不存在或已过期"),
    VERIFICATION_MISMATCH("VERIFICATION_MISMATCH", "验证码错误"),
    VERIFICATION_TOO_MANY_ATTEMPTS("VERIFICATION_TOO_MANY_ATTEMPTS", "验证码尝试次数过多"),
    INVALID_CREDENTIALS("INVALID_CREDENTIALS", "登录凭证错误"),
    PASSWORD_POLICY_VIOLATION("PASSWORD_POLICY_VIOLATION", "密码强度不足"),
    TERMS_NOT_ACCEPTED("TERMS_NOT_ACCEPTED", "请先同意服务条款"),
    REFRESH_TOKEN_INVALID("REFRESH_TOKEN_INVALID", "刷新令牌无效"),
    DM_PEER_NOT_FOUND("DM_PEER_NOT_FOUND", "对方用户不存在"),
    DM_SELF_CHAT_NOT_ALLOWED("DM_SELF_CHAT_NOT_ALLOWED", "不能给自己发私信"),
    DM_CONVERSATION_NOT_FOUND("DM_CONVERSATION_NOT_FOUND", "会话不存在"),
    DM_MESSAGE_TOO_LONG("DM_MESSAGE_TOO_LONG", "消息内容超长"),
    DM_UNSUPPORTED_TYPE("DM_UNSUPPORTED_TYPE", "不支持的消息类型"),
    DM_PEER_UNAVAILABLE("DM_PEER_UNAVAILABLE", "暂时无法向该用户发送私信"),
    DM_EMPTY_MESSAGE("DM_EMPTY_MESSAGE", "请输入消息"),
    DM_INVALID_MESSAGE_POSITION("DM_INVALID_MESSAGE_POSITION", "消息位置无效"),
    DM_IDEMPOTENCY_CONFLICT("DM_IDEMPOTENCY_CONFLICT", "发送内容已变更，请重新发送"),
    DM_MEDIA_NOT_FOUND("DM_MEDIA_NOT_FOUND", "图片不可用"),
    DM_MEDIA_INVALID("DM_MEDIA_INVALID", "图片格式或尺寸不受支持"),
    DM_MEDIA_TOO_LARGE("DM_MEDIA_TOO_LARGE", "图片不能超过 10 MB"),
    DM_STORAGE_UNAVAILABLE("DM_STORAGE_UNAVAILABLE", "图片服务暂时不可用，请稍后重试"),
    DM_RATE_LIMITED("DM_RATE_LIMITED", "发送过于频繁，请稍后再试"),
    BAD_REQUEST("BAD_REQUEST", "请求参数错误"),
    INTERNAL_ERROR("INTERNAL_ERROR", "服务器内部错误");

    private final String code;
    private final String defaultMessage;

    ErrorCode(String code, String defaultMessage) {
        this.code = code;
        this.defaultMessage = defaultMessage;
    }
}


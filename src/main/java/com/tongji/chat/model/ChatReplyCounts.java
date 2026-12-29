package com.tongji.chat.model;

/**
 * 首条消息发出后 24 小时内的回复统计。
 *
 * @param cohort 进入观察区间的首条消息数
 * @param completed 在规定时间内收到对端回复的会话数
 */
public record ChatReplyCounts(long cohort, long completed) {}

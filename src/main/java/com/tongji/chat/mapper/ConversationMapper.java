package com.tongji.chat.mapper;

import com.tongji.chat.model.Conversation;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.Instant;

/** 读写双方共享的会话主记录，成员各自的未读状态由成员表维护。 */
@Mapper
public interface ConversationMapper {
    int insert(Conversation conversation);
    Conversation findByPair(@Param("userLowId") long low, @Param("userHighId") long high);

    /** 在事务内检查当前用户的有效成员身份并锁定会话行，防止并发发送分配相同序号。 */
    @Select("""
            SELECT id, user_low_id AS userLowId, user_high_id AS userHighId,
                   last_message_seq AS lastMessageSeq, last_message_at AS lastMessageAt
            FROM dm_conversation c WHERE c.id = #{id}
              AND EXISTS (SELECT 1 FROM dm_conversation_member m
                          WHERE m.conversation_id = c.id AND m.user_id = #{user} AND m.status = 1)
            FOR UPDATE
            """)
    Conversation lock(@Param("id") long id, @Param("user") long user);

    /** 使用数据库时间作为跨实例共享的时间基准，返回 Unix 毫秒数。 */
    @Select("SELECT CAST(UNIX_TIMESTAMP(CURRENT_TIMESTAMP(3)) * 1000 AS UNSIGNED)")
    long databaseTime();

    int updateLastMessage(@Param("id") long id, @Param("lastMessageId") long messageId,
                          @Param("seq") long seq, @Param("at") Instant at);
}

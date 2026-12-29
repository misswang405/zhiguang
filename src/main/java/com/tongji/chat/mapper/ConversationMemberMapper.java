package com.tongji.chat.mapper;

import com.tongji.chat.api.dto.ChatUnreadSummaryResponse;
import com.tongji.chat.model.ConversationMember;
import com.tongji.chat.model.ConversationView;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;

/** 按用户维护会话可见性、已读位置和未读数，并联查对端资料用于列表展示。 */
@Mapper
public interface ConversationMemberMapper {
    int countDisabledAccounts(@Param("userId") long userId, @Param("recipientId") long recipientId);
    int insert(ConversationMember member);
    ConversationMember find(@Param("conversationId") long conversationId, @Param("userId") long userId);
    ConversationView view(@Param("conversationId") long conversationId, @Param("userId") long userId);
    /** at 与 cursorId 组成上一页末条的排序键。首页不传时间，按最近消息倒序读取。 */
    List<ConversationView> listByUser(@Param("userId") long userId, @Param("at") Instant at,
                                      @Param("cursorId") Long cursorId, @Param("limit") int limit);
    int incrementUnread(@Param("conversationId") long conversationId, @Param("userId") long userId);
    /** 把已读消息 ID、序号、时间与事务内算出的剩余未读数一起写回。 */
    int markRead(@Param("conversationId") long conversationId, @Param("userId") long userId,
                 @Param("messageId") long messageId, @Param("seq") long seq,
                 @Param("remaining") int remaining, @Param("at") Instant at);
    int updateLastMessageAt(@Param("conversationId") long conversationId, @Param("at") Instant at);
    ChatUnreadSummaryResponse unreadSummary(@Param("userId") long userId);
}

package com.tongji.chat.mapper;

import com.tongji.chat.model.ChatReplyCounts;
import com.tongji.chat.model.Message;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/** 通过消息 ID 定位记录，通过会话内序号查询上下文。发送前按会话、发送人和客户端标识去重。 */
@Mapper
public interface MessageMapper {
    ChatReplyCounts replyCounts();
    int insert(Message message);
    List<Message> legacyImages(@Param("after") long after);
    /** 仅当原消息仍未迁移且媒体归属匹配时更新，返回本次成功绑定的消息行数。 */
    int migrateImage(@Param("message") Message message, @Param("mediaId") long mediaId);
    long invalidImageCount();
    Message findById(@Param("conversationId") long conversationId, @Param("id") long id);
    Message findByClientMsgId(@Param("conversationId") long conversationId, @Param("senderId") long senderId,
                              @Param("clientMsgId") String clientMsgId);
    List<Message> pageBefore(@Param("conversationId") long conversationId, @Param("seq") Long seq,
                             @Param("limit") int limit);
    List<Message> pageAfter(@Param("conversationId") long conversationId, @Param("seq") long seq,
                            @Param("limit") int limit);
    /** 统计接收人在区间 (from, through] 中收到的消息数，用于推进已读位置。 */
    int countRead(@Param("conversationId") long conversationId, @Param("receiverId") long receiverId,
                  @Param("from") long from, @Param("through") long through);
}

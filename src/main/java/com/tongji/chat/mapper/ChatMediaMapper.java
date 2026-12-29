package com.tongji.chat.mapper;

import com.tongji.chat.model.ChatMedia;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;
import java.util.List;

/** 管理图片从上传到绑定或回收的状态转换。条件更新的影响行数用于判断是否取得处理权。 */
@Mapper
public interface ChatMediaMapper {
    ChatMedia findById(@Param("id") long id);
    ChatMedia findByClientId(@Param("conversation") long conversation, @Param("user") long user,
                             @Param("clientId") String clientId);
    int countPending(@Param("user") long user);
    void insert(ChatMedia media);
    int markReady(@Param("id") long id);
    /** 仅允许匹配上传人、会话和客户端标识的有效临时图片进入已绑定状态。 */
    int bind(@Param("id") long id, @Param("conversation") long conversation, @Param("user") long user,
             @Param("clientId") String clientId);
    /** 过期时间相同的记录以主键续查，避免失败的首批记录反复阻塞后续任务。 */
    List<ChatMedia> findExpired(@Param("after") Instant after, @Param("afterId") long afterId,
                                @Param("limit") int limit);
    int deferCleanup(@Param("id") long id);
    /** 抢占可回收记录，已完成绑定的图片不会被标记为删除中。 */
    int markDeleting(@Param("id") long id);
    int deleteClaimed(@Param("id") long id);
}

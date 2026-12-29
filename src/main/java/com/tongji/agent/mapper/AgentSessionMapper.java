package com.tongji.agent.mapper;

import com.tongji.agent.entity.AgentSession;
import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 所有读取和更新都带当前用户 ID，调用者无法只凭会话编号访问其他账号。 */
@Mapper
public interface AgentSessionMapper {
    void insert(AgentSession session);

    AgentSession find(@Param("user") long user, @Param("id") long id, @Param("lock") boolean lock);

    List<AgentSession> page(@Param("user") long user, @Param("time") Instant time,
                            @Param("before") long before, @Param("limit") int limit);

    void touch(@Param("user") long user, @Param("id") long id, @Param("title") String title);

    void remove(@Param("user") long user, @Param("id") long id);
}

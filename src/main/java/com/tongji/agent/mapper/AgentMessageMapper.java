package com.tongji.agent.mapper;

import com.tongji.agent.entity.AgentMessage;
import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 对话历史、幂等校验和任务状态的数据库入口。 */
@Mapper
public interface AgentMessageMapper {
    void insert(AgentMessage message);

    AgentMessage byRequest(@Param("user") long user, @Param("request") String request,
                           @Param("role") String role);

    boolean busy(@Param("user") long user, @Param("session") long session);

    List<AgentMessage> page(@Param("user") long user, @Param("session") long session,
                            @Param("before") Long before, @Param("limit") int limit);

    List<AgentMessage> context(@Param("user") long user, @Param("session") long session,
                               @Param("limit") int limit);

    int save(@Param("user") long user, @Param("request") String request, @Param("content") String content,
             @Param("status") String status, @Param("error") String error,
             @Param("input") Integer input, @Param("output") Integer output);

    int expire(@Param("before") Instant before);
}

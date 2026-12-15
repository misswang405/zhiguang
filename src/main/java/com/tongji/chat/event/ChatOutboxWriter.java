package com.tongji.chat.event;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tongji.relation.outbox.OutboxMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 在消息发送事务内写入事件表。序列化失败会抛出运行时异常，由事务回滚本次写入。 */
@Component
@RequiredArgsConstructor
public class ChatOutboxWriter {
    private final OutboxMapper outbox;
    private final ObjectMapper json;

    /** eventId 是事件主键，发送流程复用消息 ID，使事件可追溯到原消息。 */
    public void writeMessageCreated(long eventId, DmMessageCreatedEvent event) {
        try {
            outbox.insert(eventId, "dm_message", event.messageId(), "DmMessageCreated", json.writeValueAsString(event));
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Cannot serialize chat event", failure);
        }
    }
}

package com.tongji.agent;

import com.tongji.agent.api.*;
import com.tongji.agent.api.dto.AgentDtos.ChatRequest;
import com.tongji.agent.config.AgentProperties;
import com.tongji.agent.core.AgentRuntime;
import com.tongji.agent.exception.AgentException;
import com.tongji.agent.exception.AgentExceptionHandler;
import com.tongji.agent.mapper.*;
import com.tongji.agent.memory.AgentMemoryService;
import com.tongji.agent.service.*;
import com.tongji.agent.task.AgentTaskManager;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.*;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 只连接本进程的 H2 测试库，用真实的建表脚本和 MyBatis XML 检查接口。
 * 替换登录身份、限流和外部模型，测试不需要密钥，也不向真实模型发请求。
 */
class AgentApiTest {
    private static final String REQUEST = "b49ca76a-4572-42f7-9915-4b3e81d0ce46";
    private static final String BASE = "/api/v1/agent";
    private final AgentProperties properties = new AgentProperties(true,
            new AgentProperties.Model("test", "http://localhost", "test", 0.7, 100),
            new AgentProperties.Memory(10, 8000), new AgentProperties.Stream(15, 5),
            new AgentProperties.RateLimit(false, 20));
    private final AgentAccess access = mock(AgentAccess.class);
    private AgentSessionService sessions;
    private AgentTurnStore turns;
    private AgentMemoryService memory;
    private AgentTaskManager tasks;
    private AgentChatService chat;
    private TransactionTemplate transaction;

    @BeforeEach
    void database() throws Exception {
        var db = new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID()
                + ";MODE=MySQL;DB_CLOSE_DELAY=-1;NON_KEYWORDS=ROLE", "sa", "");
        new ResourceDatabasePopulator(new FileSystemResource("db/agent_schema.sql")).execute(db);
        var factory = new SqlSessionFactoryBean();
        factory.setDataSource(db);
        var config = new Configuration();
        config.setMapUnderscoreToCamelCase(true);
        factory.setConfiguration(config);
        factory.setMapperLocations(new ClassPathResource("mapper/AgentSessionMapper.xml"),
                new ClassPathResource("mapper/AgentMessageMapper.xml"));
        var sql = new SqlSessionTemplate(factory.getObject());
        var sessionMapper = sql.getMapper(AgentSessionMapper.class);
        var messageMapper = sql.getMapper(AgentMessageMapper.class);
        sessions = new AgentSessionService(sessionMapper, messageMapper);
        turns = new AgentTurnStore(sessions, sessionMapper, messageMapper);
        memory = new AgentMemoryService(messageMapper, properties);
        transaction = new TransactionTemplate(new DataSourceTransactionManager(db));
        when(access.user(any())).thenReturn(7L);
    }

    private MockMvc mvc(AgentRuntime runtime) {
        tasks = new AgentTaskManager(turns, memory, runtime, properties);
        chat = new AgentChatService(properties, sessions, turns, mock(AgentRateLimiter.class), tasks);
        return MockMvcBuilders.standaloneSetup(new AgentSessionController(access, sessions),
                        new AgentChatController(access, chat))
                .setControllerAdvice(new AgentExceptionHandler())
                .setCustomArgumentResolvers(new org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver())
                .build();
    }

    @AfterEach
    void cleanup() {
        if (tasks != null) tasks.shutdown();
    }

    @Test
    void chatHistoryAndOwnership() throws Exception {
        MockMvc client = mvc((history, question, emit, subscribe) -> {
            emit.accept("开头");
            emit.accept("与结尾");
            return new AgentRuntime.Usage(10, 5);
        });
        client.perform(post(BASE + "/sessions").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value("1"));
        assertThat(sessions.list(7, 20, null).items()).isEmpty();
        String body = """
                {"sessionId":"1","requestId":"%s","message":"缓存是什么"}
                """.formatted(REQUEST);
        var result = client.perform(post(BASE + "/chat/stream").contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM).content(body))
                .andExpect(request().asyncStarted()).andReturn();
        result.getAsyncResult(5000);
        String events = result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        writeFixture("agent-success.sse", events);
        assertThat(events).containsSubsequence("event:start", "event:delta", "开头", "event:delta", "与结尾", "event:done");
        client.perform(post(BASE + "/chat/stream").contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM).content(body))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AGENT_DUPLICATE_REQUEST"));
        client.perform(get(BASE + "/sessions")).andExpect(jsonPath("$.items[0].title").value("缓存是什么"));
        client.perform(get(BASE + "/sessions/1/messages")).andExpect(jsonPath("$.items[1].content").value("开头与结尾"));
        client.perform(post(BASE + "/tasks/" + REQUEST + "/stop")).andExpect(jsonPath("$.status").value("completed"));
        when(access.user(any())).thenReturn(8L);
        client.perform(get(BASE + "/sessions/1/messages")).andExpect(status().isNotFound());
        client.perform(post(BASE + "/tasks/" + REQUEST + "/stop")).andExpect(status().isNotFound());
        client.perform(delete(BASE + "/sessions/1")).andExpect(status().isNotFound());
        when(access.user(any())).thenReturn(7L);
        client.perform(delete(BASE + "/sessions/1")).andExpect(status().isNoContent());
        client.perform(get(BASE + "/sessions/1/messages")).andExpect(status().isNotFound());
    }

    @Test
    void stopCancelsSubscriptionAndKeepsPartialText() throws Exception {
        var ready = new CountDownLatch(1);
        var disposed = new AtomicBoolean();
        mvc((history, question, emit, subscribe) -> {
            subscribe.accept(() -> disposed.set(true));
            emit.accept("片段");
            ready.countDown();
            try {
                Thread.sleep(10000);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            emit.accept("迟到的字");
            return null;
        });
        sessions.create(7);
        chat.stream(7, new ChatRequest("1", REQUEST, "问题"));
        assertThat(ready.await(4, TimeUnit.SECONDS)).isTrue();
        assertThatThrownBy(() -> sessions.delete(7, 1)).hasMessageContaining("正在生成");
        assertThatThrownBy(() -> chat.stream(7, new ChatRequest("1", UUID.randomUUID().toString(), "并发提问")))
                .isInstanceOf(AgentException.class).hasMessageContaining("正在生成");
        assertThat(chat.stop(7, REQUEST).status()).isEqualTo("cancelled");
        assertThat(chat.stop(7, REQUEST).status()).isEqualTo("cancelled");
        assertThat(disposed).isTrue();
        assertThat(turns.answer(7, REQUEST).getContent()).isEqualTo("片段");
    }

    /** 过期任务不能永久锁死会话，也不能被很晚才到的完成事件改回成功。 */
    @Test
    void expiredTurnDoesNotBlockNewQuestionOrAcceptLateResult() {
        sessions.create(7);
        var old = turns.begin(7, 1, REQUEST, "旧问题", "test");
        turns.checkpoint(old, "已保存部分");
        turns.expire(java.time.Instant.now().plusSeconds(60));
        var next = turns.begin(7, 1, UUID.randomUUID().toString(), "新问题", "test");
        assertThat(turns.finish(old, "迟到内容", "completed", null, null, null)).isEqualTo("failed");
        assertThat(turns.answer(7, REQUEST).getContent()).isEqualTo("已保存部分");
        assertThat(memory.load(next)).isEmpty();
    }

    @Test
    void paginationAndMemoryOnlyIncludeCompletedPairs() {
        sessions.create(7);
        for (String state : List.of("completed", "failed", "cancelled")) {
            var turn = transaction.execute(tx -> turns.begin(7, 1, UUID.randomUUID().toString(), state, "test"));
            turns.finish(turn, "回答", state, null, null, null);
        }
        var next = turns.begin(7, 1, REQUEST, "追问", "test");
        assertThat(memory.load(next)).extracting("content").containsExactly("completed", "回答");
        var latest = sessions.history(7, 1, 2, null);
        assertThat(latest.items()).extracting("id").containsExactly("7", "8");
        assertThat(sessions.history(7, 1, 2, latest.nextCursor()).items()).extracting("id").containsExactly("5", "6");
        assertThatThrownBy(() -> sessions.list(7, 0, null)).isInstanceOf(AgentException.class);
        assertThatThrownBy(() -> sessions.history(7, 1, 10, "!")).isInstanceOf(AgentException.class);
        assertThatThrownBy(() -> turns.checkDuplicate(7, 1, REQUEST, "新问题")).hasMessageContaining("编号已使用");
    }

    /** 将 MockMvc 实际产生的事件留在 target 下，便于前端解析器做协议回归。 */
    private void writeFixture(String file, String events) throws java.io.IOException {
        java.nio.file.Files.writeString(java.nio.file.Path.of("target", file), events);
    }

    @Test
    void streamFailureIsTerminalAndDoesNotBecomeModelContext() throws Exception {
        var client = mvc((history, question, emit, subscribe) -> {
            emit.accept("部分内容");
            throw new IllegalStateException("模拟供应商异常，不应输出到浏览器");
        });
        sessions.create(7);
        var result = client.perform(post(BASE + "/chat/stream").contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .content("""
                                {"sessionId":"1","requestId":"%s","message":"测试失败"}
                                """.formatted(REQUEST)))
                .andExpect(request().asyncStarted()).andReturn();
        result.getAsyncResult(5000);
        String events = result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(events).containsSubsequence("event:start", "event:delta", "event:error")
                .doesNotContain("event:done", "模拟供应商异常");
        writeFixture("agent-failure.sse", events);
        assertThat(turns.answer(7, REQUEST).getStatus()).isEqualTo("failed");
        var next = turns.begin(7, 1, UUID.randomUUID().toString(), "继续", "test");
        assertThat(memory.load(next)).isEmpty();
    }

    @Test
    void sessionCursorAndFirstMessageTitle() {
        for (int i = 1; i <= 3; i++) {
            sessions.create(7);
            var turn = turns.begin(7, i, UUID.randomUUID().toString(), "文".repeat(29) + "😊结束", "test");
            turns.finish(turn, "内容", "completed", null, null, null);
        }
        var first = sessions.list(7, 2, null);
        assertThat(first.items()).extracting("id").containsExactly("3", "2");
        assertThat(first.items().getFirst().title()).isEqualTo("文".repeat(29) + "😊");
        var last = sessions.list(7, 2, first.nextCursor());
        assertThat(last.items()).extracting("id").containsExactly("1");
        assertThat(last.nextCursor()).isNull();
    }

    @Test
    void validateTextByCodePoints() {
        assertThat(AgentIds.question("  " + "😊".repeat(4000))).hasSize(8000);
        assertThatThrownBy(() -> AgentIds.question("字".repeat(4001))).isInstanceOf(AgentException.class);
        assertThatThrownBy(() -> AgentIds.question("　\n ")).isInstanceOf(AgentException.class);
        assertThatThrownBy(() -> AgentIds.request("123")).isInstanceOf(AgentException.class);
    }
}

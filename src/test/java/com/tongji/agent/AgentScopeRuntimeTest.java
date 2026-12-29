package com.tongji.agent;

import com.sun.net.httpserver.HttpServer;
import com.tongji.agent.config.AgentProperties;
import com.tongji.agent.core.AgentFactory;
import com.tongji.agent.core.AgentScopeRuntime;
import com.tongji.agent.entity.AgentMessage;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 使用真实 AgentScope 客户端请求本机临时 HTTP 服务，不使用真实密钥。
 * 可发现 Maven 版本冲突、请求地址或消息角色错误，以及整段回答重复追加等问题。
 */
class AgentScopeRuntimeTest {
    @Test
    @Timeout(20)
    void realSdkWithLocalModel() throws Exception {
        var request = new AtomicReference<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                request.set(exchange.getRequestURI() + " " + new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                exchange.getResponseHeaders().set("Content-Type", "text/event-stream; charset=utf-8");
                exchange.sendResponseHeaders(200, 0);
                String events = """
                        data: {"id":"test","object":"chat.completion.chunk","created":1,"model":"deepseek-flash","choices":[{"index":0,"delta":{"role":"assistant","content":"你"},"finish_reason":null}]}

                        data: {"id":"test","object":"chat.completion.chunk","created":1,"model":"deepseek-flash","choices":[{"index":0,"delta":{"content":"好"},"finish_reason":null}]}

                        data: {"id":"test","object":"chat.completion.chunk","created":1,"model":"deepseek-flash","choices":[{"index":0,"delta":{},"finish_reason":"stop"}],"usage":{"prompt_tokens":30,"completion_tokens":2,"total_tokens":32}}

                        data: [DONE]

                        """;
                exchange.getResponseBody().write(events.getBytes(StandardCharsets.UTF_8));
            }
        });
        server.start();
        try {
            var config = new AgentProperties.Model("local-only", "http://127.0.0.1:" + server.getAddress().getPort(),
                    "deepseek-flash", 0.7, 256);
            var runtime = new AgentScopeRuntime(new AgentFactory(config));
            var question = new AgentMessage();
            question.setContent("previous-question");
            question.setRole("user");
            var answer = new AgentMessage();
            answer.setContent("previous-answer");
            answer.setRole("assistant");
            var content = new StringBuilder();
            runtime.run(List.of(question, answer), "new-question", content::append, handle -> {});
            assertThat(request.get()).contains("/chat/completions", "deepseek-flash")
                    .containsSubsequence("previous-question", "previous-answer", "new-question");
            assertThat(content.toString()).isEqualTo("你好");
        } finally {
            server.stop(0);
        }
    }
}

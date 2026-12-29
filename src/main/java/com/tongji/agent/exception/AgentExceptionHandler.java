package com.tongji.agent.exception;

import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** 仅接管 Agent 控制器。推流后的错误由 SSE 的 error 事件处理，不能再改 HTTP 状态码。 */
@Slf4j
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(basePackages = "com.tongji.agent.api")
public class AgentExceptionHandler {
    @ExceptionHandler(AgentException.class)
    public ResponseEntity<Map<String, String>> handle(AgentException ex) {
        return ResponseEntity.status(ex.status()).contentType(MediaType.APPLICATION_JSON)
                .header("Cache-Control", "private, no-store")
                .body(Map.of("code", ex.code(), "message", ex.getMessage()));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<Map<String, String>> invalid() {
        return handle(AgentException.invalid());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, String>> unexpected(Exception ex) {
        log.error("智能助手请求失败，异常类型为 {}", ex.getClass().getName());
        return handle(new AgentException(500, "INTERNAL_ERROR", "服务异常，请先核对会话历史"));
    }
}

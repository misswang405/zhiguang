package com.tongji.chat.api;

import com.tongji.chat.config.ChatProperties;
import com.tongji.common.exception.BusinessException;
import com.tongji.common.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import lombok.RequiredArgsConstructor;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

import java.util.Map;

/** 统一处理私信控制器的业务异常、参数校验和文件大小错误，保持错误码与 HTTP 状态一致。 */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = ChatController.class)
@RequiredArgsConstructor
public class ChatErrors {
    private final ChatProperties properties;

    @ExceptionHandler(BusinessException.class)
    ResponseEntity<Map<String, String>> business(BusinessException failure, HttpServletRequest request) {
        ErrorCode code = failure.getErrorCode();
        HttpStatus status = switch (code) {
            case DM_CONVERSATION_NOT_FOUND, DM_MEDIA_NOT_FOUND -> HttpStatus.NOT_FOUND;
            case DM_IDEMPOTENCY_CONFLICT -> HttpStatus.CONFLICT;
            case DM_MEDIA_TOO_LARGE -> HttpStatus.PAYLOAD_TOO_LARGE;
            case DM_RATE_LIMITED -> HttpStatus.TOO_MANY_REQUESTS;
            case DM_STORAGE_UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
            default -> HttpStatus.BAD_REQUEST;
        };
        var response = ResponseEntity.status(status).header(HttpHeaders.CACHE_CONTROL, "private, no-store");
        if (code == ErrorCode.DM_RATE_LIMITED) {
            // 上传和消息发送独立计数，重试提示采用对应的限流窗口。
            var window = request.getRequestURI().endsWith("/images")
                    ? properties.getMedia().getUploadWindow() : properties.getRateLimit().getWindow();
            response.header(HttpHeaders.RETRY_AFTER, Long.toString(Math.max(1, window.toSeconds())));
        }
        return response.body(Map.of("code", code.getCode(), "message", failure.getMessage()));
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, ConstraintViolationException.class,
            HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class, MissingServletRequestPartException.class})
    ResponseEntity<Map<String, String>> badRequest(HttpServletRequest request) {
        return business(new BusinessException(ErrorCode.BAD_REQUEST, "请求参数不合法"), request);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<Map<String, String>> tooLarge(HttpServletRequest request) {
        return business(new BusinessException(ErrorCode.DM_MEDIA_TOO_LARGE), request);
    }
}

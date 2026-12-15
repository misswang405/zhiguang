package com.tongji.chat.api;

import com.tongji.auth.token.JwtService;
import com.tongji.chat.api.dto.ChatConversationCreatedResponse;
import com.tongji.chat.api.dto.ChatConversationPageResponse;
import com.tongji.chat.api.dto.ChatConversationResponse;
import com.tongji.chat.api.dto.ChatMediaResponse;
import com.tongji.chat.api.dto.ChatMessagePageResponse;
import com.tongji.chat.api.dto.ChatReadResponse;
import com.tongji.chat.api.dto.ChatSendMessageResponse;
import com.tongji.chat.api.dto.ChatUnreadSummaryResponse;
import com.tongji.chat.api.dto.ChatWsTicketResponse;
import com.tongji.chat.api.dto.CreateConversationRequest;
import com.tongji.chat.api.dto.MarkReadRequest;
import com.tongji.chat.api.dto.SendMessageRequest;
import com.tongji.common.exception.BusinessException;
import com.tongji.common.exception.ErrorCode;
import java.io.IOException;
import com.tongji.chat.service.ChatMediaService;
import com.tongji.chat.service.ChatService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/** 单聊 HTTP 入口。当前用户从已验证的 JWT 提取，请求体只指定对端或目标资源。 */
@Validated
@RestController
@RequestMapping("/api/v1/chat")
@RequiredArgsConstructor
public class ChatController {
    private final ChatService chat;
    private final ChatMediaService media;
    private final JwtService jwtService;

    /** 对私信内容和图片禁用缓存，避免切换账号后复用旧响应。 */
    @ModelAttribute
    public void preventCaching(HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "private, no-store");
    }

    /** 根据对端用户 ID 获取或创建单聊，返回会话详情及本次是否新建。 */
    @PostMapping("/conversations")
    public ChatConversationCreatedResponse create(@AuthenticationPrincipal Jwt jwt,
                                                  @RequestBody @Valid CreateConversationRequest request) {
        return chat.getOrCreateConversation(user(jwt), request.peerUserId());
    }

    /** 按最近消息时间倒序取会话。首屏省略 cursor，后续原样传回上一页的 nextCursor。 */
    @GetMapping("/conversations")
    public ChatConversationPageResponse list(@AuthenticationPrincipal Jwt jwt,
                                             @RequestParam(defaultValue = "20") int limit,
                                             @RequestParam(required = false) String cursor) {
        return chat.listConversations(user(jwt), cursor, limit);
    }

    /** 查询成员视角的会话详情。实际打开会话时传 opened，后台刷新不重复统计打开次数。 */
    @GetMapping("/conversations/{conversationId}")
    public ChatConversationResponse detail(@AuthenticationPrincipal Jwt jwt, @PathVariable long conversationId,
                                           @RequestParam(defaultValue = "false") boolean opened) {
        return chat.getConversation(user(jwt), conversationId, opened);
    }

    /** 不传游标时读取最近消息。beforeMessageId 向前翻页，afterMessageId 向后补齐，两者互斥。 */
    @GetMapping("/conversations/{conversationId}/messages")
    public ChatMessagePageResponse messages(@AuthenticationPrincipal Jwt jwt, @PathVariable long conversationId,
                                            @RequestParam(defaultValue = "20") int limit,
                                            @RequestParam(required = false) Long beforeMessageId,
                                            @RequestParam(required = false) Long afterMessageId) {
        return chat.listMessages(user(jwt), conversationId, beforeMessageId, afterMessageId, limit);
    }

    /** 提交文本或已上传的图片。网络超时后可携带相同 clientMsgId 和内容重试。 */
    @PostMapping("/messages")
    public ChatSendMessageResponse send(@AuthenticationPrincipal Jwt jwt, @RequestBody @Valid SendMessageRequest request) {
        return chat.sendMessage(user(jwt), request);
    }

    /** 上报实际看到的最后一条消息，返回服务端确认的已读位置及剩余未读数。 */
    @PostMapping("/conversations/{conversationId}/read")
    public ChatReadResponse read(@AuthenticationPrincipal Jwt jwt, @PathVariable long conversationId,
                                 @RequestBody @Valid MarkReadRequest request) {
        return chat.markRead(user(jwt), conversationId, request.lastReadMessageId());
    }

    /** 汇总当前用户的未读消息数和有未读消息的会话数，供导航角标使用。 */
    @GetMapping("/unread-summary")
    public ChatUnreadSummaryResponse unread(@AuthenticationPrincipal Jwt jwt) {
        return chat.unreadSummary(user(jwt));
    }

    /** 接收图片和客户端消息标识。新上传返回 201，复用已有媒体返回 200，发送时沿用该标识。 */
    @PostMapping("/conversations/{conversationId}/images")
    public ResponseEntity<ChatMediaResponse> upload(@AuthenticationPrincipal Jwt jwt, @PathVariable long conversationId,
                                                    @RequestParam @NotBlank @Size(max = 64) String clientMsgId,
                                                    @RequestParam MultipartFile file) {
        try (var input = file.getInputStream()) {
            ChatMediaService.Upload result = media.upload(conversationId, user(jwt), clientMsgId, file.getSize(), input);
            return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.image());
        } catch (IOException invalid) {
            throw new BusinessException(ErrorCode.DM_MEDIA_INVALID);
        }
    }

    /** 按会话和消息校验访问权限，流式返回 thumbnail 缩略图或 original 原图。 */
    @GetMapping("/conversations/{conversationId}/messages/{messageId}/image")
    public ResponseEntity<StreamingResponseBody> image(@AuthenticationPrincipal Jwt jwt, @PathVariable long conversationId,
                                                       @PathVariable long messageId,
                                                       @RequestParam(defaultValue = "thumbnail") String variant) {
        ChatMediaService.Download result = media.read(conversationId, messageId, user(jwt), variant);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(result.contentType()))
                .header("X-Content-Type-Options", "nosniff").body(result.content()::writeTo);
    }

    /** 使用当前登录凭证换取一次性握手票据，避免把访问令牌拼入连接地址。 */
    @PostMapping("/ws-ticket")
    public ChatWsTicketResponse ticket(@AuthenticationPrincipal Jwt jwt) {
        return chat.issueWsTicket(user(jwt), jwt.getExpiresAt());
    }

    private long user(Jwt jwt) {
        return jwtService.extractUserId(jwt);
    }
}

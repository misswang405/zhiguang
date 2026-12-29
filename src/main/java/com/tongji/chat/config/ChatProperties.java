package com.tongji.chat.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;

@Data
@ConfigurationProperties(prefix = "chat")
public class ChatProperties {
    /** 连接路径、握手票据、心跳和允许来源统一使用 chat.ws 配置。 */
    private final Ws ws = new Ws();
    private final RateLimit rateLimit = new RateLimit();
    private final Media media = new Media();

    @Data
    public static class Ws {
        private String path = "/ws/chat";
        /** 握手票据的寿命上限，实际签发还受登录凭证到期时间限制。 */
        private Duration ticketTtl = Duration.ofSeconds(60);
        /** 服务端允许连续未收到心跳的秒数，超过后由定时任务关闭连接。 */
        private int heartbeatSeconds = 60;
        private List<String> allowedOrigins = List.of();
    }

    @Data
    public static class RateLimit {
        /** 单用户在一个滑动窗口内允许的新消息发送次数。 */
        private int permits = 20;
        private Duration window = Duration.ofSeconds(10);
    }

    @Data
    public static class Media {
        /** 私信图片专用的私有存储桶，不能与普通内容的桶同名。 */
        private String privateBucket = "";
        /** 每个上传窗口允许的新上传尝试次数，与发送消息的额度独立。 */
        private int uploadPermits = 10;
        private Duration uploadWindow = Duration.ofMinutes(1);
        /** 单个上传人跨会话共享的未过期、尚未绑定图片数量上限。 */
        private int maxPending = 20;
    }
}

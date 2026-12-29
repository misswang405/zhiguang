package com.tongji.chat.migration;

import com.tongji.chat.service.ChatMediaService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.file.Path;

/** 通过显式配置启用的历史图片迁移入口。校验失败时将异常交给启动流程，避免把不完整的迁移当成成功。 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "chat.media.migration-enabled", havingValue = "true")
public class ChatImageMigrationRunner implements ApplicationRunner {
    private final ChatMediaService media;

    @Value("${chat.media.migration-directory}")
    private String directory;

    @Override
    public void run(ApplicationArguments args) {
        if (directory.isBlank()) throw new IllegalArgumentException("请指定历史图片目录");
        media.migrateLegacyImages(Path.of(directory));
    }
}

package com.tongji.chat.storage;

import com.tongji.chat.config.ChatProperties;
import com.tongji.storage.config.OssProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.core.env.SystemEnvironmentPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ChatImageStorageTest {
    @Test
    void composeMapsExistingSettingToPrivateBucket() throws IOException {
        assertThat(Files.readString(Path.of("docker-compose.yml")))
                .contains("CHAT_MEDIA_PRIVATEBUCKET: ${CHAT_OSS_PRIVATE_BUCKET:-}");
        var source = new SystemEnvironmentPropertySource("systemEnvironment",
                Map.of("CHAT_MEDIA_PRIVATEBUCKET", "dm-private"));
        var properties = new Binder(ConfigurationPropertySources.from(source))
                .bindOrCreate("chat", ChatProperties.class);
        var oss = mock(OssProperties.class);
        when(oss.getBucket()).thenReturn("public");
        var storage = new ChatImageStorage(oss, properties);

        assertThat(properties.getMedia().getPrivateBucket()).isEqualTo("dm-private");
        assertThat(storage.configured()).isTrue();
        properties.getMedia().setPrivateBucket(" public ");
        assertThat(storage.configured()).isFalse();
        properties.getMedia().setPrivateBucket(" ");
        assertThat(storage.configured()).isFalse();
    }
}

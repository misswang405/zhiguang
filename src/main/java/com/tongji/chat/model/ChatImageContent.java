package com.tongji.chat.model;

import java.io.IOException;
import java.io.OutputStream;

/** 图片流的写入回调。HTTP 响应提供输出流，存储层负责关闭读取端资源。 */
@FunctionalInterface
public interface ChatImageContent {
    void writeTo(OutputStream output) throws IOException;
}

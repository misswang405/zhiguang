package com.tongji.user.domain;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class User {
    private Long id;
    private String phone;
    private String email;
    private String passwordHash; //密码哈希值，存储加密后的密码（如 BCrypt 加密结果），不保存明文密码，是安全设计的标准做法
    private String nickname;
    private String avatar; //用户头像，一般存储头像图片的 URL 地址
    private String bio; //用户个人简介 / 个性签名，用户的自我介绍文本
    private String zgId;
    private String gender;
    private LocalDate birthday;
    private String school;
    private String tagsJson;  //用户标签的 JSON 字符串，将用户的多个标签（如 “热爱编程”“大学生”）序列化成 JSON 存入单个字段，简化表结构
    private Instant createdAt;
    private Instant updatedAt;
}


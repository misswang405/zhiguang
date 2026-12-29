package com.tongji.knowpost.model;

import java.util.List;

/** 主领域 ID 用于持久化，调整展示顺序时不得重排 ID。 */
public record PostCategory(long id, String name, List<String> suggestions) {
    public static final List<PostCategory> ALL = List.of(
            new PostCategory(1, "编程", List.of("Java", "Python", "前端", "后端", "数据库")),
            new PostCategory(2, "学习", List.of("学习方法", "考研", "英语", "笔记", "复习")),
            new PostCategory(3, "产品", List.of("用户研究", "需求分析", "产品设计", "用户体验", "数据分析")),
            new PostCategory(4, "AI", List.of("大模型", "智能体", "RAG", "提示词", "AIGC")),
            new PostCategory(5, "阅读", List.of("读书笔记", "书单", "文学", "社科", "书评")),
            new PostCategory(6, "写作", List.of("写作技巧", "故事", "表达", "随笔", "文案")),
            new PostCategory(7, "职场", List.of("面试", "简历", "实习", "沟通", "职业规划")),
            new PostCategory(8, "校园", List.of("大学生活", "社团", "选课", "竞赛", "毕业")),
            new PostCategory(9, "效率", List.of("工具推荐", "时间管理", "工作流", "自动化", "专注")),
            new PostCategory(10, "创作", List.of("灵感", "摄影", "插画", "剪辑", "设计")),
            new PostCategory(11, "知识管理", List.of("Obsidian", "Notion", "知识库", "第二大脑", "信息整理")),
            new PostCategory(12, "生活", List.of("美食", "旅行", "运动", "日常", "健康"))
    );

    public static boolean contains(Long id) {
        return id != null && ALL.stream().anyMatch(category -> category.id() == id);
    }
}

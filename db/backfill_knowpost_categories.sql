-- MySQL 8，一次性回填已发布知文。先核对已有 ID 与 PostCategory 的对应关系。
-- 在维护窗口内执行，完成后切换公共 Feed 缓存版本并清理旧详情、个人页缓存或等待过期。
SELECT tag_id, COUNT(*) AS post_count
FROM know_posts WHERE tag_id IS NOT NULL GROUP BY tag_id;

-- 自由标签准确命中唯一领域才补全，保留多领域、无匹配和已有分类的记录。
UPDATE know_posts AS p
JOIN (
    SELECT k.id, MIN(c.id) AS tag_id
    FROM know_posts k
    JOIN (
        SELECT 1 AS id, '编程' AS name
        UNION ALL SELECT 2 AS id, '学习' AS name
        UNION ALL SELECT 3 AS id, '产品' AS name
        UNION ALL SELECT 4 AS id, 'AI' AS name
        UNION ALL SELECT 5 AS id, '阅读' AS name
        UNION ALL SELECT 6 AS id, '写作' AS name
        UNION ALL SELECT 7 AS id, '职场' AS name
        UNION ALL SELECT 8 AS id, '校园' AS name
        UNION ALL SELECT 9 AS id, '效率' AS name
        UNION ALL SELECT 10 AS id, '创作' AS name
        UNION ALL SELECT 11 AS id, '知识管理' AS name
        UNION ALL SELECT 12 AS id, '生活' AS name
    ) c ON JSON_CONTAINS(k.tags, JSON_QUOTE(c.name)) = 1
    WHERE k.tag_id IS NULL AND k.status = 'published' AND JSON_TYPE(k.tags) = 'ARRAY'
    GROUP BY k.id
    HAVING COUNT(*) = 1
) matched ON matched.id = p.id
SET p.tag_id = matched.tag_id
WHERE p.tag_id IS NULL AND p.status = 'published';

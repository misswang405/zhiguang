# 私信图片升级

新库使用 dm_schema.sql。旧三表升级前先备份数据库和原图，停止私信读写，在隔离环境执行一次 dm_upgrade_v1_1.sql。已经有 dm_media 的库不要重复执行升级脚本。若缺少 idx_media_pending，可单独执行以下语句。

```sql
CREATE INDEX idx_media_pending ON dm_media (uploader_id, state, expires_at);
```

## 迁移旧图片

1. 查询待处理记录，在可信的备份中核对消息、上传人和原图。限制导出清单和文件目录的访问权限。不要自动访问消息中的用户输入网址。

```sql
SELECT id, conversation_id, sender_id, client_msg_id, content
FROM dm_message WHERE msg_type = 'image' AND media_id IS NULL ORDER BY id;
```

2. 每条消息在本地目录准备两个文件。以消息 42 为例，42.img 保存原图字节，42.sha256 仅保存可信来源的 64 位 SHA-256 十六进制摘要。原图须符合现有上传格式、大小及像素限制。
3. 使用独立私有桶配置 chat.media.private-bucket。在隔离实例启动应用时追加参数
   `--chat.media.migration-enabled=true --chat.media.migration-directory=/path/to/verified-images`。迁移默认关闭，运行期间不要将该实例接入流量。
4. 程序按消息 ID 顺序逐条校验、生成缩略图并写入私有桶。媒体绑定、清除旧地址及回填消息在同一数据库事务内执行。遇错停止，按日志中的消息 ID 修复后重启即可续跑。未绑定的临时对象按过期策略清理。
5. 确认日志显示关联校验完成，重复上述查询应返回零条。抽检会话双方的原图和缩略图读取，确认非成员无法读取。在旧存储侧另行撤销旧链接公开权限并核对缓存，程序不会删除旧对象。移除迁移参数后恢复正常部署。

## 上传限额

每个用户同时最多执行一次上传。每分钟默认允许 10 次新上传，未过期的待发送图片上限为 20 张。可通过 chat.media.upload-permits、chat.media.upload-window、chat.media.max-pending 调整。相同客户端消息 ID 和相同内容的有效重试不会重复占用配额。

-- Canal 专用账号（01-schema.sql 之后执行）：订阅 zhiguang 库 binlog
-- 注意：改了 .env 里的 CANAL_PASSWORD 时，这里的密码也要同步改
CREATE USER IF NOT EXISTS 'canal'@'%' IDENTIFIED BY 'Canal@123456';
GRANT SELECT, REPLICATION SLAVE, REPLICATION CLIENT ON *.* TO 'canal'@'%';
FLUSH PRIVILEGES;

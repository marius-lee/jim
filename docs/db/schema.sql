-- J-IM 工业化一期：MySQL 可信存储建表脚本
-- 兼容 MySQL 5.6+ / 8.0；如使用老版本 MySQL，可将 utf8mb4 改为 utf8。

CREATE DATABASE IF NOT EXISTS `jim` DEFAULT CHARACTER SET utf8mb4;
USE `jim`;

-- 账号表：替代 demo 中的静态 tokenMap / 假鉴权
CREATE TABLE IF NOT EXISTS `im_account` (
  `user_id`        VARCHAR(64)  NOT NULL COMMENT '业务用户ID',
  `username`       VARCHAR(64)  NOT NULL COMMENT '登录账号',
  `password_hash`  VARCHAR(255) NOT NULL COMMENT 'PBKDF2哈希: pbkdf2$iter$salt$hash',
  `nick`           VARCHAR(128)     NULL,
  `avatar`         VARCHAR(512)     NULL,
  `sign`           VARCHAR(512)     NULL,
  `status`         VARCHAR(16)  NOT NULL DEFAULT 'offline',
  `create_time`    BIGINT       NOT NULL,
  `update_time`    BIGINT       NOT NULL,
  PRIMARY KEY (`user_id`),
  UNIQUE KEY `uk_im_account_username` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='IM账号表';

-- 消息主表：可信消息源；msg_id 唯一保证幂等
CREATE TABLE IF NOT EXISTS `im_message` (
  `msg_id`      VARCHAR(64)  NOT NULL COMMENT '消息全局唯一ID，来自 ChatBody.id',
  `chat_type`   TINYINT      NOT NULL COMMENT '1群聊 2私聊',
  `from_id`     VARCHAR(64)  NOT NULL,
  `to_id`       VARCHAR(64)      NULL,
  `group_id`    VARCHAR(64)      NULL,
  `msg_type`    TINYINT          NULL COMMENT '0文本 1图片 2语音 3视频 4音乐 5图文',
  `content`     TEXT             NULL,
  `create_time` BIGINT        NOT NULL,
  `extras`      TEXT             NULL COMMENT 'JSON扩展字段',
  PRIMARY KEY (`msg_id`),
  KEY `idx_im_message_session` (`from_id`, `to_id`, `create_time`),
  KEY `idx_im_message_group` (`group_id`, `create_time`),
  KEY `idx_im_message_time` (`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='IM消息主表';

-- 离线队列表：按接收用户写扩散；二期开启严格 ACK 后，只有收到 cmd=21 才删除
CREATE TABLE IF NOT EXISTS `im_offline_queue` (
  `user_id`     VARCHAR(64)  NOT NULL COMMENT '接收方用户ID',
  `msg_id`      VARCHAR(64)  NOT NULL COMMENT '对应 im_message.msg_id',
  `chat_type`   TINYINT      NOT NULL,
  `from_id`     VARCHAR(64)      NULL,
  `to_id`       VARCHAR(64)      NULL,
  `group_id`    VARCHAR(64)      NULL,
  `msg_type`    TINYINT          NULL,
  `content`     TEXT             NULL,
  `create_time` BIGINT        NOT NULL,
  `extras`      TEXT             NULL,
  PRIMARY KEY (`user_id`, `msg_id`),
  KEY `idx_im_offline_user_time` (`user_id`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='IM离线消息队列';

-- 二期：离线投递/ACK 审计表。仅记录状态，不改变一期表结构。
CREATE TABLE IF NOT EXISTS `im_offline_ack` (
  `user_id`      VARCHAR(64)  NOT NULL COMMENT '接收方用户ID',
  `msg_id`       VARCHAR(64)  NOT NULL COMMENT '消息ID',
  `delivered_at` BIGINT       NOT NULL COMMENT '投递给客户端时间',
  `ack_at`       BIGINT          NULL COMMENT '客户端ACK时间',
  `status`       TINYINT      NOT NULL DEFAULT 1 COMMENT '1已投递待ACK 2已确认',
  `retry_count`  INT          NOT NULL DEFAULT 0 COMMENT '重复投递次数',
  PRIMARY KEY (`user_id`, `msg_id`),
  KEY `idx_im_offline_ack_time` (`delivered_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='IM离线消息ACK审计表';

-- 二期：已读回执表。与 im_message 解耦，避免改动一期字段。
CREATE TABLE IF NOT EXISTS `im_message_read` (
  `msg_id`     VARCHAR(64) NOT NULL,
  `user_id`    VARCHAR(64) NOT NULL,
  `read_time`  BIGINT      NOT NULL,
  PRIMARY KEY (`msg_id`, `user_id`),
  KEY `idx_im_message_read_user` (`user_id`, `read_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='IM已读回执表';

-- 示例账号：密码为 123456 的 PBKDF2 哈希需由业务程序生成后写入。
-- 可使用 org.jim.server.security.AccountSeedTool hash 123456 生成，再执行：
-- INSERT INTO im_account(user_id, username, password_hash, nick, create_time, update_time)
-- VALUES ('u001','demo','<generated_hash>','Demo',UNIX_TIMESTAMP()*1000,UNIX_TIMESTAMP()*1000);

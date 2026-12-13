-- ============================================================================
-- 课享 CourseShare 关系型数据库建库脚本 (MySQL 8.0+)
-- ----------------------------------------------------------------------------
-- 来源：现有 CloudBase (NoSQL 云数据库) 项目重构。
--       原架构把 materials / discussions / discussionReplies / exams / favorites /
--       courses / colleges 塞进单个 snapshot 文档，并把 users / admins / notices /
--       quotes / quoteSettings / reports / materialSignals 作为独立集合。
-- 本脚本将其归一为关系表。字段依据 cloud/collections.md 文档 + 云函数 *_Core.js
-- 中真实使用的字段重建；标 * 的字段为根据业务语义推断，部署前应结合线上数据核对。
-- 字符集统一 utf8mb4，时间统一 DATETIME（应用层以 UTC 或服务器时区存储）。
-- ============================================================================

CREATE DATABASE IF NOT EXISTS `courseshare`
  DEFAULT CHARACTER SET utf8mb4
  DEFAULT COLLATE utf8mb4_general_ci;
USE `courseshare`;

-- ---------------------------------------------------------------------------
-- 学院 colleges
-- ---------------------------------------------------------------------------
CREATE TABLE `colleges` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT,
  `name`       VARCHAR(60)  NOT NULL,
  `code`       VARCHAR(40)  DEFAULT NULL,           -- 学校内部院系编码 *
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_college_name` (`name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------------
-- 课程 courses
-- id 沿用原 course-<hash> 字符串，便于历史数据迁移追溯。
-- ---------------------------------------------------------------------------
CREATE TABLE `courses` (
  `id`                   VARCHAR(64)  NOT NULL,
  `name`                 VARCHAR(40)  NOT NULL,
  `teacher`              VARCHAR(20)  NOT NULL DEFAULT '',
  `dept`                 VARCHAR(60)  NOT NULL DEFAULT '',
  `semester`             VARCHAR(40)  NOT NULL DEFAULT '',
  `credits`              DECIMAL(12,2) NOT NULL DEFAULT 0,
  `board`                ENUM('course','kaoyan','kaogong') NOT NULL DEFAULT 'course',
  `subject`              VARCHAR(10)  NOT NULL DEFAULT '',
  `cover_theme`          VARCHAR(20)  NOT NULL DEFAULT '',
  `cover_image`          VARCHAR(255) NOT NULL DEFAULT '',
  `cover_label`          VARCHAR(4)   NOT NULL DEFAULT '',
  `description`          VARCHAR(200) NOT NULL DEFAULT '',
  `tags`                 JSON         NULL,          -- 标签数组
  `material_count`       INT          NOT NULL DEFAULT 0,
  `downloads`            INT          NOT NULL DEFAULT 0,
  `has_materials`        TINYINT(1)   NOT NULL DEFAULT 0,
  `teacher_guide`        VARCHAR(500) NOT NULL DEFAULT '',
  `creator_openid`       VARCHAR(64)  NOT NULL DEFAULT '',
  `creator_name`         VARCHAR(60)  NOT NULL DEFAULT '',
  `source`               VARCHAR(20)  NOT NULL DEFAULT 'user',
  `status`               VARCHAR(20)  NOT NULL DEFAULT 'active',  -- active/merged/deleted
  `claim_status`         VARCHAR(20)  NOT NULL DEFAULT 'unclaimed',
  `claimed_by`           VARCHAR(64)  DEFAULT NULL,
  `creation_request_id`  VARCHAR(128) DEFAULT NULL,
  `creation_fingerprint` VARCHAR(64)  DEFAULT NULL,
  `created_at`           DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_courses_board` (`board`),
  KEY `idx_courses_status` (`status`),
  KEY `idx_courses_creator` (`creator_openid`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------------
-- 资料 materials
-- ---------------------------------------------------------------------------
CREATE TABLE uploaded_material_files (
  url       VARCHAR(100) NOT NULL PRIMARY KEY,
  owner     VARCHAR(64) NOT NULL,
  file_name VARCHAR(255) NOT NULL,
  size      BIGINT NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE `materials` (
  `id`             VARCHAR(64) NOT NULL,
  `course_id`      VARCHAR(64) NOT NULL,
  `title`          VARCHAR(120) NOT NULL DEFAULT '',
  `file_name`      VARCHAR(255) NOT NULL DEFAULT '',
  `file_url`       VARCHAR(512) NOT NULL DEFAULT '',
  `file_size`      VARCHAR(20)  NOT NULL DEFAULT '',   -- 人类可读，如 "1.2 MB"
  `file_size_bytes` BIGINT      NOT NULL DEFAULT 0,
  `storage_mode`   VARCHAR(20)  NOT NULL DEFAULT 'cloud', -- cloud/local/mock
  `uploader_openid` VARCHAR(64) NOT NULL DEFAULT '',
  `uploader_name`  VARCHAR(60)  NOT NULL DEFAULT '',
  `downloads`      INT         NOT NULL DEFAULT 0,
  `recommended`    TINYINT(1)  NOT NULL DEFAULT 0,
  `status`         VARCHAR(20) NOT NULL DEFAULT 'active',
  `created_at`     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at`     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  index_status VARCHAR(16),
  index_error VARCHAR(500),
  agent_doc_id VARCHAR(20),
  KEY `idx_materials_course` (`course_id`),
  KEY `idx_materials_uploader` (`uploader_openid`),
  KEY `idx_materials_status` (`status`),
  CONSTRAINT `fk_materials_course` FOREIGN KEY (`course_id`) REFERENCES `courses` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------------
-- 下载记录 download_logs
-- ---------------------------------------------------------------------------
CREATE TABLE `download_logs` (
  `id`          BIGINT     NOT NULL AUTO_INCREMENT,
  `material_id` VARCHAR(64) NOT NULL,
  `openid`      VARCHAR(64) NOT NULL,
  `created_at`  DATETIME   NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_dl_material` (`material_id`),
  KEY `idx_dl_openid` (`openid`),
  CONSTRAINT `fk_dl_material` FOREIGN KEY (`material_id`) REFERENCES `materials` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------------
-- 讨论帖子 discussions
-- ---------------------------------------------------------------------------
CREATE TABLE `discussions` (
  `id`                   VARCHAR(64) NOT NULL,
  `course_id`            VARCHAR(64) NOT NULL,
  `title`                VARCHAR(50) NOT NULL,
  `body`                 VARCHAR(2000) NOT NULL,
  `author_id`            VARCHAR(64) NOT NULL,
  `author_name`          VARCHAR(60) NOT NULL DEFAULT '',
  `tag`                  ENUM('course-content','exam-prep','resource') NOT NULL DEFAULT 'course-content',
  `reply_count`          INT        NOT NULL DEFAULT 0,
  `created_at`           DATETIME   NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `creation_request_id`  VARCHAR(128) DEFAULT NULL,
  `creation_fingerprint` VARCHAR(64)  DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_disc_course` (`course_id`),
  KEY `idx_disc_author` (`author_id`),
  KEY `idx_disc_created` (`created_at`),
  CONSTRAINT `fk_disc_course` FOREIGN KEY (`course_id`) REFERENCES `courses` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------------
-- 讨论回复 discussion_replies（最多一层嵌套：parent_reply_id 只允许指向帖子直接回复）
-- ---------------------------------------------------------------------------
CREATE TABLE `discussion_replies` (
  `id`                   VARCHAR(64) NOT NULL,
  `post_id`              VARCHAR(64) NOT NULL,
  `course_id`            VARCHAR(64) NOT NULL,
  `body`                 VARCHAR(500) NOT NULL,
  `author_id`            VARCHAR(64) NOT NULL,
  `author_name`          VARCHAR(60)  NOT NULL DEFAULT '',
  `parent_reply_id`      VARCHAR(64)  DEFAULT NULL,
  `parent_author_name`   VARCHAR(60)  DEFAULT NULL,
  `created_at`           DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `creation_request_id`  VARCHAR(128) DEFAULT NULL,
  `creation_fingerprint` VARCHAR(64)  DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_reply_post` (`post_id`),
  KEY `idx_reply_parent` (`parent_reply_id`),
  KEY `idx_reply_course` (`course_id`),
  CONSTRAINT `fk_reply_post` FOREIGN KEY (`post_id`) REFERENCES `discussions` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------------
-- 考试/题库 exams（用户自建，按 openid 隔离；字段为推断 *)
-- ---------------------------------------------------------------------------
CREATE TABLE `exams` (
  `id`          VARCHAR(64)  NOT NULL,
  `openid`      VARCHAR(64)  NOT NULL,
  `course_id`   VARCHAR(64)  DEFAULT NULL,
  `title`       VARCHAR(120) NOT NULL DEFAULT '',
  `exam_type`   VARCHAR(20)  NOT NULL DEFAULT 'practice',  -- practice/mock *
  `content`     JSON         NULL,            -- 题目与作答 *
  `score`       INT          DEFAULT NULL,    -- 得分 *
  `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_exam_openid` (`openid`),
  KEY `idx_exam_course` (`course_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------------
-- 收藏 favorites（按 openid 隔离；target 可为 course 或 material）
-- ---------------------------------------------------------------------------
CREATE TABLE `favorites` (
  `id`          BIGINT      NOT NULL AUTO_INCREMENT,
  `openid`      VARCHAR(64) NOT NULL,
  `target_type` VARCHAR(20) NOT NULL DEFAULT 'course',  -- course/material
  `target_id`   VARCHAR(64) NOT NULL,
  `created_at`  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_fav` (`openid`,`target_type`,`target_id`),
  KEY `idx_fav_openid` (`openid`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------------
-- 用户 users（一个用户一条；账号密码用户用生成的 u_<uuid> 作为 openid。
--   统一授权用户用 h_<henau_openid> 作为 openid；
--   校园身份/教师认证/封禁均为服务端权威字段）
-- ---------------------------------------------------------------------------
CREATE TABLE `users` (
  `openid`           VARCHAR(64) NOT NULL,
  `name`             VARCHAR(60) NOT NULL DEFAULT '',
  `avatar`           VARCHAR(512) NOT NULL DEFAULT '',
  `role`             VARCHAR(20) NOT NULL DEFAULT 'student',  -- student/teacher
  `username`         VARCHAR(60) DEFAULT NULL,                -- 账号密码登录账号（唯一，未设置则为 NULL）
  `password_hash`    VARCHAR(60) DEFAULT NULL,                -- BCrypt 哈希；未设置则为 NULL
  `is_mock`          TINYINT(1)  NOT NULL DEFAULT 0,
  -- 校园身份（以 henau 为例）
  `henau_openid`     VARCHAR(64) DEFAULT NULL,   -- 未绑定时为 unbound:<openid>:<ts> 墓碑值
  `real_name`        VARCHAR(60)  DEFAULT NULL,
  `student_id`       VARCHAR(40)  DEFAULT NULL,
  `college`          VARCHAR(60)  DEFAULT NULL,
  `verified_school`  TINYINT(1)   NOT NULL DEFAULT 0,
  `school_status`    VARCHAR(20)  NOT NULL DEFAULT '',
  -- 教师认证
  `teacher_certified` TINYINT(1)  NOT NULL DEFAULT 0,
  `teacher_pending`   TINYINT(1)  NOT NULL DEFAULT 0,
  -- 治理/封禁
  `banned`           TINYINT(1)   NOT NULL DEFAULT 0,
  `banned_reason`    VARCHAR(255) DEFAULT NULL,
  `banned_at`        DATETIME     DEFAULT NULL,
  `banned_by`        VARCHAR(64)  DEFAULT NULL,
  `unbanned_at`      DATETIME     DEFAULT NULL,
  `unbanned_by`      VARCHAR(64)  DEFAULT NULL,
  `created_at`       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at`       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`openid`),
  UNIQUE KEY `uk_users_henau` (`henau_openid`),
  UNIQUE KEY `uk_users_username` (`username`),
  KEY `idx_users_updated` (`updated_at`),
  KEY `idx_users_teacher_pending` (`teacher_pending`),
  KEY `idx_users_banned` (`banned`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------------
-- 管理员 admins（独立于普通用户，令牌绑定账号 ID）
-- ---------------------------------------------------------------------------
CREATE TABLE `admins` (
  `id`            BIGINT     NOT NULL AUTO_INCREMENT,
  `username`      VARCHAR(60) NOT NULL,
  `password_hash` VARCHAR(255) NOT NULL,
  `role`          VARCHAR(20) NOT NULL DEFAULT 'admin',  -- admin/super
  `last_login_at` DATETIME    DEFAULT NULL,
  `created_at`    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_admin_username` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------------
-- 公告 notices
-- ---------------------------------------------------------------------------
CREATE TABLE `notices` (
  `id`         BIGINT     NOT NULL AUTO_INCREMENT,
  `title`      VARCHAR(120) NOT NULL DEFAULT '',
  `content`    TEXT,
  `active`     TINYINT(1)  NOT NULL DEFAULT 1,
  `pinned`     TINYINT(1)  NOT NULL DEFAULT 0,
  `created_by` VARCHAR(60) DEFAULT NULL,
  `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_notice_active` (`active`,`pinned`,`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------------
-- 首页语录 quotes
-- ---------------------------------------------------------------------------
CREATE TABLE `quotes` (
  `id`              BIGINT     NOT NULL AUTO_INCREMENT,
  `text`            VARCHAR(255) NOT NULL,
  `attribution`     VARCHAR(120) DEFAULT NULL,
  `enabled`         TINYINT(1)  NOT NULL DEFAULT 1,
  `deleted`         TINYINT(1)  NOT NULL DEFAULT 0,
  `sort_order`      INT         NOT NULL DEFAULT 0,
  `idempotency_key` VARCHAR(128) DEFAULT NULL,
  `created_at`      DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at`      DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted_at`      DATETIME    DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_quotes_deleted_enabled` (`deleted`,`enabled`,`sort_order`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------------
-- 首页语录设置 quote_settings（单行固定文档）
-- ---------------------------------------------------------------------------
CREATE TABLE `quote_settings` (
  `id`              TINYINT    NOT NULL DEFAULT 1,
  `enabled`         TINYINT(1) NOT NULL DEFAULT 1,
  `interval_seconds` INT       NOT NULL DEFAULT 15,  -- 仅允许 8–60
  `anchor_at`       DATETIME   DEFAULT NULL,
  `version`         INT        NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------------
-- 举报 reports
-- ---------------------------------------------------------------------------
CREATE TABLE `reports` (
  `id`             BIGINT     NOT NULL AUTO_INCREMENT,
  `reporter_openid` VARCHAR(64) NOT NULL,
  `target_type`    VARCHAR(20) NOT NULL DEFAULT '',   -- material/post/reply/user
  `target_id`      VARCHAR(64) NOT NULL DEFAULT '',
  `report_type`    VARCHAR(20) DEFAULT NULL,
  `reason`         VARCHAR(255) DEFAULT NULL,
  `status`         VARCHAR(20) NOT NULL DEFAULT 'pending',  -- pending/handled/ignored
  `handled`        TINYINT(1)  NOT NULL DEFAULT 0,
  `handler`        VARCHAR(64) DEFAULT NULL,
  `handled_at`     DATETIME    DEFAULT NULL,
  `created_at`     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_reports_status` (`status`,`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------------
-- 资料状态信号 material_signals（用于课程详情刷新资料状态）
-- ---------------------------------------------------------------------------
CREATE TABLE `material_signals` (
  `id`          BIGINT     NOT NULL AUTO_INCREMENT,
  `material_id` VARCHAR(64) NOT NULL,
  `updated_at`  DATETIME   NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_signal_material` (`material_id`,`updated_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------------
-- 统一授权 state 记录（一次性、防重放；对应 HENAU_OAUTH.md 第 2 节）
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `oauth_state_records` (
  `state_id`    VARCHAR(64)  NOT NULL,
  `mode`        VARCHAR(20)  DEFAULT NULL,      -- APP_INTERNAL / WEB_QR
  `target_path` VARCHAR(512) DEFAULT NULL,      -- 登录后要回去的前端页面
  `client_ip`   VARCHAR(64)  DEFAULT NULL,
  `created_at`  DATETIME     DEFAULT NULL,
  `expires_at`  DATETIME     DEFAULT NULL,
  `consumed`    TINYINT(1)   NOT NULL DEFAULT 0,
  `consumed_at` DATETIME     DEFAULT NULL,
  PRIMARY KEY (`state_id`),
  KEY `idx_state_expires` (`expires_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------------
-- 一次性登录票据（回调 → 前端换 JWT；令牌不进入 URL）
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `oauth_login_tickets` (
  `ticket`      VARCHAR(64)  NOT NULL,
  `user_openid` VARCHAR(64)  NOT NULL,          -- 指向 users.openid
  `target_path` VARCHAR(512) DEFAULT NULL,
  `created_at`  DATETIME     DEFAULT NULL,
  `expires_at`  DATETIME     DEFAULT NULL,
  `consumed`    TINYINT(1)   NOT NULL DEFAULT 0,
  `consumed_at` DATETIME     DEFAULT NULL,
  PRIMARY KEY (`ticket`),
  KEY `idx_ticket_expires` (`expires_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------------
-- 审计日志（统一授权关键动作；detail 存完整 providerUserInfo JSON）
--   禁止写入：APP_SECRET / access_token / code 原文
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `audit_logs` (
  `id`             BIGINT       NOT NULL AUTO_INCREMENT,
  `action`         VARCHAR(40)  DEFAULT NULL,   -- APP_LOGIN_START / CALLBACK_SUCCESS / TOKEN_EXCHANGE_FAILED ...
  `subject_openid` VARCHAR(64)  DEFAULT NULL,
  `detail`         TEXT,
  `error_message`  VARCHAR(500) DEFAULT NULL,
  `client_ip`      VARCHAR(64)  DEFAULT NULL,
  `created_at`     DATETIME     DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_audit_action` (`action`,`created_at`),
  KEY `idx_audit_subject` (`subject_openid`,`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------------
-- 初始数据（仅全新部署需要）：幂等插入首条超级管理员
--   账号 admin / 密码 admin123（BCrypt 哈希，明文 admin123，首次登录后请改密码）
--   若 admins 表已有同名账号则自动跳过，可重复执行。
--   注：本脚本同时承担「建库建表」与「初始管理员」，无需再单独执行 init-db.sql。
-- ---------------------------------------------------------------------------
INSERT INTO admins (username, password_hash, role)
SELECT 'admin', '$2b$10$2oGiXIapWnfMkh9cgeX6bOlNU3YEpSuR9eylMZpLs2BCCtNL5ZIby', 'super'
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM admins WHERE username = 'admin');

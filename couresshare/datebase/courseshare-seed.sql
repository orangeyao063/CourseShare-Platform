-- ============================================================================
-- 课享 CourseShare · 脱敏种子数据
--
-- 用途：让别人 clone 下来就能跑起来看效果。
-- 与 courseshare-data.sql 的区别：那份含真实用户信息，已在 .gitignore 中排除；
-- 这份只保留两个测试账号、三门课程，不含真实姓名、学号、手机号。
--
-- 用法：
--   mysql -uroot -p --default-character-set=utf8mb4 < datebase/schema.sql
--   mysql -uroot -p --default-character-set=utf8mb4 courseshare < datebase/courseshare-seed.sql
--
-- 测试账号（密码均为 test123456）：
--   aitest01  —— 学生
--   guest     —— 学生
-- ============================================================================

USE `courseshare`;

-- ---------------------------- 测试账号 ----------------------------
-- 密码哈希对应明文 test123456（BCrypt，cost=10）
INSERT INTO `users` (`openid`, `name`, `avatar`, `role`, `username`, `password_hash`, `is_mock`, `created_at`, `updated_at`)
VALUES
  ('u_seed_demo_student_0001', '测试学生', '', 'student', 'aitest01',
   '$2a$10$O0AlSGD6YIbUgWwnrweRTurTpM9FCPpNrwNmwEGMiZzUpfSYn9ACC', 0, NOW(), NOW()),
  ('u_seed_demo_guest_0001', '体验用户', '', 'student', 'guest',
   '$2a$10$O0AlSGD6YIbUgWwnrweRTurTpM9FCPpNrwNmwEGMiZzUpfSYn9ACC', 0, NOW(), NOW())
ON DUPLICATE KEY UPDATE `updated_at` = NOW();

-- ---------------------------- 课程 ----------------------------
INSERT INTO `courses` (`id`, `name`, `teacher`, `dept`, `semester`, `credits`, `board`, `subject`,
                       `cover_theme`, `cover_label`, `description`, `material_count`, `downloads`,
                       `has_materials`, `creator_openid`, `creator_name`, `source`, `status`)
VALUES
  ('course-seed-001', '数据结构与算法', '示例教师', '计算机学院', '2026-2027 秋', 4, 'course', '专业课',
   'indigo', 'DS', '数组、链表、栈与队列、树与图的基础与常见算法', 0, 0, 0,
   'u_seed_demo_student_0001', '测试学生', 'seed', 'active'),
  ('course-seed-002', '数据库系统原理', '示例教师', '计算机学院', '2026-2027 秋', 3, 'course', '专业课',
   'teal', 'DB', '关系模型、SQL、事务与索引', 0, 0, 0,
   'u_seed_demo_student_0001', '测试学生', 'seed', 'active'),
  ('course-seed-003', '软件工程导论', '示例教师', '软件学院', '2026-2027 秋', 3, 'course', '专业课',
   'amber', 'SE', '需求分析、设计模式与项目管理', 0, 0, 0,
   'u_seed_demo_student_0001', '测试学生', 'seed', 'active')
ON DUPLICATE KEY UPDATE `name` = VALUES(`name`);

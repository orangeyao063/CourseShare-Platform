-- ============================================================================
-- 课程 → 知识库 绑定表
--
-- 为什么需要它：课程资料必须按课隔离，否则问"第三章讲了什么"时会把别的课的
-- 第三章也捞出来。用一门课一个 collection，检索时只查这一个，比在元数据上加
-- 过滤条件干净（过滤条件会随资料量增长拖慢查询，且容易漏写）。
--
-- 建库时机：**课程第一次有资料上传时**才建，不是课程导入时。
-- 导入 13 门课就建 13 个库，其中 12 个是空的，检索时还要处理"库在但没内容"。
-- ============================================================================

CREATE TABLE IF NOT EXISTS t_course_kb_binding (
    id              VARCHAR(20)  NOT NULL PRIMARY KEY,
    course_id       VARCHAR(64)  NOT NULL,
    course_name     VARCHAR(120) NOT NULL DEFAULT '',
    kb_id           VARCHAR(20)  NOT NULL,
    collection_name VARCHAR(64)  NOT NULL,
    create_time     TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time     TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted         SMALLINT     NOT NULL DEFAULT 0
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_course_kb_binding
    ON t_course_kb_binding (course_id) WHERE deleted = 0;

COMMENT ON TABLE t_course_kb_binding IS '课程与知识库的绑定，一门课一个 collection';
COMMENT ON COLUMN t_course_kb_binding.course_id IS '业务系统（课享）的课程ID';
COMMENT ON COLUMN t_course_kb_binding.kb_id IS 't_knowledge_base.id';
COMMENT ON COLUMN t_course_kb_binding.collection_name IS '向量集合名，由 course_id 派生，含短哈希防撞名';

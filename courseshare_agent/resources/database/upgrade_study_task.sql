-- ============================================================
-- 资料加工任务（总结 / 生成资料 / 练习题）
-- 一张表承载三类动作，共用 doc_ids + options + result
-- ============================================================

CREATE TABLE IF NOT EXISTS t_study_task (
    id              VARCHAR(20)  NOT NULL PRIMARY KEY,
    kb_id           VARCHAR(20),
    title           VARCHAR(200),
    action          VARCHAR(32)  NOT NULL,
    doc_ids         TEXT         NOT NULL,
    options         TEXT,
    status          VARCHAR(16)  NOT NULL,
    total_segments  INTEGER      NOT NULL DEFAULT 0,
    done_segments   INTEGER      NOT NULL DEFAULT 0,
    result          TEXT,
    error_msg       TEXT,
    model           VARCHAR(64),
    duration_ms     BIGINT,
    created_by      VARCHAR(20),
    create_time     TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time     TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted         SMALLINT     NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_study_task_status ON t_study_task (status);
CREATE INDEX IF NOT EXISTS idx_study_task_creator ON t_study_task (created_by, create_time DESC);

COMMENT ON TABLE t_study_task IS '资料加工任务表';
COMMENT ON COLUMN t_study_task.action IS '动作：summarize 总结 / rewrite 生成资料 / exercise 练习题';
COMMENT ON COLUMN t_study_task.doc_ids IS '参与的资料ID，JSON 数组文本';
COMMENT ON COLUMN t_study_task.options IS '动作参数，JSON 文本';
COMMENT ON COLUMN t_study_task.status IS 'PENDING / RUNNING / SUCCESS / FAILED';
COMMENT ON COLUMN t_study_task.total_segments IS '按字符预算切出的分段总数';
COMMENT ON COLUMN t_study_task.done_segments IS '已完成分段数，用于进度展示';
COMMENT ON COLUMN t_study_task.result IS '最终产出，Markdown 或题目 JSON';

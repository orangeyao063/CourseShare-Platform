-- ============================================================
-- 题库：套卷 + 题目
--
-- 背景：资料加工（action=exercise）产出的题目原先只存在
-- t_study_task.result 的一个 TEXT 字段里，前端只能"复制结果"，
-- 拿不走、练不了、判不了分。这里把题目结构化落库，
-- 让"生成练习题"变成"一份可复用的题库"。
--
-- t_study_task.result 保留不动（原始产出用于追溯与重放），
-- 本表的记录由它解析而来。
--
-- 溯源说明：当前出题管线按 3500 字把 chunk 打包成段，模型只看到
-- 整段文本、不返回来源块序号，因此题目级只能溯源到「套卷 → 来源资料」，
-- 不硬造 chunk 级外键（假数据比没有更糟）。待提示词要求模型回传
-- sourceIndex 后再升级为块级。
-- ============================================================

CREATE TABLE IF NOT EXISTS t_exercise_set (
    id              VARCHAR(20)  NOT NULL PRIMARY KEY,
    task_id         VARCHAR(20),
    kb_id           VARCHAR(20),
    title           VARCHAR(200),
    question_count  INTEGER      NOT NULL DEFAULT 0,
    doc_ids         TEXT,
    options         TEXT,
    model           VARCHAR(64),
    created_by      VARCHAR(20),
    create_time     TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time     TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted         SMALLINT     NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_exercise_set_task ON t_exercise_set (task_id);
CREATE INDEX IF NOT EXISTS idx_exercise_set_creator ON t_exercise_set (created_by, create_time DESC);

CREATE TABLE IF NOT EXISTS t_exercise (
    id              VARCHAR(20)  NOT NULL PRIMARY KEY,
    set_id          VARCHAR(20)  NOT NULL,
    seq             INTEGER      NOT NULL,
    type            VARCHAR(16)  NOT NULL,
    stem            TEXT         NOT NULL,
    options         TEXT,
    answer          TEXT         NOT NULL,
    answer_index    INTEGER,
    explanation     TEXT,
    difficulty      VARCHAR(16),
    disabled        SMALLINT     NOT NULL DEFAULT 0,
    create_time     TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time     TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted         SMALLINT     NOT NULL DEFAULT 0
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_exercise_set_seq ON t_exercise (set_id, seq);
CREATE INDEX IF NOT EXISTS idx_exercise_set ON t_exercise (set_id, seq);

COMMENT ON TABLE t_exercise_set IS '练习套卷，一次出题任务对应一份套卷';
COMMENT ON COLUMN t_exercise_set.task_id IS '来源资料加工任务ID（t_study_task.id）';
COMMENT ON COLUMN t_exercise_set.question_count IS '套内题目数（不含已标记废题的）';
COMMENT ON COLUMN t_exercise_set.doc_ids IS '来源资料ID，JSON 数组文本';
COMMENT ON COLUMN t_exercise_set.options IS '出题参数，JSON 文本（题型/难度/题量/额外要求）';

COMMENT ON TABLE t_exercise IS '题目';
COMMENT ON COLUMN t_exercise.seq IS '套内序号，从 1 起，与原始产出顺序一致';
COMMENT ON COLUMN t_exercise.type IS 'single 单选 / multi 多选 / judge 判断';
COMMENT ON COLUMN t_exercise.stem IS '题干';
COMMENT ON COLUMN t_exercise.options IS '选项，JSON 数组文本；判断题固定 ["对","错"]';
COMMENT ON COLUMN t_exercise.answer IS '正确答案的选项原文（由程序对齐，非 A/B 字母）';
COMMENT ON COLUMN t_exercise.answer_index IS '正确答案在 options 中的下标，从 0 起，用于程序判分';
COMMENT ON COLUMN t_exercise.disabled IS '1=已标记为废题，导出与统计时排除';

-- ============================================================
-- 答题反哺记忆（P0）
--
-- 让「做题」不再是一次性动作：每道题的作答结果会被记下来，按（用户, 课程, 知识点）
-- 聚合出掌握度，再回灌给 AI 助教的人设，使后续辅导主动偏向薄弱点。
--
-- 1. t_exercise_set 增加 course_id：套卷归属于哪门课，薄弱点才能按课程隔离
-- 2. t_exercise 增加 kp：每题的知识点，薄弱点聚合的最小粒度
-- 3. t_exercise_attempt：每次作答的原始流水（权威判分在后端重算，前端只传选项下标）
-- 4. t_user_weakness：按（用户, 课程, 知识点）的掌握度聚合，persona 注入的数据源
-- ============================================================

ALTER TABLE t_exercise_set ADD COLUMN IF NOT EXISTS course_id VARCHAR(64);
CREATE INDEX IF NOT EXISTS idx_exercise_set_course ON t_exercise_set (course_id, create_time DESC);

ALTER TABLE t_exercise ADD COLUMN IF NOT EXISTS kp VARCHAR(100);
CREATE INDEX IF NOT EXISTS idx_exercise_kp ON t_exercise (kp);

CREATE TABLE IF NOT EXISTS t_exercise_attempt (
    id           VARCHAR(20)     NOT NULL PRIMARY KEY,
    user_id      VARCHAR(64)     NOT NULL,
    course_id    VARCHAR(64),
    set_id       VARCHAR(20)     NOT NULL,
    exercise_id  VARCHAR(20)     NOT NULL,
    kp           VARCHAR(100),
    picked_index INTEGER,
    correct      SMALLINT        NOT NULL DEFAULT 0,
    submit_time  TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_attempt_user ON t_exercise_attempt (user_id, course_id, submit_time DESC);
CREATE INDEX IF NOT EXISTS idx_attempt_exercise ON t_exercise_attempt (exercise_id);

CREATE TABLE IF NOT EXISTS t_user_weakness (
    user_id    VARCHAR(64)        NOT NULL,
    course_id  VARCHAR(64)        NOT NULL,
    kp         VARCHAR(100)       NOT NULL,
    attempts   INTEGER            NOT NULL DEFAULT 0,
    corrects   INTEGER            NOT NULL DEFAULT 0,
    mastery    DOUBLE PRECISION   NOT NULL DEFAULT 1.0,
    last_time  TIMESTAMP          NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, course_id, kp)
);

CREATE INDEX IF NOT EXISTS idx_weakness_user_course ON t_user_weakness (user_id, course_id, mastery);

COMMENT ON COLUMN t_exercise_set.course_id IS '归属课程ID，来自出题请求，用于把薄弱点按课程隔离';
COMMENT ON COLUMN t_exercise.kp IS '知识点（出题时由模型标注），薄弱点聚合的最小粒度；空则归入「综合」';
COMMENT ON COLUMN t_exercise_attempt.correct IS '后端重算的判分结果：0=错，1=对';
COMMENT ON COLUMN t_user_weakness.mastery IS '掌握度 = corrects/attempts，0~1，越低越薄弱';

-- 外部用户名形如 cs:u_<32>（37 位），历史 user_id 列宽 20 会插入失败（实测 value too long）。
-- 新库已按 VARCHAR(64) 建表；这一段给已存在的库补列宽，可重复执行。
ALTER TABLE t_exercise_attempt ALTER COLUMN user_id TYPE VARCHAR(64);
ALTER TABLE t_exercise_attempt ALTER COLUMN course_id TYPE VARCHAR(64);
ALTER TABLE t_user_weakness ALTER COLUMN user_id TYPE VARCHAR(64);
ALTER TABLE t_user_weakness ALTER COLUMN course_id TYPE VARCHAR(64);
ALTER TABLE t_exercise_set ALTER COLUMN course_id TYPE VARCHAR(64);

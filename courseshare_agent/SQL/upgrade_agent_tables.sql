-- ================================================================
-- Ragent Agent 模块数据库升级脚本
-- 用途：补齐 ReActAgent（AgentScope）引入后新增的数据库表结构
-- 说明：
--   1. 本脚本为幂等脚本，可重复执行不会报错
--   2. 适用数据库：PostgreSQL
--   3. 执行前提：已执行过 schema_pg.sql（基础表结构）
-- 编写依据：2026-10-16 实战排查中遇到的全部表结构缺失问题
-- ================================================================

-- ================================================================
-- 一、t_agent_message：Agent 会话消息表
-- 问题：Java 实体字段与数据库列不对齐，多次报 column does not exist
-- ================================================================

-- 1.1 补充缺失的列（使用 DO 块实现幂等，避免 already exists 报错）
DO $$
BEGIN
    -- 深度思考内容
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns 
                   WHERE table_name='t_agent_message' AND column_name='thinking_content') THEN
        ALTER TABLE t_agent_message ADD COLUMN thinking_content TEXT;
    END IF;

    -- 回复的目标消息ID（注意：Java 侧是 String，必须是 VARCHAR 不能是 BIGINT）
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns 
                   WHERE table_name='t_agent_message' AND column_name='reply_to_message_id') THEN
        ALTER TABLE t_agent_message ADD COLUMN reply_to_message_id VARCHAR(64);
    END IF;

    -- 消息响应耗时（毫秒）
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns 
                   WHERE table_name='t_agent_message' AND column_name='duration_ms') THEN
        ALTER TABLE t_agent_message ADD COLUMN duration_ms BIGINT;
    END IF;

    -- 消息状态（如 SUCCESS / FAILED / STREAMING）
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns 
                   WHERE table_name='t_agent_message' AND column_name='message_status') THEN
        ALTER TABLE t_agent_message ADD COLUMN message_status VARCHAR(16);
    END IF;

    -- 消息块（结构化内容 JSON）
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns 
                   WHERE table_name='t_agent_message' AND column_name='blocks') THEN
        ALTER TABLE t_agent_message ADD COLUMN blocks TEXT;
    END IF;
END $$;

-- 1.2 修正历史遗留的错误类型（如果之前误改成 BIGINT）
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns 
               WHERE table_name='t_agent_message' 
                 AND column_name='reply_to_message_id' 
                 AND data_type='bigint') THEN
        ALTER TABLE t_agent_message 
            ALTER COLUMN reply_to_message_id TYPE VARCHAR(64) 
            USING reply_to_message_id::varchar;
    END IF;
END $$;


-- ================================================================
-- 二、t_agent_skill：Agent 技能表
-- 问题：字段大量缺失，导致 AgentSkillRegistry 初始化失败
-- ================================================================

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns 
                   WHERE table_name='t_agent_skill' AND column_name='skill_code') THEN
        ALTER TABLE t_agent_skill ADD COLUMN skill_code VARCHAR(64);
    END IF;

    IF NOT EXISTS (SELECT 1 FROM information_schema.columns 
                   WHERE table_name='t_agent_skill' AND column_name='content') THEN
        ALTER TABLE t_agent_skill ADD COLUMN content TEXT;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM information_schema.columns 
                   WHERE table_name='t_agent_skill' AND column_name='tool_ids') THEN
        ALTER TABLE t_agent_skill ADD COLUMN tool_ids TEXT;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM information_schema.columns 
                   WHERE table_name='t_agent_skill' AND column_name='sort_order') THEN
        ALTER TABLE t_agent_skill ADD COLUMN sort_order INT DEFAULT 0;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM information_schema.columns 
                   WHERE table_name='t_agent_skill' AND column_name='enabled') THEN
        ALTER TABLE t_agent_skill ADD COLUMN enabled BOOLEAN DEFAULT TRUE;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM information_schema.columns 
                   WHERE table_name='t_agent_skill' AND column_name='create_by') THEN
        ALTER TABLE t_agent_skill ADD COLUMN create_by VARCHAR(64);
    END IF;

    IF NOT EXISTS (SELECT 1 FROM information_schema.columns 
                   WHERE table_name='t_agent_skill' AND column_name='update_by') THEN
        ALTER TABLE t_agent_skill ADD COLUMN update_by VARCHAR(64);
    END IF;

    IF NOT EXISTS (SELECT 1 FROM information_schema.columns 
                   WHERE table_name='t_agent_skill' AND column_name='create_time') THEN
        ALTER TABLE t_agent_skill ADD COLUMN create_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM information_schema.columns 
                   WHERE table_name='t_agent_skill' AND column_name='update_time') THEN
        ALTER TABLE t_agent_skill ADD COLUMN update_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM information_schema.columns 
                   WHERE table_name='t_agent_skill' AND column_name='deleted') THEN
        ALTER TABLE t_agent_skill ADD COLUMN deleted SMALLINT DEFAULT 0;
    END IF;
END $$;


-- ================================================================
-- 三、t_agent_state：Agent 状态存储表（完全缺失）
-- 用途：ReActAgent 的 stateStore 用于保存/加载会话状态
-- 问题：relation "t_agent_state" does not exist
-- ================================================================

CREATE TABLE IF NOT EXISTS t_agent_state (
    user_id      VARCHAR(64)  NOT NULL,
    session_id   VARCHAR(64)  NOT NULL,
    state_key    VARCHAR(64)  NOT NULL,
    payload      JSONB,
    create_time  TIMESTAMP    DEFAULT CURRENT_TIMESTAMP,
    update_time  TIMESTAMP    DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, session_id, state_key)
);
COMMENT ON TABLE t_agent_state IS 'Agent 会话状态存储表';
COMMENT ON COLUMN t_agent_state.user_id IS '用户ID';
COMMENT ON COLUMN t_agent_state.session_id IS '会话ID';
COMMENT ON COLUMN t_agent_state.state_key IS '状态键';
COMMENT ON COLUMN t_agent_state.payload IS '状态内容（JSON）';


-- ================================================================
-- 四、t_agent_memory_control：Agent 长期记忆控制表（完全缺失）
-- 用途：记录每个用户的记忆版本号（revision），用于记忆变更通知
-- 问题：relation "t_agent_memory_control" does not exist
-- ================================================================

CREATE TABLE IF NOT EXISTS t_agent_memory_control (
    user_id      VARCHAR(64) PRIMARY KEY,
    revision     BIGINT      DEFAULT 0,
    create_time  TIMESTAMP   DEFAULT CURRENT_TIMESTAMP,
    update_time  TIMESTAMP   DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE t_agent_memory_control IS 'Agent 长期记忆控制表';
COMMENT ON COLUMN t_agent_memory_control.user_id IS '用户ID';
COMMENT ON COLUMN t_agent_memory_control.revision IS '记忆版本号';


-- ================================================================
-- 五、t_agent_memory：Agent 长期记忆表
-- 问题：column "source_type" does not exist
-- ================================================================

-- 5.1 如果表不存在则建表
CREATE TABLE IF NOT EXISTS t_agent_memory (
    id            BIGINT       PRIMARY KEY,
    user_id       VARCHAR(64)  NOT NULL,
    content       TEXT         NOT NULL,
    source_type   VARCHAR(32),
    invalid_at    TIMESTAMP,
    superseded_by BIGINT,
    create_time   TIMESTAMP    DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE t_agent_memory IS 'Agent 长期记忆条目表';

-- 5.2 如果表已存在但缺列，则补列
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns 
                   WHERE table_name='t_agent_memory' AND column_name='source_type') THEN
        ALTER TABLE t_agent_memory ADD COLUMN source_type VARCHAR(32);
    END IF;

    IF NOT EXISTS (SELECT 1 FROM information_schema.columns 
                   WHERE table_name='t_agent_memory' AND column_name='invalid_at') THEN
        ALTER TABLE t_agent_memory ADD COLUMN invalid_at TIMESTAMP;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM information_schema.columns 
                   WHERE table_name='t_agent_memory' AND column_name='superseded_by') THEN
        ALTER TABLE t_agent_memory ADD COLUMN superseded_by BIGINT;
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_agent_memory_user ON t_agent_memory (user_id);


-- ================================================================
-- 六、t_agent_memory_extraction：Agent 记忆抽取水位表（完全缺失）
-- 用途：记录记忆抽取的进度（水位线），避免重复抽取
-- 问题：relation "t_agent_memory_extraction" does not exist
-- ================================================================

CREATE TABLE IF NOT EXISTS t_agent_memory_extraction (
    id              BIGINT       PRIMARY KEY,
    user_id         VARCHAR(64)  NOT NULL,
    conversation_id VARCHAR(64),
    from_message_id BIGINT,
    to_message_id   BIGINT,
    status          VARCHAR(16)  NOT NULL DEFAULT 'NOOP',
    content         TEXT,
    create_time     TIMESTAMP    DEFAULT CURRENT_TIMESTAMP,
    update_time     TIMESTAMP    DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE t_agent_memory_extraction IS 'Agent 长期记忆抽取水位表';
COMMENT ON COLUMN t_agent_memory_extraction.status IS '状态：WRITTEN/NOOP/DROPPED';

CREATE INDEX IF NOT EXISTS idx_agent_memory_ext_user   ON t_agent_memory_extraction (user_id);
CREATE INDEX IF NOT EXISTS idx_agent_memory_ext_status ON t_agent_memory_extraction (status);


-- ================================================================
-- 七、执行完成校验
-- ================================================================

SELECT '>>> t_agent_message 列数'  AS check_item, count(*)::text AS value 
FROM information_schema.columns WHERE table_name='t_agent_message'
UNION ALL
SELECT '>>> t_agent_skill 列数',   count(*)::text 
FROM information_schema.columns WHERE table_name='t_agent_skill'
UNION ALL
SELECT '>>> t_agent_state',        CASE WHEN count(*)=0 THEN '缺失' ELSE '已存在' END 
FROM information_schema.tables  WHERE table_name='t_agent_state'
UNION ALL
SELECT '>>> t_agent_memory_control', CASE WHEN count(*)=0 THEN '缺失' ELSE '已存在' END 
FROM information_schema.tables  WHERE table_name='t_agent_memory_control'
UNION ALL
SELECT '>>> t_agent_memory',         CASE WHEN count(*)=0 THEN '缺失' ELSE '已存在' END 
FROM information_schema.tables  WHERE table_name='t_agent_memory'
UNION ALL
SELECT '>>> t_agent_memory_extraction', CASE WHEN count(*)=0 THEN '缺失' ELSE '已存在' END 
FROM information_schema.tables  WHERE table_name='t_agent_memory_extraction';

-- ================================================================
-- 脚本结束
-- 备注：本脚本基于 2026-10-16 实战排查总结，包含 Agent 模块
--      引入后所有新增的表和字段。如未来新增 Agent 表，请继续追加。
-- ================================================================
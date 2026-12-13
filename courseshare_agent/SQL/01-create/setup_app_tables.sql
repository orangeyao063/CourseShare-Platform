-- ============================================
-- 请假 & 报修系统建表脚本
-- 在虚拟机 PostgreSQL 中执行: psql -U postgres -d postgres -f setup_app_tables.sql
-- ============================================

-- 请假表
CREATE TABLE IF NOT EXISTS t_leave_request (
    id              BIGINT PRIMARY KEY,
    user_id         BIGINT NOT NULL,
    username        VARCHAR(64),
    leave_type      VARCHAR(32) NOT NULL DEFAULT '事假',
    start_time      TIMESTAMP NOT NULL,
    end_time        TIMESTAMP NOT NULL,
    reason          TEXT,
    status          VARCHAR(16) NOT NULL DEFAULT 'pending',
    approver        VARCHAR(64),
    approver_comment TEXT,
    create_time     TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time     TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE t_leave_request IS '请假申请表';
COMMENT ON COLUMN t_leave_request.leave_type IS '请假类型：事假/病假/年假/其他';
COMMENT ON COLUMN t_leave_request.status IS '状态：pending待审批/approved已通过/rejected已拒绝';

-- 报修表
CREATE TABLE IF NOT EXISTS t_repair_request (
    id              BIGINT PRIMARY KEY,
    user_id         BIGINT NOT NULL,
    username        VARCHAR(64),
    location        VARCHAR(128),
    device          VARCHAR(128),
    problem         TEXT NOT NULL,
    urgency         VARCHAR(16) DEFAULT 'normal',
    status          VARCHAR(16) NOT NULL DEFAULT 'pending',
    handler         VARCHAR(64),
    handler_note    TEXT,
    create_time     TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time     TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
COMMENT ON TABLE t_repair_request IS '报修申请表';
COMMENT ON COLUMN t_repair_request.urgency IS '紧急程度：normal普通/urgent紧急';
COMMENT ON COLUMN t_repair_request.status IS '状态：pending待处理/processing处理中/done已完成';

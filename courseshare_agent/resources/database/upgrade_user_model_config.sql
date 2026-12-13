-- ============================================================
-- 用户自带模型凭证（BYOK）
--
-- 一个用户一条配置：用谁的 Key、调哪个模型。留空即用平台默认模型。
-- api_key 只存密文（AES-GCM），接口一律返回掩码，日志与错误响应里不得出现明文。
-- ============================================================

CREATE TABLE IF NOT EXISTS t_user_model_config (
    id              VARCHAR(20)  NOT NULL PRIMARY KEY,
    user_id         VARCHAR(64)  NOT NULL,
    provider        VARCHAR(32)  NOT NULL,
    base_url        VARCHAR(300) NOT NULL,
    model           VARCHAR(100) NOT NULL,
    api_key_cipher  TEXT,
    enabled         SMALLINT     NOT NULL DEFAULT 1,
    verify_time     TIMESTAMP,
    verify_msg      VARCHAR(200),
    create_time     TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time     TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted         SMALLINT     NOT NULL DEFAULT 0
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_user_model_config_user
    ON t_user_model_config (user_id) WHERE deleted = 0;

COMMENT ON TABLE t_user_model_config IS '用户自带模型凭证（BYOK），一用户一条';
COMMENT ON COLUMN t_user_model_config.provider IS '供应商：bailian / deepseek / ollama / custom';
COMMENT ON COLUMN t_user_model_config.base_url IS 'OpenAI 兼容端点根地址，用于拼接 /chat/completions';
COMMENT ON COLUMN t_user_model_config.api_key_cipher IS 'API Key 密文（AES-GCM），永不回显明文';
COMMENT ON COLUMN t_user_model_config.verify_msg IS '最近一次连通测试结果摘要，不含 Key';

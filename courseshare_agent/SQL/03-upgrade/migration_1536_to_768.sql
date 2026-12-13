-- ============================================
-- 向量维度迁移：1536 → 768
-- 原因：切换到本地 Ollama nomic-embed-text 模型
-- 执行前确保没有重要数据需要保留
-- ============================================

-- 1. 清空所有旧的 1536 维向量数据
DELETE FROM t_knowledge_vector;

-- 2. 修改列类型（pgvector 支持 ALTER COLUMN TYPE）
ALTER TABLE t_knowledge_vector ALTER COLUMN embedding TYPE vector(768);

-- 3. 删除旧的 HNSW 索引（应用重启后会自动重建为 768 维）
DROP INDEX IF EXISTS idx_kv_embedding;

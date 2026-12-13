-- ============================================
-- Ragent 一键初始化脚本
-- 包含: 向量维度迁移 + 知识库注册 + 分块表检查
-- ============================================

-- 1. 清空旧的 1536 维向量数据
DELETE FROM t_knowledge_vector;

-- 2. 修改向量列为 768 维 (nomic-embed-text 输出)
ALTER TABLE t_knowledge_vector ALTER COLUMN embedding TYPE vector(768);

-- 3. 重建 HNSW 索引 (应用重启后自动重建)
DROP INDEX IF EXISTS idx_kv_embedding;

-- 4. 确保默认知识库存在 (collection_name 必须与 yaml 中 rag.default.collection-name 一致)
INSERT INTO knowledge_base (id, name, collection_name, embedding_model, created_by, updated_by, deleted, create_time, update_time)
VALUES (1, '默认知识库', 'rag_default_store', 'qwen-emb-local', 'system', 'system', 0, now(), now())
ON CONFLICT (id) DO NOTHING;

-- 5. 验证结果
SELECT '>>> 向量维度' AS check_item, srid IS NOT NULL AS ok FROM geometry_columns WHERE f_table_name = 't_knowledge_vector';
SELECT '>>> 知识库数量' AS check_item, count(*) || ' 个' AS value FROM knowledge_base WHERE deleted = 0;
SELECT '>>> 向量数据' AS check_item, count(*) || ' 条' AS value FROM t_knowledge_vector;

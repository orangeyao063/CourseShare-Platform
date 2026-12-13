# Agent 启动手册（百炼 API）

Agent 和中间件在本地运行，模型请求发送到阿里云百炼。

## 0. 前置条件

| 项 | 要求 | 检查命令 |
| --- | --- | --- |
| 镜像 | redis / pgvector:pg16 / minio / apache-rocketmq:5.1.0 | `docker images` |
| 模型 API | 课享账号自己的百炼 API Key，使用 `dashscope.aliyuncs.com` | 课享 AI 助教页「验证并保存」 |
| JDK | 17 | `D:\java\jdk-17\bin\java.exe -version` |
| Maven | 3.8.4+ | `D:\maven\apache-maven-3.8.4\bin\mvn.cmd -v` |

## 1. 配置模型凭据

课享 H5 用户在 AI 助教页填写自己的百炼 API Key。文字问答使用 `qwen-plus`，拍照问答使用 `qwen3-vl-plus`，录音使用 `qwen-audio-3.1-asr-flash` 转写。课享请求使用该账号保存的密钥和百炼北京接入域名。设置可替换或移除，界面只显示掩码。密钥加密使用 `RAGENT_USER_MODEL_SECRET`，未单独配置时沿用服务间的随机共享密钥。

独立 Agent 控制台使用部署模型时，在用于启动 `bootstrap` 的 PowerShell 中设置百炼 API Key。若通过 IDE 或服务启动，将变量添加到相应进程的环境配置。

```powershell
$env:BAILIAN_API_KEY = '<你的百炼 API Key>'
```

如果已有 `config/ai-override.yaml`，检查其中的 `ai.providers.bailian`、`ai.chat` 和 `ai.embedding`。覆盖文件优先级最高。迁移时请移除旧的 Ollama 候选及其档位引用，或改用当前的 `config/ai-override.example.yaml`。

如果本地知识库此前使用过其他向量模型，切换百炼向量模型前需要重新索引已有资料。向量维度应与 PostgreSQL 中的 `t_knowledge_vector.embedding` 一致。

### 配置课享账号的百炼接入地址

课享默认使用百炼北京共享域名。若同一密钥在其他客户端通过地区或工作空间专属域名调用，在 Agent 启动环境中设置 `COURSESHARE_BAILIAN_BASE_URL` 为已验证的百炼官方 HTTPS Base URL，然后重启 Agent。地址可包含 `/compatible-mode/v1`。密钥验证、文字问答、图片、语音和向量调用使用同一域名。

独立 Agent 控制台的部署模型仍使用 `BAILIAN_BASE_URL`。
从仓库根目录启动时，也可把 `ragent.user-model.bailian-base-url` 写在本机的 `config/application.properties` 中。该文件已加入 Git 忽略规则。

### 使用其他 OpenAI 兼容对话 API

复制 `config/ai-override.example.yaml` 为同目录下的 `ai-override.yaml`，启用其中的 `third-party` 示例。用 `THIRD_PARTY_AI_BASE_URL` 设置服务基址，用 `endpoints.chat` 设置完整请求路径的其余部分。例如基址为 `https://api.example.com` 时，路径可设为 `/v1/chat/completions`。用 `THIRD_PARTY_AI_API_KEY` 注入该服务的密钥。

```powershell
$env:RAGENT_AGENT_CHAT_PROVIDER = 'third-party'
$env:RAGENT_AGENT_CHAT_MODEL = '<供应商的模型名>'
```

从仓库根目录重启 `bootstrap`。Agent 模型需要支持流式输出和工具调用。如果还要切换 Workflow 对话，在覆盖文件中把该模型加入 `ai.chat.candidates` 及相应档位。向量化、重排序和视觉问答默认仍使用百炼。

## 2. 启动中间件

```bash
docker-compose -f docker-compose.local.yml up -d
```

> 注意：本机 `docker compose` 子命令不可用，必须用 `docker-compose`（独立二进制）。

验证：

```bash
docker ps --filter "name=ragent-" --format "{{.Names}}\t{{.Status}}"
docker exec ragent-postgres psql -U postgres -d ragent -tAc "select count(*) from information_schema.tables where table_schema='public';"   # 32
docker exec ragent-redis redis-cli -a 123456 ping                                                                                          # PONG
curl -s -o /dev/null -w "%{http_code}\n" http://127.0.0.1:9000/minio/health/live                                                            # 200
docker exec ragent-mq-broker sh mqadmin clusterList -n ragent-mq-namesrv:9876                                                              # broker-a ACTIVATED
```

## 3. 初始化或升级数据库

从 Agent 仓库根目录启动 Compose，再执行：

~~~bash
docker exec ragent-postgres psql -U postgres -d ragent -f /opt/courseshare-db/bootstrap_courseshare_pg.sql
~~~

空库会创建基础表和演示数据。已有库会保留数据，并依次补上课程绑定、学习任务、题库和用户模型配置。脚本可以重复执行。生产环境请替换本地演示账号和中间件凭证。

## 4. 编译并启动

从 Agent 仓库根目录运行，`JAVA_HOME` 指向 JDK 17。与业务后端联调时，将 Agent 的 RAGENT_OPEN_API_ENABLED 设为 true，并为两个服务设置同一个随机 RAGENT_OPEN_API_KEY，至少 32 字符。部署时仅允许业务网关访问 Agent 开放接口。

```powershell
.\mvnw.cmd -pl 'bootstrap,mcp-server' -am -DskipTests package
```

在两个终端中依次启动 MCP 和 Agent。独立 Agent 控制台使用部署模型时，在 Agent 终端按第 1 节配置凭据。

```powershell
& "$env:JAVA_HOME\bin\java.exe" -jar mcp-server/target/mcp-server-0.0.1-SNAPSHOT.jar
& "$env:JAVA_HOME\bin\java.exe" -jar bootstrap/target/bootstrap-0.0.1-SNAPSHOT.jar
```

日志里应出现：

```text
AgentScope MCP 服务已连接, server=default, tools=23
Started RagentApplication in ~20 seconds
```

## 5. 配置意图树（MCP 工具挂载开关）

**关键**：23 个 MCP 工具不会自动挂给模型。`AgentToolCatalog` 会与意图树取交集，
而 `t_intent_node` 初始化后是**空表** —— 所以默认只有 3 个内置工具可用。

给要开放的工具各插一条（`kind=2` 表示 MCP，必须是叶子节点）：

```sql
INSERT INTO t_intent_node
  (id, intent_code, name, level, parent_code, description, mcp_tool_id, kind, sort_order, create_time, update_time, deleted)
VALUES
  ('9000000000000000001', 'MCP_CURRENT_DATE', '查询当前日期', 1, NULL,
   '查询当前日期与时间，可指定时区，默认 Asia/Shanghai', 'current_date', 2, 1, now(), now(), 0);
```

然后**清 Redis 缓存并重启主服务**（意图树有 `IntentTreeCacheManager`）：

```bash
docker exec ragent-redis redis-cli -a 123456 FLUSHDB
```

> 工具 ID 不是随便写的，必须与 MCP 服务端 `listTools()` 返回的一致。
> 拿全量清单：查 `mcp-server` 各 `*McpExecutor` 的 `TOOL_ID`。

## 6. 验证

```bash
# 登录（sa-token 的 header 名是 Authorization，不是 Bearer 前缀）
curl -s -X POST http://127.0.0.1:9090/api/ragent/auth/login \
  -H "Content-Type: application/json" -d '{"username":"admin","password":"admin"}'

# 对话（SSE）
curl -N -G "http://127.0.0.1:9090/api/ragent/agent/v1/chat" \
  --data-urlencode "question=今天几号？请用工具查询准确日期" \
  -H "Authorization: <上一步的 token>"
```

期望：事件流中出现 `current_date` 与「查询当前日期」，最终回答给出正确日期。可先在管理台探活百炼 `qwen-plus`，再上传一份小文档并提问，检查入库、检索和引用。

### 运行回归测试

启动中间件并初始化测试数据库后，从仓库根目录执行 `.\mvnw.cmd test`。RAG 模块的 Spring 应用测试使用 Workflow 引擎，Agent 模块另行验证 ReAct 引擎。

- 配好测试模型后，用 `-Dragent.test.live-models=true` 启用查询改写、意图分类和 Embedding 的真实调用测试。
- 准备专用 Milvus 测试实例后，用 `-Dragent.test.milvus=true` 启用旧版 Milvus 测试。发票样例入库另需 `-Dragent.test.invoice-file=<样例文件的绝对路径>`。

## 7. 已知坑

| 现象 | 原因 | 处理 |
| --- | --- | --- |
| broker 反复重启，日志只有 NPE | 容器以 uid 3000 运行，store 卷属主是 root | compose 里加 `user: "0:0"`（已配） |
| broker JVM 卡死无输出 | 脚本按内存自动算堆，下限 8G + `AlwaysPreTouch` | `JAVA_OPT_EXT=-Xms512m -Xmx512m -Xmn256m`（已配） |
| `Agent人设内容不允许为空` | 用了旧版 init_data，`t_agent_prompt` 为空 | 改用 `resources/database/init_data_pg.sql` |
| 模型说"没有工具能查日期" | 意图树为空，MCP 工具未挂载 | 见第 5 节 |
| 对话返回 401 或 403 | 模型 API 密钥或访问权限有误 | 核对启动进程的 `BAILIAN_API_KEY`、百炼地域及覆盖文件，然后重启 |

## 8. 迁移 Ollama 知识库

默认模型 ID `qwen-emb-8b` 对应百炼 `text-embedding-v4`，维度为 1536。已用该模型完成索引的知识库可继续使用。用 Ollama 的 `qwen-emb-local` 索引过的库需要重新向量化，即使旧向量也是 1536 维。

```sql
SELECT id, name, collection_name
FROM t_knowledge_base
WHERE deleted = 0 AND embedding_model = 'qwen-emb-local';
```

空库可在管理台将嵌入模型改成 `qwen-emb-8b`。已有分块的库请新建使用 `qwen-emb-8b` 的知识库，重新导入原始文档，验证分块和课程问答后再切换相关课程的知识库绑定。保留旧库直到验证完成。

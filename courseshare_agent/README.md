# 课享 AI 能力层（courseshare_agent）

「课享」学习助手项目的 **AI 能力引擎**：基于 Agentic RAG 架构的 Java 应用，为前端（H5 / 微信小程序）与业务后端提供对话、知识库、出题、学习任务等 AI 能力。

## 能力概览

- **AI 对话**：SSE 流式输出，ReAct 智能体编排，工具调用（MCP），确认卡机制
- **知识库**：多格式文档解析（PDF / Word / PPT 本地解析）、向量化入库、混合检索与 Rerank
- **智能出题**：从课程资料一键生成套卷，落库题库、错题本、答题判分
- **学习任务**：资料切片加工、学习档案
- **视觉问答**：拍照问课件（图片 ≤10MB，SSE 透传）
- **模型接入**：默认使用阿里云百炼 API，支持其他 OpenAI 兼容对话服务
- **管理台**：模型配置、知识库管理、题库管理、学习任务监控

## 仓库关系

| 仓库 | 地址 | 职责 |
|---|---|---|
| 前端 + 业务后端 | `https://gitee.com/levin_jiaoyufei/couresshare` | uni-app 前端、Spring Boot 业务后端、比赛文档 |
| 本仓库 | `https://gitee.com/levin_jiaoyufei/courseshare_agent` | AI 能力层引擎 + 管理前端 |

调用链：前端 → 业务后端(8080) `/api/ai/*` → 本引擎(9090) SSE → 百炼 API / 知识库 / mcp-server(9099)。

## 模块结构

| 模块 | 说明 |
|---|---|
| `bootstrap` | 启动入口（9090，上下文 `/api/ragent`） |
| `agent` | ReAct 智能体、SSE 事件桥、工具编目、人设/记忆 |
| `rag` | 解析管线、知识库、出题与学习（study）服务 |
| `system` | 用户、模型配置（含用户级自定义模型） |
| `infra-ai` | 模型接入层（OpenAI 兼容客户端、热加载、探活） |
| `framework` | 上下文、通用组件 |
| `mcp-server` | 文件系统等 MCP 工具（9099） |
| `frontend` | 管理台（React / Vite） |

## 快速启动

> 详细步骤与排坑见 `docs/local-agent-runbook.md`；完整交接文档见 couresshare 仓 `docs/项目交接文档.md`。

```bash
# 1. 中间件（PostgreSQL / Redis / MinIO / RocketMQ，需先启动 Docker Desktop）
docker compose -f docker-compose.local.yml up -d

docker exec ragent-postgres psql -U postgres -d ragent -f /opt/courseshare-db/bootstrap_courseshare_pg.sql

# 2. 在启动引擎的环境中设置百炼 API Key（PowerShell 用 $env:BAILIAN_API_KEY）
export BAILIAN_API_KEY='<你的百炼 API Key>'

# 3. mcp-server（9099）→ 引擎（9090）
#    java -Dfile.encoding=UTF-8 -jar bootstrap/target/bootstrap-0.0.1-SNAPSHOT.jar --server.port=9090

# 4. 业务后端 8080 与前端 8081 见 couresshare 仓
```

| 端口 | 服务 |
|---|---|
| 9090 | 本引擎（`/api/ragent`） |
| 9099 | mcp-server |
| 5432 / 6379 / 9000 / 9876 | PostgreSQL / Redis(123456) / MinIO / RocketMQ（Docker） |

## 关键配置

课享网关联调需要为 Agent 设置 RAGENT_OPEN_API_ENABLED=true，并在两端注入同一个至少 32 字符的随机 RAGENT_OPEN_API_KEY。Agent 默认仅监听本机。分机部署时通过 RAGENT_BIND_ADDRESS 指定内网地址，并限制访问来源。

- `BAILIAN_API_KEY` 供默认的对话、向量化、重排序和视觉问答使用。
- `config/ai-override.yaml` 可覆盖 `ai.*`，已由 Git 忽略。Workflow 配置可通过 `POST /admin/model-config/reload` 重载。Agent 主模型通过 `RAGENT_AGENT_CHAT_PROVIDER` 和 `RAGENT_AGENT_CHAT_MODEL` 选取供应商和模型，修改后需重启。
- 从 Ollama 迁移时，按[启动手册](docs/local-agent-runbook.md)重新索引使用 `qwen-emb-local` 的知识库。
- 默认在有精排分且最高分达到下限时引用课程资料。更换 reranker 后可用 RAGENT_MIN_RERANK_SCORE 重新校准，本地无精排模式可显式设为 0。
- 注意：本机诊断端口须 `curl --noproxy '*'`（本机代理会让 localhost 返回 502）

## 相关文档

- `docs/课享AI学习助手-参赛方案.md`
- `docs/课享与Agent平台贯通方案.md`
- `docs/项目功能检测报告.md`
- `docs/local-agent-runbook.md`

## License

本项目基于开源项目 [nageoffer/ragent](https://github.com/nageoffer/ragent)（Apache-2.0）二次开发，遵循原许可证开源。

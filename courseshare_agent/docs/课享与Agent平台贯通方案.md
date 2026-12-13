# 课享 × Agent 平台 贯通方案

> 版本 v1 ｜ 2026-10-28
> 课享：`D:\classshare\classshare`（Spring Boot 3.2.4 + JPA + MySQL + uni-app）
> Agent 平台：`D:\idea1\IntelliJ IDEA 2024.3.1\ragent`（Spring Boot 3.2.x + MyBatis-Plus + PostgreSQL + PGVector）

---

## 0. 一页结论

| 问题 | 结论 |
|:--|:--|
| 谁调谁 | **课享后端做 AI 网关**，C 端不直连 Agent 平台 |
| 账号怎么通 | 不打通登录体系。Agent 侧按 `openid` **首次调用时自动建号**（`t_user.username = cs:<openid>`） |
| 资料怎么进库 | 课享上传成功后**异步**调 Agent 入库，一门课 = 一个知识库 |
| 题目存哪 | Agent 是题库主库；课享只存**用户作答快照**（`exams.content` + `ragent_set_id`） |
| 本地大模型 | **完全移除**，对话/出题/向量/精排全部走阿里云百炼 |
| 最大风险 | 现有知识库用的是本地 `qwen-emb-local` 向量模型，**Ollama 一停就检索不出来**，必须换 `text-embedding-v4` 并重建 |

---

## 1. 现状对照

### 1.1 技术栈

| 维度 | 课享 | Agent 平台 |
|:--|:--|:--|
| 语言/框架 | Java 17 + Spring Boot 3.2.4 | Java 17 + Spring Boot 3.2.x |
| ORM | Spring Data JPA | MyBatis-Plus |
| 数据库 | MySQL（schema.sql，18 张表） | PostgreSQL + PGVector |
| 缓存/队列 | 无 | Redis + RocketMQ |
| 认证 | JWT（`Authorization: Bearer`） | Sa-Token（`Authorization: <token>`） |
| 用户主键 | `openid`（微信生态） | `t_user.id`（雪花）+ `username` |
| 文件 | 本地磁盘 `uploads/`，静态暴露 `/uploads/**` | MinIO / S3 |
| 前端 | uni-app（H5 + 小程序）+ admin | React + Vite（管理后台 + 用户端） |

### 1.2 课享侧关键表

```
users        openid(PK) / username / password_hash / role(student|teacher) / teacher_certified
courses      id / name / teacher / dept / semester / board(course|kaoyan|kaogong) / status
materials    id / course_id / title / file_name / file_url / file_size_bytes / uploader_openid / status
exams        id / openid / course_id / title / exam_type(practice|mock) / content(JSON) / score
```

### 1.3 Agent 侧关键表

```
t_user               id / username / password / role
t_knowledge_base     id / name / embedding_model / collection_name
t_knowledge_document id / kb_id / doc_name / status / chunk_count
t_knowledge_chunk    id / doc_id / content ...
t_exercise_set       id / title / question_count / created_by / options(JSON)
t_exercise           id / set_id / stem / options / answer_index / explanation
t_agent_conversation / t_agent_message
```

---

## 2. 贯通目标（业务视角）

用户在课享里选一门课，能做三件事，全部基于**这门课自己的资料**：

1. **问**：对课程提问，答案标注来自哪份资料、哪一页/哪一章
2. **练**：点"生成练习"，得到这门课的题目（可下载、可在题库刷）
3. **补**：答错的题能再问"为什么"，或针对性重出题

对应的三条链路：**入库 → 问答 → 出题**。

---

## 3. 总体架构

```
┌──────────────────────────────┐
│  uni-app（学生端 / 教师端）    │
│  课程详情页：提问 / 生成练习    │
└──────────────┬───────────────┘
               │ JWT（课享签发）
┌──────────────▼───────────────┐         ┌──────────────────┐
│  课享后端（业务主系统）        │         │  MySQL           │
│  AiGatewayController          │◄───────►│  users/courses/  │
│   ├ /api/ai/chat              │         │  materials/exams │
│   ├ /api/ai/exercises         │         └──────────────────┘
│   ├ /api/ai/ask-followup      │
│   └ 资料上传后异步入库          │
└──────────────┬───────────────┘
               │ X-App-Key + X-External-User（服务间，非用户 token）
┌──────────────▼───────────────┐         ┌──────────────────┐
│  Agent 平台（AI 中台）         │         │ PostgreSQL       │
│  /open/v1/chat                │◄───────►│ t_user / 课程绑定 │
│  /open/v1/exercises           │         │ t_knowledge_*    │
│  /open/v1/kb/docs             │         │ t_exercise_*     │
│  AppKey 拦截器 → JIT 建号      │         └──────────────────┘
└──────────────┬───────────────┘
               │
        ┌──────▼──────┐
        │ 阿里云百炼    │  qwen-plus（对话/出题）
        │             │  text-embedding-v4（向量）
        └─────────────┘  qwen3-rerank（精排，可选）
```

**为什么不让前端直连 Agent 平台**：
- C 端要多维护一套登录态，用户会看到两套账号
- Agent 平台的管理接口（建库、删文档、跑任务）会暴露
- 跨域、SSE 透传、配额控制都要在浏览器做，难做

---

## 4. 数据映射

| 课享 | Agent | 说明 |
|:--|:--|:--|
| `users.openid` | `t_user.username = "cs:" + openid` | 首次调用自动建号，`password` 填随机串（禁止走密码登录） |
| `users.name` | `t_user.username` 的展示名 | 建号时同步，改名不回刷 |
| `courses.id` | `t_course_kb_binding.course_id` → `kb_id` | 新增映射表，一门课一个知识库 |
| `materials.id` | `t_knowledge_document.id` | 新增 `t_course_kb_binding` 同级的 `doc_id` 映射，或直接复用 material id |
| `exams.content` | `t_exercise_set.id` | exam 里存 `ragentSetId` + 题目快照，用户作答只写课享 |
| `course_id` | 检索范围 | 问答/出题都限定在该课绑定的 kb 内 |

### 新增映射表（Agent 侧）

```sql
CREATE TABLE t_course_kb_binding (
    id          VARCHAR(20) PRIMARY KEY,
    course_id   VARCHAR(64) NOT NULL,      -- 课享 courses.id
    kb_id       VARCHAR(20) NOT NULL,      -- t_knowledge_base.id
    course_name VARCHAR(120) NOT NULL DEFAULT '',
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted     SMALLINT NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX uk_course_binding ON t_course_kb_binding (course_id) WHERE deleted = 0;
```

---

## 5. 接口契约

### 5.1 Agent 平台新增：`/open/v1/**`（服务间调用）

鉴权：`X-App-Key: <共享密钥>`，不走 Sa-Token。
用户：`X-External-User: <openid>`，拦截器据此 JIT 建号并写入 `UserContext`。

| 方法 | 路径 | 入参 | 出参 |
|:--|:--|:--|:--|
| POST | `/open/v1/kb/sync` | `{courseId, courseName}` | `{kbId}`（不存在则建库） |
| POST | `/open/v1/kb/docs` | multipart 或 `{kbId, docId, fileName, fileUrl}` | `{docId, status}` |
| GET | `/open/v1/kb/docs/{docId}` | - | `{status, chunkCount}` |
| POST | `/open/v1/chat` | `{courseId, question, sessionId?}` | SSE（沿用现有 `meta/message/block/finish` 协议） |
| POST | `/open/v1/exercises` | `{courseId, count, types[], difficulty?}` | `{setId, title, questions[], markdown}` |
| GET | `/open/v1/exercises/{setId}` | - | 套卷详情（只读，供课享补题） |

### 5.2 课享新增：`/api/ai/**`（用户态，JWT）

| 方法 | 路径 | 说明 |
|:--|:--|:--|
| POST | `/api/ai/chat` | 透传 SSE，参数 `{courseId, question, conversationId?}` |
| POST | `/api/ai/exercises` | 生成练习，返回题目 + `setId`，同时落 `exams` |
| POST | `/api/ai/exams/{examId}/submit` | 提交作答，算分写 `exams.score` |
| GET | `/api/ai/exams/{examId}` | 取答卷（题目 + 我的答案） |

---

## 6. 分阶段实施

### P0（1~2 天）· 先把"能不能通"跑通

| # | 事项 | 位置 | 验收 |
|--:|:--|:--|:--|
| 1 | **向量模型切云端**：`text-embedding-v4`（1024/1536 维），重建知识库 | Agent | 新建库能检索出内容 |
| 2 | **彻底移除本地模型依赖**：`ai.chat.candidates` 去掉 `qwen3-local`，`agent.chat` 保持 `bailian/qwen-plus` | Agent | 断网环境下 Ollama 不启动也能跑 |
| 3 | `/open/v1/**` AppKey 拦截器 + JIT 建号 | Agent | curl 带 AppKey 能聊天 |
| 4 | 课程 → 知识库映射表 + 建库接口 | Agent | 传 courseId 返回 kbId |
| 5 | 课享 `RagentClient`（WebClient + SSE） | 课享 | 单测能拿到回答 |

### P1（3~5 天）· 三条业务链路

| # | 事项 | 关键点 |
|--:|:--|:--|
| 6 | 资料上传 → 异步入库 | 文件在课享本地磁盘，Agent 同机可直接读绝对路径；跨机则先传到 MinIO 再给 URL |
| 7 | 课程内问答（SSE 透传） | 检索限定 `courseId` 绑定的 kb，不让它串到别的课 |
| 8 | 生成练习 → 落 exams | 题目快照存 `content`，防止 Agent 侧改题导致历史答卷对不上 |
| 9 | uniapp 入口 | 课程详情页加「AI 助教」「生成练习」两个按钮 |

### P2（1 周）· 学习闭环

| # | 事项 |
|--:|:--|
| 10 | 错题本：按 `course_id + 知识点` 聚合错题 |
| 11 | 针对错题重出（题干去重 + 只覆盖薄弱知识点） |
| 12 | 教师端：看本课问答热词、高频错题（教学反馈） |
| 13 | 引用溯源 UI：答案里的「第 3 章 · P12」可跳到原资料 |

---

## 7. 关键技术难点（提前避坑）

### 7.1 检索必须限定在"这门课"

现有 `RetrievalEngine` 是**全库召回**（所有知识库一起查）。课程隔离有两级做法：

- **省事**：一个知识库装全部资料，靠 `metadata.course_id` 过滤 —— 需要改检索 SQL 加过滤条件，PGVector 查询要带 `WHERE metadata->>'course_id' = ?`
- **干净**：一门课一个 collection —— 检索时只查这个 collection，天然隔离

**建议选后者**：改造量小（只是多库切换），且课程资料量差别大时不会互相稀释。P0 的第 4 项就是为它铺路。

### 7.2 课享文件在本地磁盘

`courseshare-backend/uploads/` 是本地目录，`GET /uploads/**` 静态暴露。Agent 同机可直接读绝对路径；如果将来分机部署，必须改成对象存储（MinIO/OSS），否则 Agent 读不到。

### 7.3 SSE 两跳

uni-app 到课享是 HTTP，课享用 WebClient 转发 Agent 的 SSE。**注意不要缓冲整个响应**，要逐帧 flush；uni-app 的 `uni.request` 不支持流式，需改用 `fetch` + `ReadableStream` 或降级为"一次性返回 + loading"。

**建议**：移动端第一版先做**非流式**（等全文返回再渲染），体验损失可接受，实现简单一倍。

### 7.4 造题来源要标清

知识库没命中时现在会**降级用通用知识出题**。课享里必须把这个状态透出来（"本套题未使用课程资料"），否则学生会把通用题当课件重点。

---

## 8. 需要你提供 / 申请的东西

### 8.1 必须（没有就跑不起来）

| # | 项目 | 用途 | 在哪申请 | 备注 |
|--:|:--|:--|:--|:--|
| 1 | **阿里云百炼 API Key** | qwen-plus 对话/出题 + text-embedding-v4 向量 + qwen3-rerank 精排 | 百炼控制台 → API-KEY 管理 | **已有**（写在 `ragent/config/ai-override.yaml`），贯通后课享不直接用它，只 Agent 用 |
| 2 | **服务间共享密钥** | 课享 ↔ Agent 的 `X-App-Key` | 自己生成一个 32 位随机串 | 我生成也行 |
| 3 | **两个服务的访问地址** | 课享后端内网地址、Agent 地址 | 你提供 | 课享默认 `8080`，Agent 默认 `9090`（`/api/ragent` 前缀） |

### 8.2 可选

| # | 项目 | 何时需要 |
|--:|:--|:--|
| 4 | MinerU API Key | 课件是**扫描版 PDF** 时（文字版 PDF/Word/PPT 本地解析就够） |
| 5 | 对象存储（OSS/MinIO） | 两个服务分机部署时，课享资料要先上云 |
| 6 | 高德/腾讯地图 Key | 不需要（跟本方案无关） |

### 8.3 成本估算（百炼，按 ¥0.8/百万输入 token 粗算）

| 场景 | 量级 | 成本 |
|:--|:--|:--|
| 一门课 20 份资料入库 | 每份 2 万 token 切块 + 向量 | 约 ¥0.5~1 |
| 一次问答 | 输入 ~1.5 万 token（含检索） | 约 ¥0.015 |
| 生成 10 道题 | 输入 1 万 + 输出 2 千 | 约 ¥0.02 |
| 一个班 50 人 × 每天 5 次问答 | 250 次/天 | 约 ¥4/天 |

按学生规模先跑小范围，账单可控。

---

## 9. 与"Agent 不再用本地大模型"的落地清单

| 位置 | 现状 | 改成 |
|:--|:--|:--|
| `agent.chat.provider/model` | `bailian/qwen-plus` | ✅ 已改 |
| `StudyTaskServiceImpl.PREFERRED_MODEL` | `qwen-plus` | ✅ 已改 |
| `ExerciseGenerationServiceImpl.PREFERRED_MODEL` | `qwen-plus` | ✅ 已改 |
| `ai.chat.tiers.*.candidates` | standard 档含 `qwen3-local`（末位兜底） | 删除该项（要保留兜底能力就留在最后，但本地模型必须已启动才不会拖慢） |
| `ai.embedding.default-model` | `qwen-emb-8b`（= bailian `text-embedding-v4`） | ✅ **已经是云端**，但**旧库 `demo1` 是用 `qwen-emb-local` 建的**，必须重建 |
| `ai.rerank` | `qwen3-rerank`（百炼） | ✅ 已是云端 |
| `agent.chat.reasoning-visible` | `false` | ✅ 保持（思考链会复述人设） |
| 开机自启 `ragent-ollama.bat` | 启动文件夹里 | **删除**，彻底断掉本地模型 |

> ⚠️ **最容易被忽略的一步**：新建知识库默认就用云端向量（`qwen-emb-8b`），但**已存在的库是用本地 `qwen-emb-local` 建的**（1536 维，Ollama 一停就查不出东西）。不同模型的向量空间不能混用，必须整库重建：
> 1. 建新库（`embeddingModel` 选 `qwen-emb-8b`）
> 2. 原资料重新上传解析
> 3. 删旧库
>
> 目前只有 3 份文档，几分钟的事；生产环境要预留重建窗口。

---

## 10. 风险清单

| 风险 | 影响 | 应对 |
|:--|:--|:--|
| 向量模型切换后旧库作废 | 已有资料要重新入库 | 只有 3 份文档，代价可忽略；生产环境要预留重建窗口 |
| 课享 JWT 与 Agent Sa-Token 不兼容 | 无法直接透传用户身份 | 走 AppKey + `X-External-User`，Agent 内部 JIT 建号 |
| 学生上传无关文件进课程库 | 检索被污染 | 教师审核后才入库；或先入"待审"库，通过后再合 |
| 大班高频问答成本 | 账单上涨 | 按 openid 限流（如 30 次/小时）+ 缓存高频问题 |
| SSR/小程序不支持流式 | 体验差 | 第一版做非流式，后续 WebSocket 或 fetch 流 |

---

## 11. 下一步

按 P0 的 5 项推进，我可以直接动手的是：

1. Agent 侧：AppKey 拦截器、JIT 建号、`/open/v1/**` 三个核心接口、课程映射表
2. Agent 侧：向量模型切 `text-embedding-v4` + 重建库
3. 课享侧：`AiGatewayController` + `RagentClient` + `exams` 落库

你只需要给我：**两个服务的端口/地址** + **一句话确认密钥由我生成还是你给**。

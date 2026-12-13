# 课享 · 交互学习页（courseshare-learn）

把课程资料变成一页**可交互的学习页**：左边大纲、中间知识卡、下面即时判分的练习、末尾术语翻卡，可导出成单文件 HTML 离线阅读。

内容由本地 `courseshare_agent`（AI 能力层，9090 端口）生成，**网页本身是固定模板**，模型只产出结构化 JSON，不产出 HTML/CSS/JS。

---

## 一、跑起来

零依赖，不需要 `npm install`。

```bash
cd courseshare-learn
node server/proxy.mjs
# 打开 http://127.0.0.1:5178/
```

启动后默认加载 `data/demo-pack.json`（一份「栈、队列与图搜索」样例），**不接 Agent 也能看到完整效果**。

### 接上本地 Agent

1. 先按 `courseshare_agent/docs/local-agent-runbook.md` 起中间件与 9090 / 9099；
2. 启动 Agent 时设置开放接口密钥（至少 32 字符）：

```bash
# PowerShell
$env:RAGENT_OPEN_API_ENABLED = "true"
$env:RAGENT_OPEN_API_KEY = "<32位以上随机串>"
```

3. 用同一个密钥启动本项目的代理，它会注入 `X-App-Key`，浏览器不接触密钥：

```bash
# PowerShell
$env:RAGENT_OPEN_API_KEY = "<和上面同一个>"
node server/proxy.mjs
```

4. 页面顶部填课程 ID（与课享里的课程一致），点「生成学习页」。

代理目标可用环境变量覆盖：`AGENT_ORIGIN`（默认 `http://127.0.0.1:9090`）、`AGENT_CONTEXT`（默认 `/api/ragent`）、`LEARN_PORT`（默认 5178）。

---

## 二、目录与分层

严格三层，`index.html` 里没有任何内联样式和脚本。

```
index.html                    结构层：语义骨架 + 对话框 + 空态容器
assets/css/
  tokens.css                  设计令牌（墨绿 #173F35 / 金 #C8972E / 米白 #F7F4EE）
  layout.css                  两栏栅格、吸顶侧栏、窄屏单栏
  components.css              知识卡、对比表、步骤条、答题卡、翻卡、浮层
assets/js/
  api.js                      接口层：/open/v1 封装、SSE 帧解析、上传与轮询
  prompts.js                  提示词层：大纲 / 分节 / 出题三段
  pipeline.js                 生成编排：串起三阶段，单节失败只跳过该节
  schema.js                   Schema 层：extractJson + 校验收敛，坏条目丢弃
  render.js                   渲染层：数据 → DOM，全程 createElement + textContent
  interactions.js             交互层：判分、阅读进度、复习模式、toast
  export.js                   导出层：单文件 HTML（内联 CSS + 交互）
  store.js                    存储客户端：/api/packs
  app.js                      装配层：状态、连接配置、上传→生成→保存
server/
  proxy.mjs                   静态服务 + /api/packs + /open/v1 反代
  store.mjs                   学习包文件存储（原子写入 + id 校验）
data/
  demo-pack.json              离线样例学习包
  packs/                      保存的学习页，一包一文件
```

分层约定：**渲染层不做业务判断，交互层不拼 HTML，Schema 层是唯一可信入口**。新增内容形态时改 `schema.js` + `render.js` 两处即可。

---

## 三、数据流

```
上传文件 ──► POST /open/v1/kb/docs ──► 轮询 /docs/{id}/status
已有知识库 ─► GET /open/v1/kb/lookup?courseId=
                     │
                     ▼
         GET /open/v1/chat (SSE)  ×3 阶段
         ① 大纲 → ② 逐节卡片 → ③ 逐节练习
                     │
                     ▼
          normalizePack() 校验收敛
                     │
        ┌────────────┴────────────┐
        ▼                         ▼
   renderPack() 渲染         POST /api/packs 落盘
                                  │
                             #pack=<id> 可分享
```

三阶段而不是一次生成的原因：一次要求模型吐出整包 JSON，字段一多就容易缺项或截断；拆开后单节失败只丢一节，重试成本也低。

---

## 四、学习包 Schema

`normalizePack()` 的输入输出都以这个结构为准，字段缺失会被补默认值，非法条目直接丢弃。

```jsonc
{
  "meta": { "title": "", "subject": "", "source": "", "courseId": "", "generatedAt": "" },
  "outline": [{ "id": "s1", "title": "", "goal": "" }],
  "sections": [{
    "id": "s1",
    "title": "",
    "goal": "",
    "blocks": [
      { "type": "definition|analogy|example|pitfall|quote", "title": "", "text": "", "cite": { "doc": "", "snippet": "" } },
      { "type": "steps", "title": "", "items": ["", ""], "cite": {} },
      { "type": "compare", "title": "", "columns": ["", ""], "rows": [["", ""]], "cite": {} }
    ]
  }],
  "quiz": [{
    "id": "q1", "sectionId": "s1", "type": "single|multi|judge",
    "stem": "", "options": [{ "key": "A", "text": "" }],
    "answer": ["A"], "explain": "", "cite": {}
  }],
  "glossary": [{ "term": "", "def": "" }]
}
```

约束：`blocks` 至少 1 条；`compare` 至少 2 列且每行 ≥2 格；`quiz` 至少 2 个选项且 `answer` 必须是存在的选项字母；`cite.snippet` 要求摘自原文，没有依据就不给 `cite`。

---

## 五、存储接口

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/packs` | 列表，倒序，只返回摘要 |
| POST | `/api/packs` | 保存，body `{ pack, id? }` |
| GET | `/api/packs/:id` | 读取 `{ id, savedAt, pack }` |
| DELETE | `/api/packs/:id` | 删除 |

返回统一为 `{ ok: true, data }` 或 `{ ok: false, message }`。id 形如 `p-20261212075732-394i`，服务端用正则 `^p-[a-z0-9-]{6,40}$` 校验，防目录穿越。

---

## 六、已知限制

- 只验证过 Chrome / Edge；`dialog`、`backdrop-filter` 未做旧浏览器降级。
- 通过 `file://` 双击打开时，存储接口与导出（需 fetch CSS）不可用，必须走 `proxy.mjs`。
- 阅读进度只存内存，刷新归零；没有做「已读」持久化。
- 判分在前端做，答案随学习包下发，**不防作弊**，也不适合做正式考试。
- 生成质量完全取决于 Agent 的检索命中与 JSON 稳定性，前端只做兜底丢弃，不做重试编排之外的补救。
- 深色模式未实现，`tokens.css` 里没有 `prefers-color-scheme` 分支。

## 七、待完善（交接重点）

按优先级：

1. **接入真实 Agent 跑通全链路**：目前只验证到接口契约与离线渲染，`/open/v1` 的真实联调尚未完成（本地 Docker 未起）。
2. **失败重试与断点续生成**：现在单节失败即跳过，可改为「失败节重试 2 次 + 记录失败原因，允许只重生成某节」。
3. **学习包版本化**：同一门课多次生成会各自成包，缺少「同一主题的版本对比/更新」能力。
4. **导出增强**：目前克隆当前 DOM，导出的学习页没有大纲侧栏与进度；可改为数据驱动重建。
5. **错题回流**：答错记录只在页面内存里，可接 `/open/v1/exercises/attempt` 写入课享题库。
6. **移动端打磨**：900px 以下已切单栏，但侧栏顺序、翻卡高度未逐项调过。
7. **多语言与无障碍**：目前只有中文，`aria` 只覆盖了主要控件。

---

## 八、排坑

| 现象 | 原因 | 处理 |
|---|---|---|
| 点生成报 502 | 9090 没起，或代理连不上 | `curl --noproxy '*' http://127.0.0.1:9090/api/ragent/open/v1/kb/lookup?courseId=x` 看是否通 |
| 返回「AppKey 无效」 | 两端密钥不一致 | 代理与 Agent 的 `RAGENT_OPEN_API_KEY` 必须是同一个值 |
| 返回「开放接口未启用」 | Agent 没开 open-api | 启动 Agent 时设 `RAGENT_OPEN_API_ENABLED=true` |
| 生成报「大纲生成失败」 | 课程没有可检索资料 | 先上传资料并等解析完成，再生成 |
| 页面白屏 | 用了 `file://` 打开 | 必须 `node server/proxy.mjs` 后访问 127.0.0.1:5178 |

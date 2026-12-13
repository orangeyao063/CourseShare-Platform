# CourseShare 管理端 · Vue 网页版

校园资料共享平台 **管理后台** 的独立前端实现。

> 这是**管理端**网页，不包含用户端。数据统一走 **axios → Spring Boot 后端**
> （本地联调：`http://localhost:8080/api`，与用户端共用同一后端 / 数据库）；
> 不再有本地 mock 兜底，后端不可达时页面会直接显示真实报错。

## 架构

管理端不再对接云函数 / 云数据库，全部动作先打到后端，仅在网络错误 / 404 时回退本地 mock。
数据与字段形状逐项对齐 Spring Boot 后端的实体与 Controller。

```
views/                      ← 页面（零改动取数方式）
stores/data.js              ← 响应式缓存 + 取数入口（run() 统一走 adminApi）
services/adminService.js    ← REST 优先 + mock 兜底的分发层
services/restAdminService.js← axios 调后端 + 字段 reshape（唯一知道后端契约的地方）
services/api.js             ← axios 实例 + JWT 拦截器（401 清会话回登录）
mock/cloudMock.js           ← 本地兜底：模拟全部动作 + 集合（localStorage 承载）
```

后端约定（与 `courseshare-backend` 严格对齐）：

- 统一响应信封 `{ code, message, data }`，`code === 0` 表示成功，非 0 为业务错误。
- 管理员令牌走 JWT：`Authorization: Bearer <token>`，令牌失效（401）后首次请求自动退回登录页。
- 失败统一抛带 `code` 的 Error：`NETWORK`（网络不可达）/ `ENDPOINT_MISSING`（接口未部署）可兜底；
  `AUTH_INVALID` / `AUTH_REQUIRED` / `INVALID_INPUT` / `SERVER_ERROR` 不兜底，直接提示。

## 功能模块

| 模块 | 功能 |
|------|------|
| 教师审批 | 待审列表；通过（写 `teacherCertified`/`role`）；拒绝 |
| 资料治理 | 搜索与状态筛选；下架（`takenDown`）/ 恢复上架；彻底删除；查看详情；换取文件链接 |
| 举报处理 | 待处理列表；下架并结案 / 驳回（备注作为下架原因或处理说明） |
| 用户管理 | 关键词搜索（姓名/学号/学院/openid）；封禁（原因必填）/ 解封 |
| 管理员账号 | 列表、添加（账号 3-32 位 `a-z0-9_.-`、密码 ≥8 位）、删除（至少保留 1 个）、修改自己的密码（需验原密码） |
| 公告管理 | 发布（标题 ≤60 / 内容 ≤1000，可置顶）、删除（`active=false`）；列表为公开读，置顶优先、最多 20 条 |
| 语录设置 | 模块开关、轮换间隔 8-60 秒（默认 12）、首页同款轮换预览、增删改、启用切换、排序（提交完整 id 顺序） |
| 学院管理 | 整体替换语义（`replaceColleges`）：至少 1 个、最多 100 个、单个 ≤30 字、自动去重 |
| 课程管理 | 搜索；编辑（课程名 2-40 字 / 教师 ≤20 字 / 院系 / 学期 / 简介 ≤200 字）；删除（级联清理该课资料）；整体恢复默认目录 |
| 数据统计 | 用户总数 / 认证教师 / 待审核教师 / 已封禁 + 资料总数 / 已下架 |

登录为**独立管理员会话**：账号密码登录，本地只保存 `adminId` + 令牌（12 小时有效），
令牌失效后首次请求即自动退回登录页。

## 运行

```bash
npm install
npm run dev      # 本地开发，默认 http://localhost:5173
```

若 `npm run dev` 因系统应用控制策略拦截 rollup 原生模块而无法启动，可用等价的 esbuild 方案：

```bash
node build.mjs   # 用 esbuild 编译 Vue SFC 并托管 dist
```

构建静态文件：

```bash
npm run build    # 输出到 dist/
npm run preview  # 预览构建产物
```

## 登录账号

| 场景 | 账号 | 密码 |
| --- | --- | --- |
| **后端已部署且可达** | 由 Spring Boot `admins` 表管理的账号 | 由后端决定 |
| **后端不可达（兜底）** | `admin` | `admin1234`（仅本地 mock） |

> 管理端默认打真实后端；后端连不上时自动用本地演示数据兜底，登录页提示文案会随之变化。
> 演示密码单独存放于「模拟密码表」，管理员记录本身只含非敏感字段；真实环境由服务端哈希存储，永不下发前端。

## 技术栈

- Vue 3（`<script setup>` SFC）
- Vue Router 4（hash 模式，便于直接部署到任意子路径）
- Pinia（状态管理）
- axios（REST 调用层）
- Vite 5 / esbuild（双构建方式）

## 目录结构

```
src/
├── main.js
├── App.vue
├── router/            # 路由与登录守卫
├── styles/            # 设计令牌 + 全局样式
├── components/        # Icon：统一单色线性图标
├── services/          # adminService（REST+mock 分发）+ restAdminService（后端契约）+ api（axios）+ appError
├── mock/
│   ├── seed.js        # 初始数据：种子课程/学院/用户/资料…（兜底用）
│   └── cloudMock.js   # 本地兜底：模拟全部动作 + 集合
├── utils/format.js    # ISO 时间与文件大小展示
├── stores/
│   ├── auth.js        # 管理员会话（adminId + token）
│   └── data.js        # 视图取数入口（响应式缓存）
└── views/
    ├── Login.vue
    └── admin/
        ├── AdminLayout.vue   # 侧边栏 + 顶栏布局
        ├── Teachers.vue
        ├── Materials.vue
        ├── Reports.vue
        ├── Users.vue
        ├── AdminAccounts.vue
        ├── Notices.vue
        ├── Quotes.vue
        ├── Colleges.vue
        ├── Courses.vue
        └── Stats.vue
```

## 说明

- **图标统一走 `components/Icon.vue`**：单色线性（`stroke: currentColor`、1.6 描边、24 视窗），
  不使用任何 emoji —— emoji 自带色彩与立体感，与「纯扁平 + 编辑部配色」冲突。
- 后端不可达时，所有读 / 写动作回退到本地 mock 并落盘 `localStorage`，刷新后保留；
  恢复后端连接后，数据以真实后端为准。
- 想重置本地兜底数据，在浏览器控制台执行 `localStorage.clear()` 后刷新即可。

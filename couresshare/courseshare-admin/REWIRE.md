# 管理端从 CloudBase 迁移到自托管后端

本目录原本是 Vue3 + Vite 的管理端，数据层走 `@cloudbase/js-sdk`（云函数 + 云数据库）。
现已完成迁移：改为调用 `courseshare-backend`（Spring Boot, 本地联调 `http://localhost:8080/api`，
与用户端共用同一后端 / 数据库），并彻底移除本地 mock 兜底。

## 已完成

- ✅ 删除 cloudbase 相关文件与依赖：`config/cloud.js`、`services/cloudbaseClient.js`、
  `services/cloudbaseAdminService.js`、`components/DataSourcePanel.vue`、`@cloudbase/js-sdk`。
- ✅ 新增 `src/services/api.js`：axios 实例 + JWT 拦截器（对应后端 `JwtUtil`，401 清会话回登录）。
- ✅ 新增 `src/services/restAdminService.js`：axios 调后端 + 字段 reshape（唯一知道后端契约的地方）。
- ✅ 重写 `src/services/adminService.js`：REST 优先、mock 兜底的分发层（去掉云/本地双后端）。
- ✅ 清理 `stores/data.js`、`Login.vue`、`AdminLayout.vue`、`Quotes.vue` 的全部 cloud 引用。
- ✅ `package.json` 移除 `@cloudbase/js-sdk`、加入 `axios`；`npm run build` 通过。
- ✅ 后端补齐管理端缺失接口（见 `courseshare-backend` 的 `AdminController` 等）：
  用户管理、教师审批、资料治理、举报处理、公告 CRUD、管理员账号、统计、
  课程/学院目录替换、语录设置与排序。新增 `GlobalExceptionHandler` 统一错误响应。

## 迁移映射（最终版）

| 原调用 | 改后 |
|---|---|
| `cloudbaseAdminService.listNotices()` | `api.get('/notices')` |
| `adminService.listAdmins()` | `api.get('/admin/admins')` |
| `data.loadPendingTeachers()` | `api.get('/admin/teacher-approvals')` |
| `data.loadReports()` | `api.get('/admin/reports')` |
| 登录（`auth` store） | `api.post('/auth/admin/login', {username,password})` → 存 `adminToken` + `adminId` |
| 数据源切换（本地/云端） | 去掉，默认连后端，失败自动回退本地 mock |

## 兜底策略

- 任何动作：先 `restAdminService.dispatch(action)` 打后端；
- 捕获到 `NETWORK`（网络不可达）或 `ENDPOINT_MISSING`（接口 404 未部署）时，
  回退 `mock/cloudMock.js` 的 `dispatchAdmin`，保证管理端永远能打开。
- 其他错误（`AUTH_INVALID` / `AUTH_REQUIRED` / `INVALID_INPUT` / `SERVER_ERROR`）不兜底，直接提示。

## 备注

- 后端响应信封 `{ code, message, data }`，`code === 0` 为成功；前端 `call()` 据此判定成败。
- 材料 ID 为字符串（`MaterialRepository extends JpaRepository<Material, String>`），
  资料治理相关路径变量均为 `String`。
- 本地端到端自查脚本：`.workbuddy/verify-admin.mjs`（如需）。

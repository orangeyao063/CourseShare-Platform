# CourseShare 自托管后端（Spring Boot）

管理端 + 用户端共用的 REST 后端，替换原 CloudBase 云函数 / 云数据库。

## 技术栈
- Spring Boot 3.2 / Java 17
- Spring Data JPA + MySQL 8
- Spring Security 6（JWT 无状态鉴权）
- jjwt 0.12

## 模块映射
| 原 CloudBase | 现在 |
|---|---|
| 云函数（login/admin/courseAction/...） | `controller/*` + `service/AuthService` |
| 集合（users/admins/courses/materials/...） | `entity/*` + `repository/*`（对应 `courseshare-sql/schema.sql`） |
| 客户端直接读写 | 全部走 REST + JWT，服务端权威 |

## 角色模型
- `ROLE_USER` / `ROLE_TEACHER`：H5 网页端用户
- `ROLE_ADMIN` / `ROLE_SUPER`：管理端管理员（`/api/admin/**` 受保护）

## 运行
```bash
# 1. 建库
mysql -u root -p < ../courseshare-sql/schema.sql
# 2. 改 application.yml 里的数据库连接账号密码
# 3. 启动
./mvnw spring-boot:run        # 或 mvn spring-boot:run
```
默认端口 8080。管理端登录：`POST /api/auth/admin/login {username,password}`。

## 当前进度
- ✅ 完整实体层（15 张表）+ JPA 仓库 + 安全框架 + 认证登录
- ✅ 基础 CRUD/查询控制器（课程/资料/学院/公告/语录/举报/讨论/用户/管理员）
- ⏳ 业务规则迁移（快照 CAS、内容安全、教师审批流、封禁审计、幂等键等）待从云函数 Core 逐一平移
- ⏳ 文件上传（资料存储）、统计聚合接口

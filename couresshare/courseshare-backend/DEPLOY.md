# CourseShare 部署指南

本仓库包含三个部分，共用**同一个后端和数据库**：

| 目录 | 角色 | 技术栈 |
|---|---|---|
| `courseshare-admin` | 管理端（网页） | Vite + Vue3 |
| `courseshare-uniapp` | 用户端 | UniApp（H5 网页版） |
| `courseshare-backend` | 后端 API | Spring Boot |

部署目标：**管理端、用户端 H5、后端 API 收敛到同一个域名 + HTTPS**，这样前端同源访问 `/api`，无需后端开启 CORS。

数据库建表与初始管理员已合并在仓库根目录的 `schema.sql` 中（一次性建库建表 + 幂等插入首条 `admin/super`）；生产 Nginx 反代示例见本目录下的 `nginx.conf`。

---

## 0. 前置要求

- JDK 17+（注意：本机 `JAVA_HOME` 指向的 `D:\IDE\jdk17\...` 已不存在，可用 IDEA 自带 JBR 或自行安装 JDK 17）
- Maven 3.8+
- MySQL 8（字符集 utf8mb4）
- Nginx（做 HTTPS 终止 + 反向代理）

---

## 1. 构建前端

### 管理端 admin
```bash
cd courseshare-admin
npm install
npm run build          # 产出 dist/
```

### 用户端 uniapp（H5）
```bash
cd courseshare-uniapp
npm install
npm run build:h5      # 产出 dist/build/h5/（脚本已自动设置 UNI_INPUT_DIR 并复制 static/）
```

> 重建前若产物目录已存在，先删掉 `dist/` 再构建（否则 uni build 的清理步骤在部分环境会被安全策略拦截）：
> ```bash
> rm -rf dist          # Windows 可用：Remove-Item dist -Recurse -Force
> npm run build:h5
> ```

## 2. 部署后端

```bash
cd courseshare-backend
mvn -DskipTests package   # 产出 target/courseshare-backend-0.1.0.jar
```

运行（用环境变量注入生产密钥与数据库，**切勿把真实密钥写进仓库**）：

```bash
export COURSESHARE_JWT_SECRET="一段至少32位的随机串(可用 openssl rand -base64 48)"
export COURSESHARE_DB_URL="jdbc:mysql://127.0.0.1:3306/courseshare?useUnicode=true&characterEncoding=utf-8&serverTimezone=Asia/Shanghai"
export COURSESHARE_DB_USER="db_user"
export COURSESHARE_DB_PASSWORD="db_password"

# 河南农业大学统一授权（当前为测试应用；正式上线前换成正式应用凭据）
export COURSESHARE_HENAU_APP_ID="nd4f60c50ae22887bc"
export COURSESHARE_HENAU_APP_SECRET="***REMOVED***"
# 学校已分配的回调地址（已登记白名单；不配则用 application.yml 里的同一默认值）
export COURSESHARE_HENAU_REDIRECT_URI="https://courseshare.henau.edu.cn/api/auth/henau/callback"
export COURSESHARE_FRONTEND_BASE="/h5/"

java -jar target/courseshare-backend-0.1.0.jar --server.port=8080
```

> **统一身份认证说明**（协议规范见仓库根目录 `HENAU_OAUTH.md`）：
> - 回调地址 `https://你的域名/api/auth/henau/callback` 需要先在河南农大统一授权侧登记，未登记会直接报 redirect_uri 不合法；
> - 该授权系统不是标准 OAuth2/OIDC，**不依赖 HTTP 状态码**，后端按响应体 `status === "success"` 判定成功（代码已实现，勿改成按状态码判断）；
> - 登录成功后后端只下发一次性 ticket，由前端换取 JWT，令牌不会出现在 URL 上；
> - 首次登录会自动建号（`users.openid = h_<henau_openid>`），并以 `henau_openid` 为稳定主键，学号变化不会串号。

> 不加 `--server.port=8080` 时该 jar 会读到随机端口，**务必显式传入 8080**，与 Nginx 反代一致。
> 生产建议用 systemd / supervisor 守护进程，并配置开机自启。

---

## 3. 初始化数据库

```bash
mysql -u<user> -p courseshare < ../schema.sql   # 仓库根目录的 schema.sql（建表 + 初始管理员）
```

脚本会幂等插入首条超级管理员：`admin` / `admin123`（首次登录后请改密码）。
其余业务数据请用 `mysqldump` 从源库导出并在目标库 `source` 恢复。

---

## 4. 配置 Nginx

1. 把本目录（`courseshare-backend`）下的 `nginx.conf` 中的 `your-domain.com` 换成你的域名；
2. 把 `ssl_certificate` / `ssl_certificate_key` 换成证书路径；
3. 把 `/var/www/admin`、`/var/www/h5` 换成实际部署目录：
   - `courseshare-admin/dist` → `/var/www/admin`
   - `courseshare-uniapp/dist/build/h5` → `/var/www/h5`
4. 启用并校验：
   ```bash
   sudo ln -s /path/to/courseshare-backend/nginx.conf /etc/nginx/conf.d/courseshare.conf
   sudo nginx -t && sudo nginx -s reload
   ```

Nginx 会把 `/api` 同源反代到 `127.0.0.1:8080`，前端无需任何跨域配置。

---

## 5. 部署后自检

1. 浏览器打开 `https://your-domain.com/` → 管理端登录页，用 `admin / admin123` 登录；
2. 打开 `https://your-domain.com/h5/` → 用户端 H5，能拉到课程/公告；
3. 检查后端日志无 `Invalid CORS request`、无 `401/403` 异常。

---

## 6. 安全清单（上线前必做）

- [ ] `COURSESHARE_JWT_SECRET` 已设置为强随机值（否则 token 可被伪造）
- [ ] 数据库密码不是 `123456`，且只允许内网/本地访问
- [ ] HTTPS 证书有效、HTTP 已强制跳转 HTTPS
- [ ] 首条管理员密码已修改

# Picture

智能协同图片管理平台：公共图库、图片审核、私有/团队空间、成员权限、分享链接、相似/颜色检索、裁剪与 AI 扩图、会员兑换和空间统计分析。

前后端放在同一个仓库中：

```
picture/
├── backend/    后端：Spring Boot 2.7、MyBatis-Plus、MySQL 8（可选 Redis、腾讯云 COS）
│   ├── sql/                  建表与升级脚本
│   ├── src/main/java/...     controller / service / domain / manager / model 等
│   └── docker-compose.yml    一键部署（MySQL + Redis + 后端 + 前端）
└── frontend/   前端：Vue 3、TypeScript、Vite、Ant Design Vue、Pinia
    ├── src/api/              接口调用（部分由 OpenAPI 生成）
    ├── src/pages/            页面
    └── e2e/                  Playwright 端到端测试
```

## 快速启动（本地开发）

需要 JDK 21、Maven 3.8+、MySQL 8、Node.js 22.18+ 或 24.12+。

**1. 初始化数据库**（全新数据库；已有数据库请看 [backend/README.md](backend/README.md) 的升级说明）

```powershell
mysql -uroot -p -e "CREATE DATABASE IF NOT EXISTS yx_picture CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
```

```powershell
cd backend; mysql -uroot -p yx_picture -e "source sql/create_table.sql"
```

**2. 启动后端**（在 `backend/` 目录，端口 `8123`）

```powershell
$env:DB_PASSWORD = '你的数据库密码'
```

```powershell
mvn spring-boot:run
```

接口地址 `http://localhost:8123/api`，接口文档 `http://localhost:8123/api/doc.html`。

**3. 启动前端**（另开一个终端，在 `frontend/` 目录）

```powershell
npm ci
```

```powershell
npm run dev
```

浏览器打开 `http://127.0.0.1:5173`。开发服务器会把 `/api` 和 WebSocket 请求代理到后端。

**4. 设为管理员**：先在页面注册账号，再执行下面的 SQL，然后退出重新登录。

```powershell
mysql -uroot -p yx_picture -e "UPDATE user SET userRole='admin' WHERE userAccount='your-account';"
```

## Docker 部署

在 `backend/` 目录把 `.env.example` 复制为 `.env`，设置强密码 `DB_PASSWORD` 和 `REDIS_PASSWORD`，然后：

```powershell
cd backend; docker compose up --build
```

访问 `http://localhost:8080`。Nginx 为 `/api` 与 WebSocket 提供同源反向代理。

## 更多说明

- 后端配置项（COS 存储、AI 图像编辑、外部以图搜图、Redis 会话）、数据库升级和测试：[backend/README.md](backend/README.md)
- 前端开发、远程后端联调、类型检查与 E2E 测试：[frontend/README.md](frontend/README.md)

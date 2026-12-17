# Picture

Picture 是一个前后端一体化图片管理平台，支持公共图库、图片审核、私有与团队空间、协作编辑、AI 图片扩展、相似图片检索和容器化部署。

## 功能

- 公共图库浏览、筛选、审核、上传和批量导入
- 私有图库与团队空间、成员角色、容量配额及空间统计
- 图片裁剪、变换、颜色检索、相似度检索和分享链接
- AI 图片编辑与扩图任务
- 管理员与会员兑换码管理
- WebSocket 协作编辑与访问控制
- 本地文件或腾讯云 COS 存储，MySQL 持久化和可选 Redis 缓存

## 技术栈

- 后端使用 Java、Spring Boot、MyBatis-Plus、MySQL、Sa-Token 和 Caffeine
- 前端使用 Vue 3、TypeScript、Vite、Ant Design Vue 与 Pinia
- 部署使用 Docker Compose 和 Nginx

## 仓库结构

```text
backend/          Java 后端、数据库脚本和容器配置
frontend/         Vue 前端与端到端测试
docker-compose.yml 本地或服务器容器编排
.env.example      部署环境变量模板
```

## 本地开发

需要 JDK 21、Maven 3.8+、MySQL 8、Node.js 22.18+ 或 24.12+。

1. 创建数据库并初始化表结构。

```powershell
mysql -uroot -p -e "CREATE DATABASE IF NOT EXISTS yx_picture CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
cd backend
mysql -uroot -p yx_picture -e "source sql/create_table.sql"
```

2. 配置数据库环境变量并启动后端。

```powershell
$env:DB_PASSWORD = '你的数据库密码'
cd backend
mvn spring-boot:run
```

后端接口位于 `http://localhost:8123/api`。

3. 安装前端依赖并启动开发服务器。

```powershell
cd frontend
npm ci
npm run dev
```

访问 `http://127.0.0.1:5173`。开发服务器会将 API 和 WebSocket 请求代理到本地后端。

## Docker 部署

将 `.env.example` 复制为 `.env`，设置安全的 `DB_PASSWORD`，再从仓库根目录运行：

```powershell
docker compose up --build
```

前端默认通过 `http://localhost:8080` 访问。COS、AI 图片服务及图片搜索均为可选配置，具体变量见 `.env.example` 和 [后端配置说明](backend/README.md)。

## 验证

后端测试在 `backend/` 目录执行 `mvn test`。前端构建和测试命令见 [前端说明](frontend/README.md)。

# picture 运行指南

## 本地启动（Windows PowerShell）

准备 JDK 21、Maven 3.9、Node.js 24 和运行中的 MySQL 8（3306）。本地文件存储可直接使用。Redis、COS 和 AI 图片接口可按需配置。 以下两个终端都从仓库根目录打开。

### 终端一 · 数据库和后端

先进入 backend 目录。仅首次使用空库时执行两条 mysql 命令，已有数据时跳过建库和导入。

```powershell
Set-Location backend
mysql -h 127.0.0.1 -P 3306 -u root -p -e "CREATE DATABASE IF NOT EXISTS yx_picture CHARACTER SET utf8mb4"
mysql -h 127.0.0.1 -P 3306 -u root -p --default-character-set=utf8mb4 yx_picture -e "source sql/create_table.sql"
```

每次启动在 backend 目录执行以下命令，输入本机 MySQL 密码，等待日志出现 Started。

```powershell
$env:DB_USERNAME = 'root'
$env:DB_PASSWORD = [System.Net.NetworkCredential]::new('', (Read-Host 'MySQL password' -AsSecureString)).Password
$env:SERVER_ADDRESS = '127.0.0.1'
$env:SERVER_PORT = '8123'
mvn.cmd spring-boot:run
```

### 终端二 · 前端

```powershell
Set-Location frontend
npm.cmd ci  # 首次运行或锁文件变化后执行
npm.cmd run dev -- --host 127.0.0.1 --port 5173 --strictPort
```

打开 [首页](http://127.0.0.1:5173/)，注册并登录后创建个人空间并查看空间列表。 [健康检查](http://127.0.0.1:5173/api/health) 返回 code 为 0 表示前端能访问后端。若代理连接失败，检查后端是否已监听 8123。关闭时在两个终端分别按 Ctrl+C。

## Docker 部署

将 `.env.example` 复制为 `.env`，设置安全的 `DB_PASSWORD`，再从仓库根目录运行：

```powershell
docker compose up --build
```

前端默认通过 `http://localhost:8080` 访问。COS、AI 图片服务及图片搜索均为可选配置，具体变量见 `.env.example` 和 [后端配置说明](backend/README.md)。

## 验证

后端测试在 `backend/` 目录执行 `mvn test`。前端构建和测试命令见 [前端说明](frontend/README.md)。

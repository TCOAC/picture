# picture 运行指南

## Windows 一键启动

双击仓库根目录的 [start-picture.cmd](start-picture.cmd)。脚本启动后端和前端，健康检查通过后打开 [Picture](http://127.0.0.1:5173/)。双击 [stop-picture.cmd](stop-picture.cmd) 关闭服务并保留数据。已运行时可重复启动。

```powershell
.\start-picture.cmd --no-open  # 只启动服务
.\stop-picture.cmd
```

需要 Python 3 和 psutil（`python -m pip install psutil`）、JDK 21、Maven 3.9、Node.js 24 和 MySQL 8 工具。请将 `mysqld`、`mysql`、`mysqladmin` 加入 PATH。

新检出的仓库默认在 `.local-demo` 下初始化演示 MySQL（13307），只导入本项目的表。已有 `local-launch.json` 时，优先使用其中的 `data_dir` 和 `mysql_port`。首次启动会在依赖缺失时运行 `npm ci`。日志也在演示数据目录中。默认使用本地存储，不依赖 Redis。

首次安装依赖可能需要几分钟，请等到窗口显示 `Ready`。如果安装中断，重新运行启动脚本即可。脚本会检查 npm 的安装记录和主要依赖，发现缺失或锁文件更新时重新执行 `npm ci`。如前端仍在运行，先用停止脚本关闭项目。

## 手动启动（使用自备数据库）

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

## 功能验证

- 在图库的高级筛选里组合标签、宽高、名称和编辑时间。管理员可在上传页按关键词采集 1 到 30 张图片，或按网页、链接采集。关键词会发送到 Bing，结果受网络和图片来源限制。仅导入有权使用的图片。
- 在团队空间邀请另一名成员并设置编辑权限。双方进入同一张图片并开启协作，一方旋转或缩放，另一方同步预览。退出协作后可交接编辑权。分享弹窗提供二维码和可撤销的链接。
- 空间分析支持配额、分类、标签、体积、上传趋势。管理员可在全站分析中切换到公共图库。
- 在后端设置 `AI_IMAGE_API_URL`、`AI_IMAGE_API_KEY`、`AI_IMAGE_MODEL` 对接兼容 Images Edits 的服务。扩图选择倍数后先生成预览，点击“应用结果”才会覆盖原图。外部以图搜图需要开启 `IMAGE_SEARCH_ENABLED` 并配置可公开访问的 `IMAGE_SEARCH_PUBLIC_BASE_URL`。

### 双账号协作测试

前后端启动后，在仓库根目录执行以下命令。测试会在当前数据库中创建两个随机账号、一个团队空间和一张图片，检查锁冲突、变换同步、接手和保存。

```powershell
python -m pip install requests Pillow websocket-client
python backend/tests/team_collaboration.py
```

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

## 本地演示顺序

1. 打开 [公共图库](http://127.0.0.1:5173/)，点分类和多个标签组合筛选。管理员可直接进入「批量采集」，按关键词、数量和名称前缀导入授权素材。
2. 在「我的空间」创建个人或团队空间。选一张本地图片，拖动裁剪选区，核对像素尺寸，选择分类和标签后保存。保存前可恢复原图。
3. 在详情页查看宽高比和主色，点「找同色图片」按颜色接近程度排序。空间页可看容量、图片数量、空间分析和团队成员。
4. 团队演示请用两个独立浏览器会话，分别登录空间管理员和编辑者。打开同一张图，依次点「开启实时协作」。一端旋转、缩放并保存，再点「交出编辑权」，另一端点「接手编辑」。未保存的变换在交接时重置。
5. 「上传后进入 AI 扩图」只保存图片并打开设置。点击「开始扩图」才会向模型发送图片，可能计费。核对原图与结果后再点「应用结果」。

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

在仓库根目录执行以下 PowerShell 命令。预构建部署需要 Docker Compose 2.24.4 或更新版本、JDK 21、Maven 3.9 和 Node.js 24。

```powershell
if (!(Test-Path .env)) { "DB_PASSWORD=$([guid]::NewGuid().ToString('N'))" | Set-Content .env -Encoding ascii }
Push-Location backend
mvn.cmd clean package -DskipTests
Pop-Location
Push-Location frontend
npm.cmd ci
npm.cmd run build
Pop-Location
docker compose -f docker-compose.yml -f compose.prebuilt.yml up -d
```

等待 [健康检查](http://127.0.0.1:8080/api/health) 返回 `code=0`，再打开 [云图库](http://127.0.0.1:8080/)。首次启动会创建 MySQL 数据库，图片默认保存在本地数据卷中。自定义端口可在 `.env` 设置 `PORT`。COS、百炼和外部搜索变量见 [.env.example](.env.example)。保留原数据库密码，不要提交 `.env`。

用 `docker compose logs --tail 80 backend` 查看日志。重新构建前执行 `docker compose -f docker-compose.yml -f compose.prebuilt.yml down`，停止后保留数据库和上传文件。也可直接运行 `docker compose up -d --build`，由 Dockerfile 在容器内编译源码。

### 在 Docker 中验证百炼图片服务

在本机私有的 `.env` 里设置 `DASHSCOPE_API_KEY`，再设置 `AI_IMAGE_PROVIDER=dashscope`。两个项目可以使用同一个北京地域的百炼 Key。只在后端配置。不要放入前端环境变量、源码或示例文件。更新私有配置后，在仓库根目录运行以下命令。

```powershell
docker compose -f docker-compose.yml -f compose.prebuilt.yml up -d --force-recreate backend frontend
```

1. 新建测试空间并上传一张可替换的 PNG 或 JPEG，宽高都应在 512 至 4096 像素之间。图片及提示词将提交给百炼，成功调用可能计费。
2. 打开「AI 编辑」，指定要修改的物体和目标颜色。保存后重新打开图片，确认修改已写入。模型可能调整邻近细节，需要逐像素控制时用「精确改色」。
3. 选择 1.5 倍扩图。先查看预览，确认详情仍展示原图，再点击「应用结果」。例如 768×640 的测试图扩图后应为 1152×960。刷新后检查尺寸和显示内容。
4. 接口调用方可使用 `POST /api/picture/ai/outpaint` 同步保存，或使用 `POST /api/picture/ai/outpaint/task` 提交异步任务。异步参数 `preview=true` 仅返回预览，省略或设为 `false` 会直接更新图片。用 `GET /api/picture/ai/outpaint/task?taskId=…` 查看任务结果。

## 团队空间动态分表

默认关闭。在 Docker 的 `.env` 或手动启动后端的环境变量中设置以下两项，再重建后端容器或重启所有后端实例。数据库账户需有建表权限。

```dotenv
APP_PICTURE_SHARDING=true
APP_SHARD_MIN_LEVEL=2
```

默认仅旗舰版团队空间在首次上传时创建 `picture_<空间ID>`。级别为 0、1、2，分别从普通版、专业版、旗舰版开始分表。公共图库和私人空间继续写入 `picture`。旧图片不搬迁，列表、分页和统计合并主表与相关分表。按图片 ID 读写时通过 `picture_shard_route` 定位。

关闭开关后，新图写回主表，原有分表仍可读写。请保留路由表和物理表。备份和升级表结构时需要同时处理主表和全部分表，保持列名、类型和顺序一致。可用以下 SQL 核对路由数量，结果包含逻辑删除记录。

```sql
SELECT spaceId, COUNT(*) FROM picture_shard_route GROUP BY spaceId;
```

在独立测试库中将级别改为 0 并启用分表，重启后执行以下测试。脚本会创建测试账号、空间和图片。先检查接口行为，再用上面的 SQL 确认团队空间确实产生路由。

```powershell
python -m pip install requests Pillow websocket-client
$env:PICTURE_TEST_URL = 'http://127.0.0.1:8080'
python backend/tests/sharding_smoke.py
python backend/tests/team_collaboration.py
```

## 相似图片检索

在已审核的公开图片中打开相似搜索，输入关键词并点击“按相似度找素材”。服务端仅把关键词发给 Openverse，在本地比较最多 5 张 CC0 或公有领域候选图的 dHash。距离越小，画面结构越相近。此功能无需 Key，不能代替全网反向搜图。原“外部以图搜图”依赖公网可访问的图片地址和第三方服务许可，默认关闭。

## 验证

后端测试在 `backend/` 目录执行 `mvn test`。前端构建和测试命令见 [前端说明](frontend/README.md)。

## 功能验证

- 在图库的高级筛选里组合标签、宽高、名称和编辑时间。管理员可在上传页按关键词采集 1 到 30 张图片，或按网页、链接采集。关键词会发送到 Bing，结果受网络和图片来源限制。仅导入有权使用的图片。
- 在团队空间邀请另一名成员并设置编辑权限。双方进入同一张图片并开启协作，一方旋转或缩放，另一方同步预览。退出协作后可交接编辑权。分享弹窗提供二维码和可撤销的链接。
- 空间分析支持配额、分类、标签、体积、上传趋势。管理员可在全站分析中切换到公共图库。
- 按 [README](README.md) 为后端设置百炼北京 `DASHSCOPE_API_KEY`，即可使用 AI 编辑与扩图。扩图选择倍数后先生成预览，点击“应用结果”才会覆盖原图。外部以图搜图需要开启 `IMAGE_SEARCH_ENABLED` 并配置可公开访问的 `IMAGE_SEARCH_PUBLIC_BASE_URL`。

### 双账号协作测试

前后端启动后，在仓库根目录执行以下命令。测试会在当前数据库中创建两个随机账号、一个团队空间和一张图片，检查锁冲突、变换同步、接手和保存。

```powershell
python -m pip install requests Pillow websocket-client
python backend/tests/team_collaboration.py
```

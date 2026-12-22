# 云图库前端

Vue 3、TypeScript、Vite 和 Ant Design Vue。页面包括公共图库、上传/导入、审核队列、个人作品、图片详情与裁剪编辑、AI 扩图、相似/颜色搜索、私有/团队空间、成员权限、分享、会员兑换、空间管理和统计分析。

## 本地开发

需要 Node.js 22.18+ 或 24.12+。在 Windows 上可直接使用[仓库根目录的启动脚本](../RUNNING.md)。如需单独调试前端，先按[手动启动指南](../RUNNING.md#手动启动使用自备数据库)初始化 MySQL 并启动后端（端口 `8123`），再启动前端。

### 1. 安装依赖

首次运行或 `package-lock.json` 变化后执行：

```powershell
npm ci
```

### 2. 启动开发服务器

```powershell
npm run dev
```

浏览器打开 `http://127.0.0.1:5173`。修改代码后页面会自动热更新。

### 3. 确认前后端已联通

开发服务器把 `/api` 和 WebSocket 请求代理到 `http://127.0.0.1:8123`。以下请求返回 `"code":40100`（未登录）说明代理正常；连接失败则说明后端没有启动：

```powershell
curl.exe http://127.0.0.1:5173/api/user/get/login
```

### 后端不在本机时

代理地址固定为 `http://127.0.0.1:8123`。如果后端在别的地址，设置 `VITE_API_ORIGIN` 让浏览器直接请求后端（不经过代理），并在后端把前端地址加进 `APP_CORS_ALLOWED_ORIGINS`，否则会被跨域拦截：

```powershell
$env:VITE_API_ORIGIN = 'http://192.168.1.10:8123'; npm run dev
```

### 管理员账号

页面上注册的账号默认是普通用户。设为管理员的方法见后端 README 的「设为管理员」，改完需要退出后重新登录。

## 验证与部署

```powershell
npm run type-check
npm run build
npm run test:unit -- --run
npm run test:e2e
```

使用本机 Chrome 运行 Playwright 时，先设置 `$env:PLAYWRIGHT_CHANNEL='chrome'`，再执行 `npm run test:e2e -- --project=chromium`。

Dockerfile 会构建静态站点，Nginx 为 `/api` 与 WebSocket 提供同源反代。部署时把前端和后端放在同一目录，在后端目录复制 `.env.example` 为 `.env` 并设置强 `DB_PASSWORD`，然后执行 `docker compose up --build`。

协作编辑、私有图片地址、管理页面仍由后端逐个请求校验。AI 编辑需要后端配置图像模型服务密钥。

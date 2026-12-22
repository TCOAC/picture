# Picture

个人与团队云图库。支持图片批量导入、审核、颜色与相似图片检索、AI 扩图、多人协作编辑和空间用量分析。

| 模块 | 核心技术 |
| --- | --- |
| 后端与数据 | Java 21、Spring Boot 2.7、MyBatis-Plus、MySQL、Redis、Caffeine |
| 权限与协作 | Sa-Token、空间角色权限、WebSocket、Disruptor |
| 前端 | Vue 3、TypeScript、Vite、Ant Design Vue、Pinia |
| 存储与部署 | 本地文件、腾讯云 COS、Docker Compose、Nginx |

## Windows 快速启动

按[运行指南](RUNNING.md)准备依赖后，在仓库根目录双击 [start-picture.cmd](start-picture.cmd)。脚本会启动演示数据库和前后端，检查通过后自动打开[云图库](http://127.0.0.1:5173/)。双击 [stop-picture.cmd](stop-picture.cmd) 停止服务并保留数据。

## Redis 登录与缓存

默认使用本地会话，无需 Redis。已修复启用 Redis 后登录返回 HTTP 500 的问题。会话只保存用户 ID，后端按 ID 加载用户，WebSocket 协作也按同一 ID 校验身份。升级后若旧会话失效，重新登录即可。

<details>
<summary>启用 Redis 并验证登录</summary>

先启动 Redis。若图库已运行，先执行 `.\stop-picture.cmd`。在仓库根目录打开 PowerShell，按实际地址修改以下配置。

```powershell
$env:SESSION_STORE_TYPE = 'redis'
$env:REDIS_HOST = '127.0.0.1'
$env:REDIS_PORT = '6379'
$env:SERVER_SERVLET_SESSION_COOKIE_NAME = 'PICTURE_SESSION'
$env:SPRING_SESSION_REDIS_NAMESPACE = 'picture:session'
$env:APP_CACHE_REDIS_ENABLED = 'true'  # 可选，启用公共图库缓存
.\start-picture.cmd
```

Redis 需要密码时，在启动前设置 `REDIS_PASSWORD`。独立的 Cookie 名和命名空间可避免与同一主机的其他项目共用会话。登录后刷新“我的空间”，再在同一浏览器打开[当前用户接口](http://127.0.0.1:5173/api/user/get/login)，确认 `code` 为 `0` 且用户 ID 正确。[双账号协作测试](RUNNING.md#双账号协作测试)可验证编辑锁与交接。

</details>

## API 配置

本地上传、颜色检索和相似图片检索无需云服务。以下环境变量由后端读取。更改配置后重启图库。

<details>
<summary>AI 编辑与扩图</summary>

1. 在 [OpenAI 项目控制台](https://platform.openai.com/api-keys) 创建 API Key，确认项目有[图片编辑接口](https://developers.openai.com/api/reference/resources/images/methods/edit)的权限和额度。其他兼容服务需支持 multipart 上传 `image` 和 `mask`，并返回 `data[0].b64_json` 或 `data[0].url`。
2. 在仓库根目录的 PowerShell 中执行以下命令，按提示输入密钥。若服务正在运行，请先停止。示例仅在当前终端及其子进程生效。

```powershell
$env:AI_IMAGE_API_URL = 'https://api.openai.com/v1/images/edits'
$env:AI_IMAGE_MODEL = 'gpt-image-2.6-flare'
$env:AI_IMAGE_API_KEY = [System.Net.NetworkCredential]::new('', (Read-Host 'API Key' -AsSecureString)).Password
.\start-picture.cmd
```

3. 上传一张允许发送给服务商的测试图片，在详情页选择“AI 扩图”。检查预览后再点“应用结果”。生成预览也可能计费。

如果已有本地配置，核对 `backend/config/application-local.yml` 和 `backend/src/main/resources/application-local.yml` 中的 `app.ai.image-api-url`、`app.ai.model` 和 `app.ai.api-key`。这两个文件均由 Git 忽略。已在本地文件中指定的值可能覆盖上述环境变量引用。

</details>

<details>
<summary>腾讯云 COS 与外部以图搜图</summary>

| 功能 | 后端环境变量 | 验证方法 |
| --- | --- | --- |
| [腾讯云 COS](https://cloud.tencent.com/document/product/436/14106) | 设置 `APP_STORAGE=cos`、`COS_BUCKET`（含 APPID）、`COS_REGION`、`COS_HOST`，使用[限定桶权限的子账号](https://cloud.tencent.com/document/product/436/30749)设置 `COS_SECRET_ID` 和 `COS_SECRET_KEY` | 上传新图后查看原图和缩略图。切换存储不会迁移已有文件，建议先用测试库验证。 |
| 百度外部以图搜图 | 设置 `IMAGE_SEARCH_ENABLED=true` 和 `IMAGE_SEARCH_PUBLIC_BASE_URL=https://gallery.example.org`，将示例域名替换为自己的公网根地址 | 用无痕窗口检查公开图片的 `/api/media/文件名` 可直接访问。搜索会向百度发送图片 URL，结果取决于第三方接口是否接受请求。 |

无需开放整个存储桶或私人空间。密钥不要写进前端、README 或受 Git 跟踪的配置。

</details>

[配置与部署](RUNNING.md) · [后端](backend/) · [前端](frontend/)

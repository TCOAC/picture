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

[Docker 部署](RUNNING.md#docker-部署) · [团队空间动态分表](RUNNING.md#团队空间动态分表) · [相似图片检索](RUNNING.md#相似图片检索)

## 首页演示

1. 在「精选图库」按分类浏览，或搜索「小屋」。打开「山间小屋」可切换原图、AI 改色和 AI 扩图。示例保存在本地，切换时不会调用模型。
2. 点击「登录后保存与编辑」。已有账号可直接登录，本机也可点「体验账号」，保存随机账号和密码后点「注册并登录」。登录后会回到刚才的预览。
3. 点击「保存到私人空间并编辑」。没有私人空间时会创建一个，保存后可以裁剪、精确改色或使用 AI 工具。重新执行 AI 编辑或扩图可能产生费用。

示例与用户上传的图片分开展示。示例图片的来源链接见预览窗口，私人空间里的副本可从「我的空间」再次打开。

## 管理员操作

管理员登录后可在「用户管理」新增、搜索、编辑和删除用户，在「图片审核」通过或驳回图片，在「空间管理」修改名称、等级和配额。「全站分析」可切换全站与公共图库，「会员」可生成兑换码。普通体验账号无管理权限。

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

## 精确改色与素材采集

- **精确改色**　打开有编辑权限的图片，选择「精确改色」，点击要替换的颜色。默认只匹配相连的同色像素，取消勾选可替换全图同色区域。调整容差可覆盖近似色。预览在浏览器内完成，不调用模型。确认后以无损 PNG 替换原图，超过 2 MB 时停止保存。
- **AI 编辑**　适合用文字改变画面内容。需要指定 RGB 值并保留构图时，使用精确改色。
- **管理员采集**　进入上传页的批量采集，关键词默认发送至 [Openverse](https://openverse.org/)，也可切换到 Bing。Openverse 仅检索 CC0 和公共领域标记的缩略图。请检查每一条导入结果及原图授权。
- **本机网络**　启动脚本让 Java 使用操作系统代理设置。素材服务连接超时时可检查系统代理，修改设置后重启后端。

## API 配置

本地上传、颜色检索和相似图片检索无需云服务。以下环境变量由后端读取。更改配置后重启图库。

<details>
<summary>AI 编辑与扩图</summary>

1. 在[阿里云百炼北京控制台](https://bailian.console.aliyun.com/cn-beijing/model/settings/api-key)创建 API Key，确认该业务空间能调用[万相图像编辑 `wanx2.1-imageedit`](https://help.aliyun.com/zh/model-studio/wanx-image-edit-api-reference)。可复用 AI Code Forge 的同一把 Key。
2. 如果已配置 `DASHSCOPE_API_KEY`，直接重启后端即可。也可在仓库根目录用 PowerShell 临时设置，已运行时请先停止服务。

```powershell
$env:DASHSCOPE_API_KEY = [System.Net.NetworkCredential]::new('', (Read-Host 'DashScope API Key' -AsSecureString)).Password
.\start-picture.cmd
```

3. 上传一张宽高各为 512 至 4096 像素、大小不超过 2 MB 的测试图。在详情页选择“AI 编辑”并输入指令，成功后会替换原图。“AI 扩图”先生成预览，点击“应用结果”才会替换原图。

后端会把原图和描述发给百炼，无需公开图片或配置 COS。请只使用允许上传的内容。生成预览也可能计费。

已有 Images Edits 服务地址时，默认保留旧服务。设置 `AI_IMAGE_PROVIDER=dashscope` 可指定百炼。要继续使用兼容服务，请配置 `AI_IMAGE_PROVIDER=compatible`、`AI_IMAGE_API_URL`、`AI_IMAGE_API_KEY` 和 `AI_IMAGE_MODEL`。请勿把百炼 Key 填入第三方服务配置。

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

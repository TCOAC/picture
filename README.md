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

[配置与部署](RUNNING.md) · [后端](backend/) · [前端](frontend/)

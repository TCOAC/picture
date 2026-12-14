# 构建阶段：安装依赖并执行类型检查 + 生产构建，产物在 /app/dist。
FROM node:24-alpine AS build
WORKDIR /app
COPY package*.json ./
RUN npm ci
COPY . .
RUN npm run build

# 运行阶段：只保留静态文件，由 Nginx 提供页面并反代 /api。
FROM nginx:1.27-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80

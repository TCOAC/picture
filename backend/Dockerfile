# 构建阶段：先只拷贝 pom.xml 预热依赖缓存，源码变化时不必重新下载全部依赖。
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -q -DskipTests package

# 运行阶段：以非 root 用户 gallery 运行，上传文件写入 /app/data/uploads（compose 中的持久卷）。
FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system --uid 10001 gallery && mkdir -p /app/data/uploads && chown -R gallery:gallery /app
COPY --from=build --chown=gallery:gallery /workspace/target/picture-backend-0.0.1-SNAPSHOT.jar /app/app.jar
USER gallery
EXPOSE 8123
ENTRYPOINT ["java","-XX:MaxRAMPercentage=75","-jar","/app/app.jar"]

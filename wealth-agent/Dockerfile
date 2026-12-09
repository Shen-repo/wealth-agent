# syntax=docker/dockerfile:1

# 构建阶段：Agent 与 MCP Server 共用，通过 MAVEN_PROFILE 区分主类
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace

COPY pom.xml ./
COPY src ./src

ARG MAVEN_PROFILE=""
RUN --mount=type=cache,target=/root/.m2 \
    if [ -n "$MAVEN_PROFILE" ]; then \
        mvn -B -q -DskipTests -P"$MAVEN_PROFILE" package; \
    else \
        mvn -B -q -DskipTests package; \
    fi \
    && cp target/*.jar /workspace/app.jar

# 运行阶段：仅保留 JRE，非 root 用户运行
FROM eclipse-temurin:21-jre-alpine
ARG APP_PORT=8080
ENV APP_PORT=${APP_PORT}
WORKDIR /app

RUN addgroup -S app && adduser -S -G app app \
    && mkdir -p /app/data && chown -R app:app /app

COPY --from=build /workspace/app.jar /app/app.jar
USER app
EXPOSE ${APP_PORT}

HEALTHCHECK --interval=15s --timeout=3s --start-period=40s --retries=5 \
    CMD wget -qO- "http://127.0.0.1:${APP_PORT}/actuator/health" >/dev/null || exit 1

ENTRYPOINT ["java", "-jar", "/app/app.jar"]

# 易宸短剧后端镜像
# 构建：docker build -t yichen-drama-server:local .
# 说明：多阶段构建，构建阶段带 Maven 与 JDK，运行阶段只有 JRE，镜像更小也少攻击面。

FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src

# 先只拷 pom 与 wrapper，让依赖层可被缓存复用
COPY pom.xml .
COPY .mvn/ .mvn/
COPY mvnw .
RUN ./mvnw -B -ntp -q -DskipTests dependency:resolve

# 再拷源码编译；测试在 CI / 本地 check.sh 跑，镜像构建不重复跑
COPY src ./src
RUN ./mvnw -B -ntp -DskipTests package

FROM eclipse-temurin:21-jre

# 不用 root 跑应用：容器被拿下时至少不是 root
RUN groupadd -r app && useradd -r -g app -d /app -s /usr/sbin/nologin app
WORKDIR /app
COPY --from=build --chown=app:app /src/target/*.jar app.jar

USER app
EXPOSE 8080
# 容器与 JVM 都锁在业务时区：库是 +08:00，日志与 date 也不能是 UTC，否则排障时时间对不上
ENV TZ=Asia/Shanghai
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -Duser.timezone=Asia/Shanghai"

# 健康检查用 bash 的 /dev/tcp：JRE 镜像里没有 curl，为这个装一个包不值得。
# 401 也算通过——这里探的是端口是否在监听，鉴权是业务层的事。
HEALTHCHECK --interval=30s --timeout=3s --start-period=90s --retries=3 \
    CMD bash -c 'exec 3<>/dev/tcp/127.0.0.1/8080' || exit 1

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
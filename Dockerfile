# ---------- 构建阶段：编译 Spring Boot fat jar ----------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
COPY src ./src
RUN mvn -q clean package -DskipTests

# ---------- 运行阶段 ----------
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
EXPOSE 8080
# JAVA_OPTS 可在 docker-compose 的 .env 里调整（轻量服务器内存小，可降到 -Xms512m -Xmx1g）
ENTRYPOINT ["sh", "-c", "exec java ${JAVA_OPTS:--Xms1g -Xmx2g} -jar app.jar --spring.config.additional-location=file:/config/"]

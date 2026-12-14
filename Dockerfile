# ---- 构建 ----
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B -DskipTests package

# ---- 运行 ----
FROM eclipse-temurin:21-jre
ENV LANG=C.UTF-8 \
    TZ=Asia/Shanghai \
    WASTELINK_STORAGE_DIR=/app/data/files \
    JAVA_OPTS="-XX:MaxRAMPercentage=75 -Dfile.encoding=UTF-8"
RUN useradd --system --uid 1001 wastelink && mkdir -p /app/data && chown -R wastelink /app
WORKDIR /app
COPY --from=build /src/target/wastelink.jar app.jar
USER wastelink
VOLUME /app/data
EXPOSE 8080
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]

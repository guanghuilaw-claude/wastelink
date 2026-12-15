# 构建
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
RUN mvn -q dependency:go-offline
COPY src ./src
RUN mvn -q -DskipTests package

# 运行
FROM eclipse-temurin:21-jre
ENV LANG=C.UTF-8 TZ=Asia/Shanghai
# PDF 导出用的中文字体
RUN apt-get update && apt-get install -y --no-install-recommends fonts-wqy-zenhei && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY --from=build /src/target/wastelink.jar app.jar
RUN useradd -r wastelink && mkdir -p /app/data && chown wastelink /app/data
USER wastelink
VOLUME /app/data
ENV REPORT_DIR=/app/data/reports
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]

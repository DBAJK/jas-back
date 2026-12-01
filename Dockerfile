# jas-back 이미지 : JDK 17 빌드 → JRE 17 실행
# 비밀값은 실행 때 환경변수로 (JAS_DB_PASSWORD · JAS_JWT_SECRET · JAS_MCP_TOKEN)

FROM eclipse-temurin:17-jdk AS build
WORKDIR /src

# 의존성 먼저 (캐시)
COPY gradlew settings.gradle build.gradle ./
COPY gradle ./gradle
RUN sed -i 's/\r$//' gradlew && chmod +x gradlew \
    && ./gradlew --no-daemon -q dependencies > /dev/null

COPY src ./src
RUN ./gradlew --no-daemon -q bootJar \
    && cp "$(ls build/libs/*.jar | grep -v -- '-plain.jar')" /src/app.jar


FROM eclipse-temurin:17-jre
WORKDIR /app

# root 아닌 사용자로 실행
RUN groupadd --system jas && useradd --system --gid jas --no-create-home jas
COPY --from=build /src/app.jar /app/app.jar

ENV TZ=Asia/Seoul

EXPOSE 8072

USER jas

ENTRYPOINT ["java", "-Duser.timezone=Asia/Seoul", "-jar", "/app/app.jar"]

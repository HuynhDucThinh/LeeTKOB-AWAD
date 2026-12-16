# ========================================================
# STAGE 1: BUILDER (Biên dịch Spring Boot JAR bằng Gradle)
# ========================================================
FROM eclipse-temurin:21-jdk-jammy AS builder

WORKDIR /app

# Copy Gradle wrapper & build scripts trước để tận dụng Docker layer cache
COPY gradlew gradlew.bat settings.gradle.kts build.gradle.kts ./
COPY gradle/ ./gradle/
RUN sed -i 's/\r$//' ./gradlew && chmod +x gradlew && ./gradlew dependencies --no-daemon || true

# Copy mã nguồn và build executable fat JAR (bỏ qua test vì CI đã chạy ở Quality Gate)
COPY src/ ./src/
RUN ./gradlew bootJar -x test --no-daemon

# ========================================================
# STAGE 2: RUNNER (Runtime gọn nhẹ + Docker CLI cho Worker)
# ========================================================
FROM eclipse-temurin:21-jre-jammy AS runner

WORKDIR /app

# Cài curl (cho healthcheck) và docker-cli (chỉ để leetkob-worker gọi docker run/kill sandbox)
# Lưu ý: KHÔNG cài docker daemon; container API chạy non-root (UID 10001) và không mount docker.sock.
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl ca-certificates docker.io \
    && rm -rf /var/lib/apt/lists/*

# Tạo user non-root cho service API
RUN useradd -m -u 10001 leetkob

COPY --from=builder /app/build/libs/*.jar /app/app.jar

ARG GIT_COMMIT=dev
ENV LEETKOB_VERSION_COMMIT=${GIT_COMMIT}

EXPOSE 8080

HEALTHCHECK --interval=20s --timeout=5s --start-period=35s --retries=3 \
  CMD curl -fsS http://127.0.0.1:8080/v1/version || exit 1

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]

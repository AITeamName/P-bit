# 백엔드(Spring Boot) 컨테이너 이미지
# 사용처: 무료 테스트 환경(Render) · 이후 AWS(EC2 + Docker). 실행 방법은 docs/ops/deploy.md 참고

# 1단계: 빌드 — Gradle로 실행 가능한 jar를 만든다 (테스트는 CI에서 이미 돌리므로 생략)
FROM eclipse-temurin:17-jdk AS build
WORKDIR /app
# Docker 빌드에서만 Google의 Maven Central 미러를 먼저 쓴다 (Render 공유 IP 429 대응, 파일 안 설명 참고)
COPY docker/maven-mirror.gradle /root/.gradle/init.d/maven-mirror.gradle
COPY gradlew settings.gradle build.gradle ./
COPY gradle ./gradle
RUN chmod +x gradlew && ./gradlew --no-daemon dependencies > /dev/null
COPY src ./src
RUN ./gradlew --no-daemon bootJar -x test

# 2단계: 실행 — JDK 없이 JRE만 있는 가벼운 이미지에서 jar만 실행한다
FROM eclipse-temurin:17-jre
WORKDIR /app
RUN useradd --system --uid 1001 spring
COPY --from=build /app/build/libs/*.jar app.jar
USER spring
EXPOSE 8080
# 컨테이너 메모리 한도의 60%까지만 힙으로 쓴다 (Render 무료 512MB 대비, 메모리 그래프 보고 조정)
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60"
ENTRYPOINT ["java", "-jar", "app.jar"]

# Build from the repository root:  docker build -f backend/product-service/Dockerfile .

# Override the base images to use a registry mirror.
ARG MAVEN_IMAGE=maven:3.9.11-eclipse-temurin-21
ARG RUNTIME_IMAGE=eclipse-temurin:21.0.13_9-jre-alpine-3.23

FROM ${MAVEN_IMAGE} AS build
WORKDIR /workspace
# Maven needs every module POM to resolve the reactor.
COPY pom.xml ./
COPY backend/platform-common/pom.xml backend/platform-common/
COPY backend/user-service/pom.xml backend/user-service/
COPY backend/product-service/pom.xml backend/product-service/
COPY backend/order-service/pom.xml backend/order-service/
COPY backend/payment-service/pom.xml backend/payment-service/
COPY api-gateway/pom.xml api-gateway/
COPY backend/platform-common/src backend/platform-common/src
COPY backend/product-service/src backend/product-service/src
# Tests run in CI (and via scripts/mvn.sh), not during the image build.
RUN --mount=type=cache,target=/root/.m2,sharing=locked     mvn -B -ntp -pl backend/product-service -am package -DskipTests  && java -Djarmode=tools -jar backend/product-service/target/app.jar extract --layers --launcher --destination /layers

FROM ${RUNTIME_IMAGE}
RUN addgroup -S -g 10001 app && adduser -S -D -H -u 10001 -G app app
WORKDIR /app
# Ordered from least to most frequently changed, for layer reuse.
COPY --from=build /layers/dependencies/ ./
COPY --from=build /layers/spring-boot-loader/ ./
COPY --from=build /layers/snapshot-dependencies/ ./
COPY --from=build /layers/application/ ./
USER 10001:10001
EXPOSE 8082
HEALTHCHECK --interval=10s --timeout=5s --start-period=90s --retries=6   CMD wget -qO /dev/null http://127.0.0.1:8082/actuator/health/readiness || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-XX:+ExitOnOutOfMemoryError", "-Duser.timezone=UTC",   "org.springframework.boot.loader.launch.JarLauncher"]

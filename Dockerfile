# syntax=docker/dockerfile:1

# ─────────────────────────────────────────────────────────────────────────────
# Stage 1 — build
#
# The build toolchain (JDK, Maven, source, test dependencies) stays in this
# stage and is thrown away. Shipping a JDK and your source code to production
# hands an attacker a compiler and your business logic.
# ─────────────────────────────────────────────────────────────────────────────
FROM eclipse-temurin:25-jdk-alpine AS build
WORKDIR /build

# Dependencies are copied and resolved before the source. Docker caches layers,
# so editing a .java file no longer re-downloads the whole dependency tree —
# it turns a five-minute rebuild into a twenty-second one.
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -B dependency:go-offline

COPY src/ src/
# Tests already ran in CI as a separate, visible step. Re-running them here
# would hide failures inside an opaque docker build log.
RUN ./mvnw -B clean package -DskipTests -Dspotless.check.skip=true

# Split the fat jar into layers that change at different rates, so a code-only
# change ships a few hundred KB instead of the full ~60 MB image.
RUN java -Djarmode=tools -jar target/payment-service-*.jar extract --layers --launcher --destination extracted

# ─────────────────────────────────────────────────────────────────────────────
# Stage 2 — runtime
# ─────────────────────────────────────────────────────────────────────────────
FROM eclipse-temurin:25-jre-alpine AS runtime

RUN apk add --no-cache curl \
    # Run as an unprivileged user. If the process is compromised, the attacker
    # lands as `appuser` with no package manager and no write access to the app.
    && addgroup --system --gid 1001 appgroup \
    && adduser --system --uid 1001 --ingroup appgroup appuser

WORKDIR /app

COPY --from=build --chown=appuser:appgroup /build/extracted/dependencies/ ./
COPY --from=build --chown=appuser:appgroup /build/extracted/spring-boot-loader/ ./
COPY --from=build --chown=appuser:appgroup /build/extracted/snapshot-dependencies/ ./
COPY --from=build --chown=appuser:appgroup /build/extracted/application/ ./

USER appuser
EXPOSE 8080

ENV JAVA_TOOL_OPTIONS="\
    -XX:MaxRAMPercentage=75.0 \
    -XX:+UseContainerSupport \
    -XX:+ExitOnOutOfMemoryError \
    -Djava.security.egd=file:/dev/./urandom"

# Kubernetes uses its own probes, but this keeps `docker ps` honest locally.
HEALTHCHECK --interval=30s --timeout=3s --start-period=40s --retries=3 \
    CMD curl -fsS http://localhost:8080/actuator/health || exit 1

# NOT `java -jar app.jar`. Layered extraction produces an exploded directory
# layout (dependencies/, spring-boot-loader/, application/) with no jar file to
# run — the whole point is that each layer is a separate, cacheable Docker layer.
# The manifest's Main-Class is what stitches them back together at runtime.
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]

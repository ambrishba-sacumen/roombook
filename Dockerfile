# ---------- Stage 1: build the jar ----------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build

# Dependencies first: this layer is cached until pom.xml changes, so code-only changes rebuild fast.
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B -q package -DskipTests

# ---------- Stage 2: run it on a slim JRE as a non-root user ----------
FROM eclipse-temurin:21-jre
WORKDIR /app

# Fixed uid/gid so file ownership and Kubernetes runAsUser settings are predictable.
RUN groupadd --system --gid 10001 app \
 && useradd --system --uid 10001 --gid app --no-create-home --shell /usr/sbin/nologin app

COPY --from=build --chown=app:app /build/target/roombook-*.jar app.jar

USER app
EXPOSE 8081

# Cap the heap at 75% of the container's memory limit instead of the JVM's default 25%.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]

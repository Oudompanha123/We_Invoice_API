# We-Invoice API: build the jar with Gradle, run it on a small Java 17 runtime.
# Render builds this file from the repository root. Configuration comes from environment
# variables (see .env.prod.example); nothing secret is baked into the image.

# ---- build
FROM eclipse-temurin:17-jdk AS build
WORKDIR /src

# Gradle wrapper and build files first, so dependencies stay cached until they change
COPY gradlew settings.gradle build.gradle ./
COPY gradle ./gradle
RUN chmod +x gradlew && ./gradlew --no-daemon dependencies > /dev/null

COPY src ./src
# Tests run in CI / before pushing; the image build only packages the app
RUN ./gradlew --no-daemon bootJar -x test \
    && cp build/libs/*-SNAPSHOT.jar /src/app.jar

# ---- run
FROM eclipse-temurin:17-jre
WORKDIR /app

# Unprivileged user; the upload folder is the default FILE_SERVER_PATH (mount a disk there to keep files)
RUN useradd --system --uid 10001 --home /app weinvoice \
    && mkdir -p /app/upload-files \
    && chown -R weinvoice /app
COPY --from=build --chown=weinvoice /src/app.jar /app/app.jar
USER weinvoice

ENV SPRING_PROFILES_ACTIVE=prod \
    FILE_SERVER_PATH=/app/upload-files \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"

# Render sets PORT (the app reads SERVER_PORT, then PORT); 9001 elsewhere
EXPOSE 9001
ENTRYPOINT ["java", "-jar", "/app/app.jar"]

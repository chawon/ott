FROM eclipse-temurin:25-jdk AS build
WORKDIR /app

# Verify the filtered context without reading configuration contents.
RUN --mount=type=bind,target=/build-context \
    dev_config="$(find /build-context \( -name 'application-local.*' -o -name '.env*' \) -print -quit)" && \
    if [ -n "$dev_config" ]; then \
        echo 'Development-only configuration in API build context' >&2; \
        exit 1; \
    fi

COPY apps/api/gradlew gradlew
COPY apps/api/gradle gradle
COPY apps/api/build.gradle.kts apps/api/settings.gradle.kts ./
COPY apps/api/src src
RUN chmod +x gradlew
RUN ./gradlew bootJar -x test

FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=build /app/build/libs/*.jar app.jar
ENV JAVA_OPTS=""
EXPOSE 8080
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]

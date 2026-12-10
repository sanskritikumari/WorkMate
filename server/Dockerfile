# Multi-stage build of the WorkMate server. Build from the repository root:
#   docker build -f server/Dockerfile -t workmate-server .
FROM gradle:8.7-jdk17 AS build
WORKDIR /src
COPY . .
# configure-on-demand: only the server and the shared module are configured (no Android SDK needed)
RUN gradle --no-daemon -Dorg.gradle.configureondemand=true :server:bootJar -x test

FROM eclipse-temurin:17-jre-alpine
RUN addgroup -S workmate && adduser -S workmate -G workmate
USER workmate
WORKDIR /app
COPY --from=build /src/server/build/libs/workmate-server.jar app.jar
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s CMD wget -qO- http://localhost:8080/actuator/health || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]

# syntax=docker/dockerfile:1
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /workspace
COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -q -B dependency:go-offline
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -q -B package -DskipTests

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /workspace/target/flowable-practice-*.jar app.jar
RUN useradd --system --uid 1001 flowable
USER flowable
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "/app/app.jar"]

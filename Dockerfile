FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY . .
ARG SERVICE_MODULE
RUN test -n "$SERVICE_MODULE" && mvn -B -f "$SERVICE_MODULE/pom.xml" -DskipTests package \
    && cp "$SERVICE_MODULE/target/${SERVICE_MODULE}-1.0.0-SNAPSHOT.jar" /workspace/app.jar

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /workspace/app.jar app.jar
RUN useradd --system --create-home --uid 10001 spring && chown -R spring:spring /app
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]

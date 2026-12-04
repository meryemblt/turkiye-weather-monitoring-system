# Build stage
FROM maven:3.9.9-eclipse-temurin-17 AS build

WORKDIR /build

COPY pom.xml .

RUN mvn -B dependency:go-offline

COPY src ./src

RUN mvn -B clean package -DskipTests


# Runtime stage
FROM eclipse-temurin:17-jre

WORKDIR /app

COPY --from=build \
    /build/target/weather-persistence-service-0.0.1-SNAPSHOT.jar \
    app.jar

USER 10001:10001

ENTRYPOINT ["java", "-jar", "/app/app.jar"]

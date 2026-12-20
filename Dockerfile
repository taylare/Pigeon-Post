# Stage 1: build the jar with Maven (cached dependency layer first for faster rebuilds)
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B -DskipTests package

# Stage 2: small runtime image, running as a non-root user
FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system --no-create-home pigeon
COPY --from=build /build/target/pigeon-post-*.jar app.jar
USER pigeon
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]

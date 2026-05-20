# Stage 1: Build
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /workspace/microservices

COPY pom.xml ./pom.xml
COPY shared/events/pom.xml ./shared/events/pom.xml
COPY shared/events/src     ./shared/events/src
COPY api-gateway/pom.xml ./api-gateway/pom.xml
COPY api-gateway/src     ./api-gateway/src
COPY auth-service/pom.xml         ./auth-service/pom.xml
COPY product-service/pom.xml      ./product-service/pom.xml
COPY inventory-service/pom.xml    ./inventory-service/pom.xml
COPY order-service/pom.xml        ./order-service/pom.xml
COPY notification-service/pom.xml ./notification-service/pom.xml

# 1. Install parent POM (non-recursive) so pluginManagement is available
RUN mvn install -N -DskipTests
# 2. Install shared-events into local repo
RUN mvn install -pl shared/events -DskipTests
# 3. Compile and repackage this service as executable Spring Boot JAR
RUN mvn package spring-boot:repackage -pl api-gateway -DskipTests

# Stage 2: Run
FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /workspace/microservices/api-gateway/target/*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]

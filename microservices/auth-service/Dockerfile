# Stage 1: Build
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /workspace/microservices

COPY pom.xml ./pom.xml
COPY shared/events/pom.xml ./shared/events/pom.xml
COPY shared/events/src     ./shared/events/src
COPY auth-service/pom.xml ./auth-service/pom.xml
COPY auth-service/src     ./auth-service/src
COPY api-gateway/pom.xml          ./api-gateway/pom.xml
COPY product-service/pom.xml      ./product-service/pom.xml
COPY inventory-service/pom.xml    ./inventory-service/pom.xml
COPY order-service/pom.xml        ./order-service/pom.xml
COPY notification-service/pom.xml ./notification-service/pom.xml

RUN mvn install -N -DskipTests
RUN mvn install -pl shared/events -DskipTests
RUN mvn package spring-boot:repackage -pl auth-service -DskipTests

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /workspace/microservices/auth-service/target/*.jar app.jar
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "app.jar"]

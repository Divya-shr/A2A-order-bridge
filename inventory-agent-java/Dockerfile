FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build

COPY inventory-agent-java/pom.xml .
COPY inventory-agent-java/src ./src
RUN mvn -B -DskipTests package

FROM eclipse-temurin:17-jre
WORKDIR /app
RUN mkdir -p /app/data

COPY --from=build /build/target/inventory-agent-java-0.0.1-SNAPSHOT.jar app.jar

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]

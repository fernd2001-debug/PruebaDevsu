FROM maven:3.9.9-eclipse-temurin-21 AS build
ARG SERVICIO
WORKDIR /build
COPY BaseDatos.sql .
COPY ${SERVICIO}/pom.xml app/
COPY ${SERVICIO}/src app/src
WORKDIR /build/app
RUN mvn -B package

FROM eclipse-temurin:21-jre
COPY --from=build /build/app/target/*.jar /app.jar
USER 10001
ENTRYPOINT ["java","-jar","/app.jar"]

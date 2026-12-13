FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY Be/demo/pom.xml .
COPY Be/demo/src/main src/main
COPY Fe/ src/main/resources/static/
COPY Fe/super_index.html src/main/resources/static/index.html
RUN mvn -B -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /src/target/*.jar app.jar
RUN mkdir uploads && chown 10001:10001 uploads
USER 10001
EXPOSE 8080
ENTRYPOINT ["java","-XX:TieredStopAtLevel=1","-jar","app.jar"]

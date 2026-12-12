FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY . .
RUN chmod +x gradlew && ./gradlew --no-daemon bootJar
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/build/libs/*-SNAPSHOT.jar app.jar
RUN groupadd -r diary && useradd -r -g diary diary
USER diary
EXPOSE 8081
ENTRYPOINT ["java","-jar","/app/app.jar"]

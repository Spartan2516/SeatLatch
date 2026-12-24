FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
# The Maven wrapper verifies the checksum of the zip distribution, so it needs unzip.
RUN apt-get update && apt-get install -y --no-install-recommends unzip && rm -rf /var/lib/apt/lists/*
COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY app/pom.xml app/
COPY benchmark/pom.xml benchmark/
COPY app/src app/src
RUN sh ./mvnw -B -ntp -pl app package -DskipTests

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S seatlatch && adduser -S -G seatlatch seatlatch
USER seatlatch
WORKDIR /app
COPY --from=build /src/app/target/seatlatch-app-exec.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]

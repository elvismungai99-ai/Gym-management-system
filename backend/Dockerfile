# ---- Build -------------------------------------------------------------------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B -DskipTests package && cp target/*.jar /src/app.jar

# ---- Run as an unprivileged user on a minimal JRE ----------------------------
FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S gym && adduser -S gym -G gym
WORKDIR /app
COPY --from=build /src/app.jar app.jar
USER gym
EXPOSE 8080
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -Djava.security.egd=file:/dev/./urandom"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]

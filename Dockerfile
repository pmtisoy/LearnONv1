# Build the Java API; the frontend is deployed separately on Vercel.
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -B dependency:go-offline
COPY src ./src
RUN mvn -B -DskipTests package

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/target/learnon-0.0.1-SNAPSHOT.jar ./app.jar
COPY supabase/prod-ca-2021.crt ./supabase/prod-ca-2021.crt
ENV SERVER_PORT=10000
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=65"
EXPOSE 10000
USER 10001:10001
ENTRYPOINT ["java", "-jar", "app.jar"]

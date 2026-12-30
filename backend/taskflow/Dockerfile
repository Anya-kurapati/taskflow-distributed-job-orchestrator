FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace
COPY backend/taskflow/mvnw ./mvnw
COPY backend/taskflow/.mvn ./.mvn
COPY backend/taskflow/pom.xml ./pom.xml
COPY backend/taskflow/src ./src
RUN chmod +x mvnw && ./mvnw -B -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
RUN groupadd --system taskflow && useradd --system --gid taskflow --home-dir /app taskflow
COPY --from=build /workspace/target/taskflow-0.0.1-SNAPSHOT.jar /app/taskflow.jar
USER taskflow
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/taskflow.jar"]

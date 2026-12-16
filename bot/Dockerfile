# Runtime image only. Build the jar first:  ./mvnw -DskipTests package
# Distroless: no shell or package manager; runs as a non-root user.
FROM gcr.io/distroless/java21-debian12:nonroot
WORKDIR /app
COPY target/attention-bot-*.jar /app/app.jar
EXPOSE 8080 8081
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70", "-XX:+UseZGC", "-XX:+ZGenerational", "-jar", "/app/app.jar"]

# Construye y empaqueta envios-api. Uso local: `docker compose up --build` (ver docker-compose.yml).
FROM eclipse-temurin:25-jdk AS build
WORKDIR /src
COPY . .
# gradlew puede venir con saltos de linea de Windows
RUN sed -i 's/\r$//' gradlew && chmod +x gradlew \
    && ./gradlew :app-service:bootJar -x test --no-daemon --console=plain

FROM eclipse-temurin:25-jre-alpine
RUN addgroup -S appgroup && adduser -S appuser -G appgroup
WORKDIR /app
COPY --from=build /src/applications/app-service/build/libs/envios-api.jar envios-api.jar
RUN chown -R appuser:appgroup /app
ENV JAVA_OPTS="-XX:MaxRAMPercentage=70 -XX:+ExitOnOutOfMemoryError -Djava.security.egd=file:/dev/./urandom"
USER appuser
EXPOSE 8080
ENTRYPOINT ["/bin/sh", "-c", "exec java $JAVA_OPTS -jar /app/envios-api.jar"]

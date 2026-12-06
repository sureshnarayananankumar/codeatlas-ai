# Build context: repository root.  docker build -f docker/backend.Dockerfile -t codeatlas-backend .
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml ./
COPY ai-engine ai-engine
COPY backend backend
COPY tests/benchmarks tests/benchmarks
# aggregator lists all modules; build only the backend and what it needs
COPY mcp-server/pom.xml mcp-server/pom.xml
COPY developer-cli/pom.xml developer-cli/pom.xml
RUN mvn -B -q -pl backend -am -DskipTests package

FROM eclipse-temurin:21-jre
RUN groupadd --system app && useradd --system --gid app --home /app app
WORKDIR /app
COPY --from=build /src/backend/target/codeatlas-backend.jar app.jar
USER app
EXPOSE 8080
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+UseSerialGC -Xss512k"
HEALTHCHECK --interval=30s --timeout=5s --start-period=90s CMD wget -qO- http://localhost:${PORT:-8080}/actuator/health || exit 1
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]

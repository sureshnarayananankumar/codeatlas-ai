# Build context: repository root.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml ./
COPY ai-engine ai-engine
COPY mcp-server mcp-server
COPY backend/pom.xml backend/pom.xml
COPY developer-cli/pom.xml developer-cli/pom.xml
RUN mvn -B -q -pl mcp-server -am -DskipTests package

FROM eclipse-temurin:21-jre
RUN useradd --system app
COPY --from=build /src/mcp-server/target/codeatlas-mcp-server.jar /app/mcp.jar
USER app
EXPOSE 8090
ENTRYPOINT ["java", "-jar", "/app/mcp.jar", "--http", "--host", "0.0.0.0", "--port", "8090"]

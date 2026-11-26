# Optional container run (issue #34). The main path stays: JDK 25 + ./mvnw spring-boot:run
#   docker build -t quad-core .
#   docker run --rm -p 8080:8080 quad-core                                   # offline mode (fixtures), no key needed
#   docker run --rm -p 8080:8080 -e ANTHROPIC_API_KEY=... quad-core          # AI mode
# Then open http://localhost:8080

FROM eclipse-temurin:25-jdk AS build
WORKDIR /src
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN ./mvnw -B -ntp -q dependency:go-offline
COPY src src
COPY frontend frontend
RUN ./mvnw -B -ntp -q package -DskipTests

FROM eclipse-temurin:25-jre
WORKDIR /app
RUN useradd --system --uid 10001 app && mkdir -p /app/.h2 && chown app /app/.h2
COPY --from=build /src/target/*.jar /app/app.jar
USER app
# auto = offline (fixtures) unless a provider key (ANTHROPIC_API_KEY, OPENAI_API_KEY, ... see README) is passed at run time;
# the key is never baked into the image. APP_AI_PROVIDER picks the provider (default anthropic).
ENV APP_AI_MODE=auto
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]

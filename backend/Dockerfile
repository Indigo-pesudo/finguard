# Used by compose.demo.yaml. Daily development runs the backend directly.
FROM eclipse-temurin:25-jdk AS build
WORKDIR /build
COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY src src
# The cache keeps downloads between builds. Tests run in CI, not here.
RUN --mount=type=cache,target=/root/.m2 sh ./mvnw -B -ntp package -Dmaven.test.skip=true

FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=build /build/target/finguard-backend-*.jar app.jar
# Not root, and unable to change its own program.
RUN useradd --system --no-create-home finguard
USER finguard
EXPOSE 8080
ENTRYPOINT ["java", "-Duser.timezone=UTC", "-jar", "app.jar"]

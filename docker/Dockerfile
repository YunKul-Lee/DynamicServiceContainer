# Build from the repository root: docker build -f docker/Dockerfile -t wheel-host .
FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY . .
RUN ./mvnw -B -ntp -DskipTests package

FROM tomcat:11-jdk21-temurin
# The watched jars run as code inside this container, so do not run it as root.
RUN useradd --system --uid 10001 wheel \
    && mkdir -p /deploy /var/wheel/loads \
    && chown -R wheel /var/wheel "$CATALINA_HOME"
COPY --from=build --chown=wheel /src/wheel-webmvc-warbase/target/wheel-webmvc-warbase-*.war /usr/local/tomcat/webapps/ROOT.war
ENV CATALINA_OPTS="-Dwheel.srcJarDirectory=/deploy -Dwheel.destJarBaseDirectory=/var/wheel/loads"
USER wheel

# El backend en una imagen: compila con Maven y deja solo el JAR sobre un Java sin compilador, con un usuario sin permisos.
# No corre las pruebas: lo hace GitHub en cada push. Cómo publicarla: README, Publicar en un VPS.
FROM eclipse-temurin:25-jdk AS compilar
WORKDIR /proyecto
COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY src src
RUN --mount=type=cache,target=/root/.m2 sh ./mvnw --batch-mode --no-transfer-progress -Dmaven.test.skip=true package

FROM eclipse-temurin:25-jre-alpine
RUN addgroup -S amaicoin && adduser -S -G amaicoin amaicoin
WORKDIR /app
COPY --from=compilar /proyecto/target/amaicoin-backend-*.jar amaicoin.jar
USER amaicoin
# Los datos de Java usan hasta la mitad de mem_limit: la otra mitad es para lo que Java ocupa aparte y para /tmp, que también cuenta.
# Si se queda sin memoria se apaga, y Docker lo vuelve a encender: a medias dejaría peticiones colgadas.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=50 -XX:+ExitOnOutOfMemoryError"
EXPOSE 8080
# Sin mirar la base: si ella falla un momento, reiniciar el backend no ayuda.
HEALTHCHECK --interval=30s --timeout=5s --start-period=120s --retries=3 \
    CMD wget -q -O /dev/null http://127.0.0.1:8080/actuator/health/liveness || exit 1
ENTRYPOINT ["java", "-jar", "amaicoin.jar"]

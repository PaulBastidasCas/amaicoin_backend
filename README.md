# amaicoin-backend

Esqueleto del backend de AmaiCoin: Spring Boot 4.2, Java 21 y PostgreSQL 15 o superior. Trae las dependencias, la
configuración, las migraciones de la base V16 y todas las carpetas. Todavía no tiene código de negocio: cada
carpeta lleva un `package-info.java` que dice qué va en ella.

## Arrancar en tu computadora

Necesitas JDK 21 y PostgreSQL. Para las pruebas, también Docker.

1. Crea la base: `createdb -U postgres amaicoin`
2. Crea los dos usuarios del backend, una sola vez:
   `psql -U postgres -d amaicoin -v clave_app=amaicoin_dev -v clave_admin=amaicoin_dev_admin -f database/crear_roles.sql`
3. Arranca: `./mvnw spring-boot:run -Dspring-boot.run.profiles=dev` (en Windows, `mvnw.cmd`). Flyway crea las tablas.
4. Comprueba: `http://localhost:8080/actuator/health` responde `UP`.

El perfil `dev` supone que el usuario `postgres` tiene la clave `postgres`; si no, define `DB_OWNER_PASSWORD`.

## Probar

`./mvnw verify` levanta un PostgreSQL con Testcontainers, aplica las migraciones y arranca la aplicación.

## Carpetas

| Carpeta | Qué contiene |
|---|---|
| `database` | `schema_v16.sql` (la fuente de la base), `crear_roles.sql` y `generar_migraciones.py` |
| `src/main/java/ec/amaicoin` | El código, por módulos |
| `src/main/resources/db/migration` | Lo que aplica Flyway: V1, V2 y R |
| `src/main/resources/reports` | Las once consultas de reportes, separadas por `-- name:` |
| `src/test` | Las pruebas, con las mismas carpetas |

Cada funcionalidad se divide igual: `api` (controladores y DTOs), `application` (servicios con transacción) e
`infrastructure` (consultas y clientes propios).

## Cambiar la base

1. Escribe el cambio en un archivo nuevo de `src/main/resources/db/migration`, por ejemplo `V3__agregar_columna.sql`.
   Nunca edites V1 ni V2 después de instalar la base.
2. Ejecuta `python database/generar_migraciones.py`. Actualiza la huella de R para que Flyway vuelva a aplicar la
   seguridad junto con tu cambio.
3. Ejecuta `./mvnw verify`.

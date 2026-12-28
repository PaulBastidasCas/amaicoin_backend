# amaicoin-backend

Backend de AmaiCoin: Spring Boot 4.2, Java 21 y PostgreSQL 15 o superior. Ya tiene la conexión con la base, las
entidades, el ingreso, las sesiones, el catálogo y los pedidos del estudiante. Cada carpeta lleva un `package-info.java` que dice qué va en ella.

## Arrancar en tu computadora

Necesitas JDK 21 y PostgreSQL. Para las pruebas, también Docker.

1. Crea la base: `createdb -U postgres amaicoin`
2. Crea los dos usuarios del backend, una sola vez:
   `psql -U postgres -d amaicoin -v clave_app=amaicoin_dev -v clave_admin=amaicoin_dev_admin -f database/crear_roles.sql`
3. Arranca: `./mvnw spring-boot:run -Dspring-boot.run.profiles=dev` (en Windows, `mvnw.cmd`). Flyway crea las tablas.
4. Comprueba: `http://localhost:8080/actuator/health` responde `UP`.

El perfil `dev` supone que el usuario `postgres` tiene la clave `postgres`; si no, define `DB_OWNER_PASSWORD`.
Para ingresar con Google define también `GOOGLE_CLIENT_ID`, el id del cliente OAuth de la PWA. No se envían correos: el
enlace de cada uno aparece en la consola.

## Claves del JWT

En desarrollo se crean solas al arrancar. En producción son obligatorias:

```bash
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out jwt-privada.pem
openssl pkey -in jwt-privada.pem -pubout -out jwt-publica.pem
```

El contenido de cada archivo va en `JWT_PRIVATE_KEY` y `JWT_PUBLIC_KEY`, en el gestor de secretos del hosting. No los
subas a Git: quien tenga la clave privada puede entrar como cualquiera.

## Sesión desde la PWA

- `POST /api/auth/register` con `{"email", "fullName"}` envía un correo; la contraseña se elige al abrir su enlace, con
  `POST /api/auth/verify-email` y `{"token", "password"}`.
- `POST /api/auth/login` con `{"email", "password"}` responde igual que Google.
- `POST /api/auth/links` con `{"email", "purpose"}` pide otro enlace: `EMAIL_VERIFY`, `ACCOUNT_UNLOCK` (se usa con
  `POST /api/auth/unlock`) o `PASSWORD_RESET` (con `POST /api/auth/reset-password`).
- `POST /api/auth/google` con `{"idToken": "..."}` devuelve el JWT, que dura 15 minutos, y deja el refresh token en una
  cookie que JavaScript no puede leer.
- `POST /api/auth/refresh` y `POST /api/auth/logout` usan la cookie: llámalas con `credentials: "include"` y la cabecera
  `X-AmaiCoin-Client: pwa`.
- Todo error llega como `application/problem+json`, con un campo `code` para el programa y `detail` para mostrar.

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

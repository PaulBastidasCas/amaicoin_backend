# amaicoin-backend

Backend de AmaiCoin: Spring Boot 4.2, Java 25 y PostgreSQL 15 o superior. Ya tiene el ingreso, las sesiones, el
catálogo, los pedidos, la operación del carrito, las devoluciones, los reportes, la billetera, las promociones, los
juegos, la ruleta, los rankings, el avatar, los referidos, el Pase, la administración de cuentas, los parámetros y la
rentabilidad. Cada carpeta lleva un `package-info.java` que dice qué va en ella.

## Arrancar en tu computadora

Necesitas JDK 25 y PostgreSQL. Para las pruebas, también Docker.

1. Crea la base: `createdb -U postgres amaicoin`. Si en Linux responde que la autentificación «Peer» falló, usa
   `sudo -u postgres createdb amaicoin`.
2. Crea los dos usuarios del backend, una sola vez:
   `psql -U postgres -d amaicoin -v clave_app=amaicoin_dev -v clave_admin=amaicoin_dev_admin -f database/crear_roles.sql`.
   Con `sudo` es igual, pero el archivo se pasa con `<` en lugar de `-f`: el usuario `postgres` no puede leer tu carpeta.
3. Arranca: `./mvnw spring-boot:run -Dspring-boot.run.profiles=dev` (en Windows, `mvnw.cmd`). Flyway crea las tablas. **La primera vez,
   define antes `ADMIN_EMAIL` con tu Gmail y `ADMIN_NAME` con tu nombre:** ese correo queda guardado como el administrador, que entra solo
   con Google. Si no, será `admin.local@gmail.com`.
4. Comprueba: `http://localhost:8080/actuator/health` responde `UP`.
5. Mira y prueba las rutas en `http://localhost:8080/swagger-ui.html`. La PWA puede generar sus tipos de TypeScript desde
   `http://localhost:8080/v3/api-docs`. Las dos páginas existen solo en desarrollo.

El perfil `dev` supone que el usuario `postgres` tiene la clave `postgres`; si no, define `DB_OWNER_PASSWORD`. PostgreSQL debe aceptar
claves en `localhost`: en Fedora, cambia `ident` por `scram-sha-256` en `/var/lib/pgsql/data/pg_hba.conf` y recarga el servicio.

**Si tu base o tu compilación son de antes de que las migraciones se unieran en una sola V1**, Flyway se queja de que una cambió o falta, o
falla en la V3. Borra la base con `dropdb`, repite el paso 1 y arranca una vez con `./mvnw clean spring-boot:run …`: sin `clean`, las
migraciones viejas siguen en `target/`. Haz lo mismo si tu base es de antes de que los pedidos fueran solo para el mismo día: V1 cambió.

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
- Un buzón tiene una sola cuenta: `ana+1@gmail.com` y `a.na@gmail.com` son `ana@gmail.com`, y cualquiera de los tres sirve
  para ingresar. Si varios hermanos usan el correo de su mamá, apaga `one_account_per_mailbox`.
- El plan gratuito de Brevo da 300 correos al día para todo, y se reparten: 200 para confirmar cuentas
  (`registration_emails_per_day`), 70 para los demás enlaces, como el de recuperar la contraseña (`recovery_emails_per_day`), y 30
  quedan para las alertas. Así, nadie puede dejar sin correos a los demás pidiendo enlaces. Pasado un tope, la ruta responde `AP014`:
  se entra con Google o se espera a mañana. Una cuenta recibe 5 enlaces de cada tipo en 24 horas (`auth_token_max_per_day`), y desde
  una misma IP se admiten 60 por hora (`RATE_LIMIT_LINKS`). Si contratas otro plan, sube los topes.
- Los demás estudiantes no ven una cuenta que no confirmó su correo, y a los 7 días se borran sus datos.
- `POST /api/auth/login` con `{"email", "password"}` responde igual que Google.
- `POST /api/auth/links` con `{"email", "purpose"}` pide otro enlace: `EMAIL_VERIFY`, `ACCOUNT_UNLOCK` (se usa con
  `POST /api/auth/unlock`) o `PASSWORD_RESET` (con `POST /api/auth/reset-password`).
- `POST /api/auth/google` con `{"idToken": "..."}` devuelve el JWT, que dura 15 minutos, y deja el refresh token en una
  cookie que JavaScript no puede leer.
- `POST /api/auth/refresh` y `POST /api/auth/logout` usan la cookie: llámalas con `credentials: "include"` y la cabecera
  `X-AmaiCoin-Client: pwa`.
- `GET /api/public/config` dice, sin sesión, las reglas vigentes: el largo de la contraseña, si se ingresa con ella, los
  límites de un pedido, si se puede pedir sin cuenta (`guestOrders`), qué pasa si no se retira y a dónde transferir con
  DeUna.
- Todo error llega como `application/problem+json`, con un campo `code` para el programa y `detail` para mostrar. Si un
  dato está mal, `errors` dice cuál, como `items[0].quantity`, y por qué. Un 429
  trae además la cabecera `Retry-After` con los segundos que faltan, y un error inesperado (`INTERNAL_ERROR`), un
  `errorId`: búscalo en los registros del backend para saber qué pasó.

## Quién paga con qué

| | Transferencia DeUna | Efectivo | TiendaCoin | Promociones y productos especiales |
|---|---|---|---|---|
| Invitado | Sí | No | No | Los ve; para comprarlos crea una cuenta |
| Estudiante con cuenta | Sí | Sí | Sí | Sí, solo con TiendaCoin |

- Las promociones se ven sin sesión en `GET /api/public/promotions`, menos las que son solo para quien tiene el Pase. Los productos
  especiales, en `GET /api/public/catalog` (los que se retiran, con `isSpecial`) y en `GET /api/public/digital-catalog` (los digitales).
- Si un invitado los pide, `POST /api/guest/orders` responde 403 con `AP022` y no aparta nada. En `detail` viene el texto para mostrarle,
  y la PWA debe llevarlo a crear la cuenta.

## Pagar con DeUna

- Antes, el administrador escribe a dónde transferir, con `PUT /api/admin/settings/{key}`: `deuna_phone`, `deuna_qr_url` o
  los dos, y `deuna_account_name`. La imagen del QR se sube con `POST /api/admin/products/images`, que devuelve su
  dirección. Mientras falten el celular y el QR, `GET /api/public/config` trae `deuna` en `null` y la
  PWA no debe ofrecer ese pago.
- Cambiar cualquiera de los tres es un cambio delicado, como el de los demás parámetros de dinero: exige un ingreso reciente y el PIN
  del administrador (sección Administrar las cuentas). Cada cambio de estos tres llega, además, por correo a todos los administradores.
- Cada franja de `GET /api/public/locations/{id}/turns` dice hasta cuándo se retira: `cashPickupUntil` si se paga en
  efectivo y `paidPickupUntil` si ya se pagó.
- Se paga en dos pasos, **en este orden**, para que nadie transfiera por algo que ya se vendió:
  1. `POST /api/student/orders`, o `POST /api/guest/orders` sin cuenta, con el pedido en JSON y `"paymentMethod": "DEUNA"`. El
     producto queda apartado 10 minutos (`deuna_hold_minutes`, que la PWA lee en `limits.deunaHoldMinutes`). La respuesta trae en
     `receiptDueAt` hasta cuándo, y solo entonces la PWA muestra a dónde transferir.
  2. `POST /api/student/orders/{id}/receipt`, o `POST /api/guest/orders/receipt`, con un `multipart/form-data` de dos partes:
     `data`, con `{"reference"}`, el número de transacción que muestra DeUna, y `receipt`, la captura (JPG, PNG o WebP de hasta
     5 MB). El invitado agrega en `data` su `qrToken`. En la PWA, `data` debe ser un `Blob` con el tipo `application/json`.
- Si se cierra la app entre los dos pasos, `GET /api/student/orders` devuelve el pedido con su `receiptDueAt`: la PWA debe
  ofrecer enviar la captura. Los dos pasos se pueden repetir sin duplicar nada.
- Si la captura llega con el plazo vencido, la respuesta trae `"late": true`: el pedido no revive, y el pago aparece en
  `GET /api/admin/refunds` con su captura para devolverlo. Se recibe hasta 7 días después (`late_receipt_days`). **Ningún
  rechazo debe decirle al cliente que perdió su dinero**: con un 5xx o sin señal, la PWA guarda la captura y la reenvía.
- **Si se equivocó de captura o de número, puede cambiarlos una sola vez** en los 2 minutos siguientes (`receipt_retry_minutes`): se
  repite el paso 2 con lo correcto. El pedido trae en `receiptRetryUntil` hasta cuándo, y vacío si ya no se puede: la PWA debe
  mostrar «Cambiar captura» con el tiempo que queda. La anterior se borra de Cloudinary enseguida. Una que llegó tarde no se cambia.
- Quien en un mismo día aparta 2 pedidos y no los paga (`deuna_max_unpaid_holds`) no aparta otro por transferencia hasta mañana:
  responde `AP003`, y puede pagar en efectivo o con TiendaCoin. Cuenta también el que anula antes de enviar la captura.
- La PWA debe reducir la imagen antes de enviarla, a unos 1.600 píxeles de alto en JPEG: pasa de varios MB a unos 200 KB, y con
  poca señal es la diferencia entre 2 segundos y un minuto.
- En el pedido de un invitado, `requestKey` es su único secreto: tiene 16 caracteres o más (un UUID sirve).
- El invitado recibe un `qrToken` y la PWA debe guardarlo. Con él consulta su pedido en `POST /api/guest/orders/search` con
  `{"qrToken"}`, y reclama en `POST /api/guest/orders/claims` con `{"qrToken", "reference"}`. Va en el cuerpo, y no en la
  dirección, porque con él se retira el pedido.
- La PWA limita la cantidad con `reservableUnits`, que trae cada producto del catálogo: es cuántas puede apartar quien lo mira.
  Pedir más responde `AP013`.
- **Nadie se lleva todo**: una persona aparta o compra hasta el 60 % de lo que queda de un producto en un carrito
  (`person_stock_pct`), redondeado hacia arriba y contando lo que ya tiene por retirar. De 10 lleva hasta 6; los 4 que quedan son el
  100 % para la siguiente persona. Rige con cualquier medio de pago. No cuentan los premios ni lo que se vende sin la app.
- **Se pide solo para hoy, desde 1 hora antes de cada turno** (`order_window_minutes`) y hasta que termina. `GET
  /api/public/locations/{id}/turns` trae los turnos de hoy que no han terminado, y en `ordersOpenAt`, desde cuándo se pide para cada uno:
  antes, la PWA muestra esa hora en lugar del botón. Pedir antes, o para otro día, responde `AP007`. El carrito atiende la mañana y la
  tarde con el mismo stock: sin esta espera, lo pedido para la tarde dejaría sin vender a la mañana. Lo que ya está pagado, por transferencia o con TiendaCoin, se puede retirar hasta el siguiente día de clases. El parámetro
  `max_preorder_days` está bloqueado en 0: un pedido para otro día apartaría el stock de hoy.
- Lo que además limita a `reservableUnits`, mientras el pago no esté validado o cobrado:
  - Una cuenta aparta hasta 20 unidades entre todos sus pedidos (`student_max_units`), y 3 hasta que retira su primera
    compra (`new_account_max_units`). Un pedido sin cuenta, también 3 (`guest_max_units`).
  - Los invitados y quienes aún no han retirado ninguna compra apartan, entre todos, hasta el 60 % del stock de cada
    producto de un carrito (`unproven_stock_pct`). Rige desde que 30 clientes ya retiraron una compra en ese carrito
    (`unproven_cap_from_buyers`): los primeros días todas las cuentas son nuevas, y el 40 % restante quedaría sin vender.
  - Los invitados, además, hasta el 30 % (`guest_stock_pct`), desde el primer día.
  - `guest_orders_enabled` apaga los pedidos sin cuenta.
- El administrador valida en `GET /api/admin/payments`, en el orden en que llegaron. Una captura aparece cuando el cliente ya no la
  puede cambiar: a los 2 minutos, o antes si usó su segundo intento. Cada una trae en `claimedReference` el número
  que escribió el cliente, para buscarlo en los movimientos de DeUna, y en `referenceRepeated`, si otro pedido dice el mismo o ya
  se validó con él. **La captura sola no prueba nada**: se valida lo que aparece en la cuenta.
- Una captura con un número ya validado en otro pedido se recibe igual, porque puede que el equivocado sea el otro. Validarla con ese
  mismo número responde 409 con `DUPLICATE`: si la transferencia era del otro pedido, se rechaza, y el cliente puede reclamar.
  `GET /api/admin/refunds` trae el mismo aviso: con `referenceRepeated`, mira de quién es el dinero antes de devolverlo.
- Al validar, si el número no es el que escribió ese cliente, o lo escribió otro pedido, responde 409 con `AP021`: el panel muestra
  `detail`, pregunta, y si el administrador está seguro repite la llamada con `"confirmed": true`.
- Si aun así se validó el pedido equivocado, `POST /api/admin/payments/{id}/fix-validation` con `{"note", "reference"}` lo corrige y
  pide el PIN. Con `reference` cambia el número por el de su propio pago. Sin él, el pedido vuelve a la cola con una hora por lo menos
  para resolverlo; uno ya anulado deja de figurar como pagado. Lo que ya se entregó no vuelve: solo se corrige su número.
- El panel consulta `GET /api/admin/payments/waiting` cada minuto para avisar con un sonido. Si nadie lo tiene abierto y una
  captura lleva 10 minutos esperando con su turno a menos de 2 horas (`receipt_alert_minutes`), llega un correo a los
  administradores, como mucho uno por hora.
- Si llegan muchas capturas inventadas, `POST /api/admin/payments/reject` con `{"orderIds": [...], "fake"}` rechaza hasta 50
  a la vez y dice cuáles no pudo.
- Cada cuenta puede enviar 10 capturas por hora, y se cuentan antes de leerlas. Se cambia con `RATE_LIMIT_RECEIPTS`.
- El servidor recibe hasta 20 archivos a la vez, la mitad reservada para quien ingresó. Cada cuenta ocupa 2 como mucho y, entre
  quienes no ingresaron, cada IP, 5: nadie puede llenar solo los lugares de los demás. Si no hay lugar en 5 segundos, responde
  503 con `BUSY` y la cabecera `Retry-After`: la PWA debe reintentar el envío. Se cambia con
  `RATE_LIMIT_UPLOADS`; si lo subes, sube también el `tmpfs` y la memoria en `despliegue/compose.yml`.
- Sin `CLOUDINARY_URL`, en desarrollo las imágenes se guardan en la memoria y se pierden al reiniciar.

## Pagar con TiendaCoin

- Antes, el administrador publica el reglamento en `POST /api/admin/documents` (código `REGLAMENTO_MONEDAS`) y el
  estudiante lo acepta con `PUT /api/student/consents/REGLAMENTO_MONEDAS`. Sin eso, nadie usa las monedas.
- Gastar más de 5 TC en 24 horas, en un pago o en varios, responde 428 con `AP018` si falta el PIN: la PWA lo crea con
  `PUT /api/account/pin`, o lo pide y lo confirma con `POST /api/account/pin/confirm`, y repite el pedido con la misma clave.
- Confirmar el PIN vale 5 minutos y solo en esa sesión: en otro dispositivo hay que escribirlo otra vez. `GET /api/account/pin`
  dice si tiene PIN, hasta cuándo está confirmado aquí y si esta sesión ingresó hace poco (`recentLogin`). Con eso la PWA sabe qué
  pedir ante un `AP018`.
- `POST /api/auth/reset-pin` con `{"token", "pin"}` define otro PIN desde el enlace del correo.

## Jugar

- Los tres juegos iniciales nacen apagados y con sus reglas y premios puestos: 0,005, 0,015 y 0,03 TC por ganar en fácil, medio y
  difícil. Uno que crees tú nace también apagado, y sin premio. El administrador los calibra en
  `PUT /api/admin/games/{code}/levels` y los enciende en `PUT /api/admin/games/{code}`. El estudiante necesita haber
  aceptado el reglamento y haber retirado una compra pagada en efectivo o por transferencia. Mientras le falte,
  `GET /api/student/games` trae `needsPurchase: true` y empezar responde `AP015`. Lo pagado con TiendaCoin no cuenta;
  unos corazones o el Pase pagados por transferencia, sí. Se apaga con el parámetro `games_require_purchase`.
- **Los juegos devuelven una parte de lo que se compra.** En 30 días (`game_coin_spend_days`), un estudiante gana jugando hasta el 5 %
  (`game_coin_spend_pct`) de lo que retiró pagado con dinero, sin contar el Pase, y nunca más de 0,10 TC al día
  (`game_daily_coin_cap`). Quien compró 10 USD puede ganar hasta 0,45 TC. Sin compras en ese plazo juega, sube de nivel y compite, pero
  no gana monedas. `GET /api/student/games` trae en `coinsLeftToday` cuánto le falta por ganar hoy: **la PWA debe decirlo antes de
  empezar**, y no solo al terminar.
- En «Cartas pares» cada pareja vale 100 puntos y se gana al encontrarlas todas: 600, 1.000 o 1.500. La PWA debe llevar así el
  puntaje. Si prefieres otra cuenta, cambia `goalScore` en sus niveles.
- La PWA empieza con `POST /api/student/games/{code}/sessions` y `{"level"}` opcional, y termina con
  `POST /api/student/games/sessions/{id}/finish` y `{"won", "score", "heartsLeft", "details"}`. Si la página se cerró,
  `GET /api/student/games/sessions/current` devuelve la partida en curso. Si `finish` se queda sin respuesta, se repite: devuelve el
  mismo resultado y no premia otra vez.
- La base decide si se ganó: un puntaje imposible queda sin premio y aparece en `GET /api/admin/games/reports/sessions`.
  Conviene revisarlo antes del cierre, que es el domingo a las 00:30.
- La ruleta se gira con `POST /api/student/roulette/spin` y `{"extra": false}`; el sorteo ocurre en la base y la PWA solo
  lo anima.

## Vestir al personaje e invitar

- `GET /api/student/avatar` devuelve las capas del avatar de atrás hacia adelante: la PWA las dibuja en ese orden, con los
  nombres de `assets`. Ponerse y quitarse una prenda es `PUT` y `DELETE /api/student/avatar/items/{productId}`.
- El personaje se cambia aparte, con `PUT /api/student/character` y `{"productId", "priceTc"}`. `priceTc` es el precio que
  se le mostró: si ya es otro, responde `AP007` y no cobra.
- Para el concurso del mes, `GET /api/student/avatar-contest/candidates` muestra a los demás estudiantes solo con su nombre
  público y su avatar.
- Quien fue invitado ingresa el código con `PUT /api/student/referral/referrer` y `{"code"}`, en sus primeros 7 días y
  antes de su primera compra.

## Abrir una temporada del Pase

- La primera temporada ya viene en borrador. El administrador la revisa en `/api/admin/pass-seasons`, enciende los juegos
  que piden sus misiones, publica el reglamento y le da fecha con `PUT /api/admin/pass-seasons/{id}/schedule` y
  `{"startsOn"}`. Dura 3 meses.
- Revísala antes de esa fecha: una vez que empieza, sus premios no cambian y sus misiones solo se hacen más fáciles.
- Las siguientes se programan solas 14 días antes de que termine la actual, con otra colección de prendas. Se apaga con el
  parámetro `pass_auto_renew`.
- El estudiante ve su avance en `GET /api/student/pass`, y compra el Pase como cualquier producto, con su `productId`.

## Atender en el carrito

- Primero, el administrador crea la escuela, el carrito y sus franjas (`/api/admin/locations`, `/carts` y `/schedules`),
  crea al vendedor (`POST /api/admin/staff`) y lo asigna (`PUT /api/admin/carts/{id}/staff/{userId}`), y repone el stock
  (`POST /api/admin/inventory/movements`).
- El vendedor abre la caja de su turno (`/api/vendor/cash-sessions`), entrega los pedidos (`/api/vendor/orders`), anota lo
  que vende sin la app (`/api/vendor/direct-sales`) y cierra la caja al terminar.
- Para cerrar, cuenta el efectivo **y los productos que quedan en el carrito**, también los apartados que nadie ha retirado:
  `GET /api/vendor/cash-sessions/{id}/products-to-count` da la lista, sin decir cuántos se esperan, y `POST …/{id}/close` los recibe en
  `products` con sus `units`, y 0 si no queda ninguno. Si falta alguno responde `AP013`. Una diferencia no impide cerrar ni se le dice a
  quien contó: el administrador la ve en `GET /api/admin/reports/sales/stock-differences`, con cuánto dinero es, y decide si corrige el
  stock con `POST /api/admin/inventory/movements`. **La PWA no debe mostrarle el stock mientras cuenta.**
- Toda venta sin la app se registra producto por producto antes de cerrar: ya no se declara un monto «sin registrar».
- **Un vendedor no anula pedidos**: podía cobrar uno, anularlo y quedarse con el dinero. Lo hace el cliente desde su teléfono, o un
  administrador con `POST /api/admin/orders/{id}/cancel` y `{"reason"}`. Si el producto no está en el carrito, el vendedor le avisa a un
  administrador para que lo anule con `OUT_OF_STOCK` **antes de que venza el plazo**: después, al estudiante le cuenta como una falta.
- Para entregar **cualquier compra**, también en efectivo, `POST /api/vendor/orders/{id}/dispatch` exige en `code` el QR o el código
  secreto que el cliente ve en su teléfono: sin él responde `AP007`. La cédula solo sirve para encontrar el pedido. Si perdió su
  teléfono, lo entrega un administrador, y queda en la bitácora.
- Un estudiante anula su pedido en efectivo o con TiendaCoin sin consecuencias hasta que empieza el turno, o hasta 2 minutos después de
  pedir si ya había empezado (`cancel_grace_minutes`): el pedido lo dice en `freeCancelUntil`. Después:
  - **En efectivo**, puede anular, pero cuenta como una falta, igual que no retirarlo: **la PWA debe avisarle antes**.
  - **Con TiendaCoin**, ya no puede (`AP012`), porque está pagado y se le guarda hasta el siguiente día de clases. Si no lo retira, las
    monedas vuelven y cuenta como una falta.
  - **Quitar un producto** del pedido tampoco se puede (`AP012`), salvo en los 2 minutos después de agregarlo. Agregar, sí.

  Esos 2 minutos sirven 2 veces al día (`cancel_grace_per_day`), entre efectivo y TiendaCoin. Quien ya los usó puede seguir pidiendo,
  pero su pedido nace con `freeCancelUntil` en el pasado: **la PWA debe decírselo antes de confirmar**. Así nadie retiene un producto
  todo el turno pidiendo y anulando.

  Nada de esto rige si lo anula un administrador, si nadie abrió la caja de ese turno o si solo es algo digital, salvo una edición limitada.
- Una caja que nadie cerró no vende al día siguiente. A las 20:00 llega un correo a `ALERT_EMAIL` con las que siguen abiertas.
- Las escuelas, los carritos, las franjas y las promociones traen `version`. El panel la devuelve al guardar: si otra persona
  cambió lo mismo mientras tanto, responde 409 con `VERSION_CONFLICT` y hay que volver a cargar. Sin ella, gana el último.
- Si alguien reclama por un pedido, el administrador lo busca por su código en
  `GET /api/admin/reports/sales/orders/by-code/{code}`, o todos los de una persona con `?customerId=` en
  `GET /api/admin/reports/sales/orders`.
- Cada 5 minutos una tarea vence los pedidos que nadie retiró. Se apaga con `SCHEDULER_ENABLED=false`.

## Administrar las cuentas

- `POST /api/admin/staff` con `{"email", "fullName", "role"}` crea un `VENDOR` o un `ADMIN`. Al vendedor le llega un enlace
  para elegir contraseña; con Gmail también entra directo con Google. Un administrador entra solo con Google, así que su
  correo debe ser de Gmail o de Google Workspace.
- Si la persona ya tiene cuenta, búscala con `POST /api/admin/users/search` y cámbiale el rol con
  `PUT /api/admin/users/{id}/role`. Debe volver a ingresar.
- Los **cambios delicados** son: los parámetros de dinero o de seguridad, que `GET /api/admin/settings` marca con `sensitive` y entre
  los que está la cuenta DeUna; crear personal, cambiar un rol, volver a activar a alguien del personal, ajustar monedas, giros,
  corazones o puntos, regalar un producto o el Pase, crear códigos con TiendaCoin, corregir una validación de DeUna, quitarle el PIN a
  otro administrador y eliminar los datos de una cuenta. Exigen dos cosas, las dos en esa
  misma sesión y en los últimos 5 minutos: haber ingresado con Google y haber confirmado el PIN. Así, un panel que quedó abierto no
  sirve, aunque Google también haya quedado abierto en ese navegador. Si falta algo, responde 428 con `AP018`, y `detail` dice cuál.
  De cada administrador nuevo se avisa por correo a los que ya había.
- Cada administrador crea su PIN de 6 dígitos con `PUT /api/account/pin`. **Que lo haga el mismo día que recibe el acceso**:
  mientras no exista, lo puede crear quien encuentre su panel recién abierto. Tres fallos lo bloquean 15 minutos
  (`admin_pin_lockout_minutes`). **No se recupera por correo**, que suele estar abierto en el mismo navegador: se lo quita otro
  administrador con `DELETE /api/admin/users/{id}/pin`, y al volver a ingresar crea uno nuevo. Conviene tener dos administradores.
- Si hay uno solo y olvidó su PIN, se quita con la conexión del propietario de la base (en Supabase, SQL Editor):
  `SELECT fn_admin_clear_pin((SELECT id FROM users WHERE email = '<su correo>'));`
- `GET /api/admin/audit` dice quién cambió qué, y `GET /api/admin/security`, qué cuentas están bloqueadas o fallando.
- El alias lleva letras, espacios, guiones y hasta 4 números: con un enlace, un teléfono o una palabra como «admin» responde
  400 con `INVALID_ALIAS`, y un nombre así, con `INVALID_NAME`. El nombre de una cuenta de Google entra sin los signos que
  forman un enlace, pero nadie lo revisa.
- El nombre público lo ven los demás estudiantes. Si el alias es ofensivo, bórralo con
  `DELETE /api/admin/users/{id}/display-name`; entonces sale el nombre abreviado, que se corrige con
  `PUT /api/admin/users/{id}/full-name` y `{"fullName"}`.
- Si alguien pide que borren sus datos, mira lo pendiente en `GET /api/admin/privacy/{userId}` y elimínalos con
  `POST /api/admin/privacy/{userId}/anonymize`. **No se puede deshacer.** Sus pedidos quedan en la contabilidad, sin su
  nombre.
- `POST /api/auth/register` y `POST /api/auth/links` tardan 250 ms a propósito, exista o no la cuenta: así ni la respuesta ni la
  espera dicen quién tiene una.

## Cuidar la economía

- Los parámetros se ven y se cambian en `/api/admin/settings`. Cada uno dice su rango y qué hace; el valor de la moneda, la
  venta de giros y los días de anticipación de un pedido están bloqueados y solo cambian con una migración.
- Antes de subir un premio, prueba el efecto en `POST /api/admin/profitability/simulation`. Después, revisa
  `GET /api/admin/profitability/guardrails`: ocho reglas con su estado, `OK`, `REVIEW`, `ALERT` o `NO_DATA`. La última compara lo que
  pagaron los juegos con lo que compraron los estudiantes.
- El premio por referido se paga dos veces, a quien invita y al invitado: los dos juntos no pasan de la mitad de la compra
  mínima. Con 2,00 USD de compra mínima, el tope es 0,45 TC para cada uno.
- El concurso de avatares no exige haber comprado, ni para ganar ni para votar: con varias cuentas alguien se puede votar a sí mismo.
  Lo acota su premio, 0,25 TC para cada uno de los tres primeros: 0,75 TC al mes en total. Tenlo en cuenta antes de subir
  `monthly_avatar_reward_tc` o `monthly_avatar_top_n`, o de poner una prenda en `monthly_avatar_reward_item_id`.
- `GET /api/admin/profitability/monthly` da el margen de cada mes. Solo es fiable si cada producto tiene su costo: mira
  `linesWithoutCost`.

## Publicar

- Usa `SPRING_PROFILES_ACTIVE=prod` y las variables de `.env.example`. Si falta una obligatoria, no arranca.
- En Supabase, `DB_HOST` es el pooler en modo transacción (puerto 6543). `DB_DIRECT_HOST` lo usa Flyway: la dirección
  directa `db.<ref>.supabase.co` solo funciona por IPv6, así que si tu hosting usa IPv4 pon el pooler en modo sesión (el
  mismo servidor, puerto 5432) y `DB_OWNER_USER=postgres.<ref>`.
- Mejor sin la clave del propietario en el servidor, porque con ella se puede todo en la base. Antes de publicar cada versión,
  aplica las migraciones desde tu computadora con el Flyway de Docker, y en el servidor pon `SPRING_FLYWAY_ENABLED=false` y
  quita `DB_DIRECT_HOST`, `DB_OWNER_*`, `ADMIN_EMAIL` y `ADMIN_NAME`:

  ```bash
  export FLYWAY_URL="jdbc:postgresql://<servidor>:5432/postgres?sslmode=verify-full&sslrootcert=/flyway/ca.crt"
  export FLYWAY_USER="postgres.<ref>" FLYWAY_PASSWORD="<clave>"
  export FLYWAY_PLACEHOLDERS_ADMIN_EMAIL="<correo>" FLYWAY_PLACEHOLDERS_ADMIN_NAME="<nombre>"
  docker run --rm -v "$PWD/src/main/resources/db/migration:/flyway/sql:ro,z" \
    -v "$PWD/despliegue/supabase-ca.crt:/flyway/ca.crt:ro,z" -e FLYWAY_URL -e FLYWAY_USER \
    -e FLYWAY_PASSWORD -e FLYWAY_PLACEHOLDERS_ADMIN_EMAIL -e FLYWAY_PLACEHOLDERS_ADMIN_NAME \
    flyway/flyway:12 -locations=filesystem:/flyway/sql migrate
  ```
- El hosting debe vigilar `/actuator/health/liveness`. `/actuator/health` también mira la base: si ella falla un momento,
  reiniciar el backend no ayuda. Las dos cuentan en el límite por IP de las rutas sin JWT.
- Define `ALERT_EMAIL`: el backend te escribe si algo falla (sección Vigilar).
- Lo que es igual para todos sin sesión (el catálogo y las promociones de un invitado, las escuelas, los turnos, los textos legales y
  la configuración) se recuerda 5 segundos en la memoria, para no preguntarle a la base lo mismo cientos de veces a la entrada. Un
  cambio del panel tarda eso en verse. Se ajusta con `PUBLIC_CACHE_TTL`; con `0s` se apaga.
- Las rutas sin JWT admiten 1.200 llamadas por minuto desde una misma IP, que puede ser la de toda la escuela. Se cambia con
  `RATE_LIMIT_PUBLIC`. Al probar la carga desde un solo equipo, súbelo. Los pedidos sin cuenta, 120 por hora desde una misma IP
  (`RATE_LIMIT_GUEST_ORDERS`), y sus capturas, el triple.
- El límite de frecuencia cuenta por IP, y la IP real llega en la cabecera `X-Forwarded-For` que agrega el proxy del
  hosting. Compruébalo después de publicar: ingresa y mira tu IP en `GET /api/account/sessions`. Si todos aparecen con la
  misma, el proxy llega desde una IP pública: pon su red en `SERVER_TOMCAT_REMOTEIP_INTERNALPROXIES`, en el formato
  `203.0.113.0/24`.

## Publicar en un VPS

Para un servidor con Ubuntu y Docker, como el KVM 1 de Hostinger. Todo está en `despliegue/`.

**Elige la misma región para el servidor y para Supabase, y hazlo antes de crear los dos.** Supabase no se puede mover después. Una
petición va y viene unas tres veces a la base, y mientras un pedido se confirma nadie más puede apartar ese producto: con el servidor en
Brasil y Supabase en Virginia, cada viaje tarda más de 100 ms, los pedidos de lo más vendido hacen fila y la meta de 350 ms no se
cumple. Para Ecuador sirve Virginia (`us-east-1` en Supabase) o São Paulo (`sa-east-1`),
según dónde tenga centros de datos tu hosting. Al encender, el backend mide ese viaje, lo escribe en el registro («La base responde
en … ms») y te avisa por correo si pasa de 30 ms.

1. En el DNS, apunta `api.<dominio>` a la IP del servidor.
2. En el servidor, abre solo lo necesario: `ufw allow OpenSSH && ufw allow 80 && ufw allow 443 && ufw enable`.
3. Clona el repositorio en `/opt/amaicoin` y crea en `despliegue/` dos archivos, que no se suben a Git:
   - `backend.env`, con las variables de `.env.example`, sin comillas. Cada clave del JWT va en una sola línea:
     `grep -v -- ----- jwt-privada.pem | tr -d '\n'`.
   - `proxy.env`, con una sola línea: `API_DOMAIN=api.<dominio>`.

   Protégelos con `chmod 600 despliegue/*.env`.

   Descarga además el certificado de Supabase (Project Settings, Database, SSL Configuration) y guárdalo como
   `despliegue/supabase-ca.crt`, aquí y en tu computadora: con él, el backend, Flyway y los respaldos comprueban que hablan con tu base
   y no con otra. No es un secreto. Sin ese archivo no arranca; `DB_SSL_MODE=require` lo evita, pero solo para salir de un apuro.
4. Aplica las migraciones desde tu computadora, como dice la sección anterior.
5. Enciende: `despliegue/publicar.sh`. La primera vez tarda varios minutos, porque compila.
6. Comprueba que `https://api.<dominio>/salud` responda 200 y que `https://api.<dominio>/actuator/health` responda 404.

- El proxy (Caddy) pide y renueva solo el certificado. Publica `/api` y nada más.
- Para publicar otra versión: respaldo (`despliegue/respaldar.sh`), migraciones, `git pull` y otra vez el paso 5, fuera del horario
  escolar. Si la versión nueva no arranca, `publicar.sh` vuelve sola a la anterior.
- Los registros se ven con `docker compose -f despliegue/compose.yml logs -f backend`.
- Registra `https://api.<dominio>/salud` en un servicio que la llame cada 5 minutos y te escriba si no responde.

### Volver a la versión anterior

Si la versión nueva arranca pero falla en algo importante:

```bash
despliegue/publicar.sh --volver          # a la que estaba puesta antes; tarda un minuto, porque no compila
despliegue/publicar.sh --lista           # las que siguen guardadas en el servidor, las 4 últimas
```

- **La base no vuelve.** Una migración aplicada no se deshace: por eso cada una debe servir también para el código anterior (sección
  Cambiar la base). Restaurar un respaldo borraría los pedidos que llegaron después: es solo para cuando los datos se dañaron.
- Después, corrige, y publica una versión nueva. No borres la que falló: así queda en el historial.

### Vigilar

Con `ALERT_EMAIL`, el backend te escribe, una vez cada 6 horas por asunto, si:

| Asunto | Qué mirar |
|---|---|
| La API responde lento | Más de 1 de cada 20 peticiones pasó de 350 ms en 5 minutos. `docker stats` y el panel de Supabase, a esa hora |
| La API está fallando | Más del 0,5 % respondió un error 5xx. El registro dice cuál; si empezó al publicar, vuelve a la anterior |
| La base está lejos del servidor | No están en la misma región |
| Falló una tarea | El registro, a esa hora. Se repite sola |
| Hay cajas sin cerrar | Quién la abrió, en `GET /api/vendor/cash-sessions`. Se cierra con el dinero contado |
| Quedaron capturas vencidas sin borrar, o se llenó el tope de registros o el de enlaces de recuperación | Lo que dice el correo |

- Cada 5 minutos el registro lleva una línea con cuántas peticiones hubo, cuántas pasaron de 350 ms, cuántas fallaron y la más
  lenta: `docker compose -f despliegue/compose.yml logs backend | grep 'API: '`.
- Si se cae el servidor entero no puede avisar. Eso lo ve el servicio de afuera que llama a `/salud`.
- No se cuentan los envíos de capturas: lo que tardan depende de la señal del teléfono.

### Respaldos

1. Crea, una sola vez, un usuario que solo lee:
   `psql "<conexión directa>" -v clave_respaldo='<clave larga>' -f database/crear_rol_respaldo.sql`
2. Crea `despliegue/respaldo.env`. Al inicio de `despliegue/respaldar.sh` hay un ejemplo listo para copiar. Define también `AVISO_URL`,
   con una dirección gratuita de healthchecks.io: es lo único que te avisa si un día el respaldo no se hizo.
3. Pon el servidor en la hora de Ecuador: `timedatectl set-timezone America/Guayaquil && systemctl restart cron`. Suele venir en
   UTC, y ahí las 02:30 son las 21:30 de Ecuador. Al backend no le afecta: sus tareas ya usan la hora de Ecuador.
4. Prepara la nube, para no perder las copias si se pierde el servidor. Sirve tu Google Drive:

   ```bash
   mkdir -p despliegue/rclone && chmod 700 despliegue/rclone
   docker run --rm -it -v "$PWD/despliegue/rclone:/config/rclone" rclone/rclone:1 config
   ```

   Crea dos destinos. El primero, `drive`, de tipo `drive` y con permiso `drive.file`, que solo ve lo que él mismo sube; como el servidor
   no tiene navegador, responde que no a «auto config» y sigue lo que pide en tu computadora. El segundo, `cifrado`, de tipo `crypt`, con
   `drive:amaicoin-respaldos` como remoto y una contraseña generada. En `respaldo.env`, agrega `NUBE=cifrado:`.
   **Guarda la contraseña y la sal del segundo fuera del servidor**, en tu gestor de contraseñas: sin ellas, nadie puede leer las copias,
   tampoco tú.
5. Pruébalo con `despliegue/respaldar.sh`, y prográmalo con `crontab -e`: de madrugada y después de cada turno.

   ```
   30 2  * * * /opt/amaicoin/despliegue/respaldar.sh >> /var/log/amaicoin-respaldo.log 2>&1
   10 7  * * * /opt/amaicoin/despliegue/respaldar.sh >> /var/log/amaicoin-respaldo.log 2>&1
   45 13 * * * /opt/amaicoin/despliegue/respaldar.sh >> /var/log/amaicoin-respaldo.log 2>&1
   45 18 * * * /opt/amaicoin/despliegue/respaldar.sh >> /var/log/amaicoin-respaldo.log 2>&1
   ```

   Si tus turnos terminan a otra hora, cámbialas, y pon en healthchecks.io el mismo horario.
6. Comprueba que se pueda restaurar con `despliegue/probar_respaldo.sh`: levanta la copia en un PostgreSQL desechable y revisa
   que los saldos y el stock cuadren. Hazlo cada mes y antes de un cambio grande.

Con esto, si la base se daña, se pierde como mucho lo de un turno. Se guardan 30 días, aquí y en la nube. Las copias tienen datos
personales: no las saques del servidor sin cifrarlas.

Para recuperar una desde la nube, en cualquier computadora con Docker: crea los mismos dos destinos con la contraseña y la sal que
guardaste, y bájala. Llega ya descifrada.

```bash
docker run --rm -v "$PWD/despliegue/rclone:/config/rclone" rclone/rclone:1 lsl cifrado:
docker run --rm -v "$PWD/despliegue/rclone:/config/rclone" -v "$PWD/despliegue/respaldos:/respaldos" rclone/rclone:1 \
  copy cifrado:amaicoin-<fecha>.dump /respaldos
```

## Medir la carga

`carga/amaicoin.jmx` repite la hora pico del RNF-REN-01 con [JMeter](https://jmeter.apache.org/download_jmeter.cgi): 200
personas y 45 peticiones por segundo durante 30 minutos. La mitad consulta; el resto pide en efectivo (22 %), con TiendaCoin (22 %)
o con DeUna y su captura (5 %), renueva su sesión (1 %) o ingresa con su contraseña (1 %). **Usa siempre una base aparte**: los
pedidos y los libros no se pueden borrar.

El backend que se mide lleva además el perfil `carga`: guarda las capturas en la memoria en lugar de Cloudinary, no envía correos y
no limita por IP, porque JMeter llama siempre desde la misma. Con una base que no preparó `preparar.py`, no arranca.

Primero, en tu computadora, para comprobar que todo funciona:

```bash
createdb -U postgres amaicoin_carga
export DB_NAME=amaicoin_carga
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev        # crea las tablas; detenlo con Ctrl+C
pip install "psycopg[binary]" cryptography argon2-cffi
python3 carga/preparar.py --url postgresql://postgres:postgres@localhost:5432/amaicoin_carga
set -a; . carga/salida/claves.env; set +a                    # las claves con las que se firmaron las sesiones
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev,carga  # déjalo encendido
```

Y en otra terminal:

```bash
cd carga
jmeter -n -t amaicoin.jmx -Jusuarios=20 -Jrampa=10 -Jduracion=60 -Jcookie=amaicoin_refresh -l prueba.jtl -e -o informe-prueba
```

Después, de verdad: otro proyecto de Supabase con las migraciones, en la misma región que el de producción; el backend en el VPS con
esa base, con `claves.env` y con `SPRING_PROFILES_ACTIVE=prod,carga`, que se cambia en `despliegue/compose.yml`; y JMeter desde tu
computadora, no desde el mismo VPS:

```bash
python3 carga/preparar.py --url "<conexión directa de ese proyecto>"
cd carga
jmeter -n -t amaicoin.jmx -Jprotocolo=https -Jhost=api.<dominio> -Jpuerto=443 -l pico.jtl -e -o informe-pico
python3 preparar.py --url "<la misma>" --revisar
```

- Cumple si en `informe-pico/index.html` la columna «95th pct» está por debajo de 350 ms y «Error %», por debajo de 0,5 %. Los
  rechazos por stock (`AP008`) no cuentan como error, y con estos datos no debería haber ninguno. «Enviar la captura» se mira
  aparte: son 200 KB que dependen de tu conexión, y Cloudinary, que aquí no participa, agrega uno o dos segundos.
- `preparar.py` sube los límites por persona, para que basten 8.100 cuentas. La medición final hazla con `--topes-reales`, que los
  deja como en producción y crea unas 40.500.
- `--revisar` comprueba que no quedaron saldos descuadrados, stock negativo ni pedidos repetidos.
- Mira el servidor mientras corre, con `docker stats`. Si el backend pasa del 100 % de CPU, le falta un núcleo. Si no, y la
  latencia sube, prueba con más conexiones (`DB_POOL_SIZE`), sin pasar el límite de tu plan de Supabase.
- Repite `preparar.py` antes de cada medición: las sesiones valen 4 horas, y las que se renuevan se gastan. Cada cuenta admite 20
  pedidos abiertos, así que una base alcanza para dos mediciones completas; con `--topes-reales`, para una. Si vas a hacer más de
  81.000 peticiones, dilo al preparar, con `--peticiones`.
- Al terminar, vuelve a poner en el VPS la base, las claves y el perfil de producción.

Para medir solo la base, sin backend ni JMeter, usa un PostgreSQL de tu computadora que tenga `pgbench`:

```bash
python3 carga/medir_base.py --url postgresql://postgres:postgres@localhost:5432/postgres                     # unos 4 minutos
python3 carga/medir_base.py --url ... --historia 200000    # con cinco años de pedidos: más de media hora
python3 carga/medir_base.py --url ... --estres 180         # todo a la vez y al azar, durante 180 segundos
```

Los dos primeros miden también lo que el administrador tiene abierto todo el turno: la cola de capturas, las devoluciones y la
auditoría. Crea y borra la misma base aparte que `probar_base.py`: no corras los dos a la vez. Termina con error si algo falla, si más del
5 % pasa de 350 ms o si al final los saldos no cuadran.

## Probar

`./mvnw verify` levanta un PostgreSQL con Testcontainers, aplica las migraciones y arranca la aplicación.

`python3 database/probar_base.py` prueba la base sin Java: instala las migraciones con un propietario que no es superusuario
y la ataca con los dos usuarios del backend, también con muchas personas a la vez. Repite cada caso de la base del SRS (el
número, CP-NN, va en el nombre de cada sección). Tarda alrededor de un minuto. Necesita Docker y
`pip install "psycopg[binary]"`; con `--url` usa un PostgreSQL que ya tengas, en una base aparte que borra al terminar.

GitHub hace las dos cosas en cada push a `main`, y la de la base, en PostgreSQL 15 a 19: el resultado sale en la pestaña Actions.
Ahí queda también, como archivo `esquema-vigente`, la base completa con todas las migraciones aplicadas; en tu computadora sale con
`python3 database/esquema_vigente.py`.

Los lunes, y cada vez que cambia `pom.xml`, GitHub busca fallas de seguridad conocidas en las bibliotecas (Actions,
«Dependencias»). Si encuentra una, sube la versión en `pom.xml`. Si no afecta a este proyecto, anótala en `osv-scanner.toml` con su
motivo y una fecha para volver a mirarla:

```toml
[[IgnoredVulns]]
id = "GHSA-xxxx-xxxx-xxxx"
ignoreUntil = 2027-06-30
reason = "Solo afecta a…"
```

Con tu `.env` y Docker encendido, `python3 scripts/probar_api.py` prueba todas las rutas con Google, Brevo y Cloudinary de
verdad, y `python3 scripts/simular_compra.py` abre una página para hacer una compra de principio a fin. Los dos arrancan su
propia copia del backend con una base aparte, que borran al terminar.

## Carpetas

| Carpeta | Qué contiene |
|---|---|
| `database` | `schema.sql` (la fuente de V1 y de R), `crear_roles.sql`, `generar_migraciones.py`, `esquema_vigente.py` y `probar_base.py` |
| `carga` | `medir_base.py` (la base, con pgbench), el plan de JMeter y `preparar.py` |
| `despliegue` | Lo del servidor: `compose.yml`, `Caddyfile`, `publicar.sh` y los respaldos |
| `src/main/java/ec/amaicoin` | El código, por módulos |
| `src/main/resources/db/migration` | Lo que aplica Flyway: los archivos V, en orden, y R |
| `src/main/resources/reports` | Las once consultas de reportes, separadas por `-- name:` |
| `scripts` | Las dos pruebas con los servicios reales |
| `src/test` | Las pruebas, con las mismas carpetas |
| `.github/workflows` | La verificación de cada push y la búsqueda de fallas conocidas en las bibliotecas |

Cada funcionalidad se divide igual: `api` (controladores y DTOs), `application` (servicios con transacción) e
`infrastructure` (consultas y clientes propios).

## Cambiar la base

1. Escribe el cambio en un archivo nuevo de `src/main/resources/db/migration`, por ejemplo `V3__agregar_columna.sql`.
   Nunca edites uno que ya se aplicó en una base con datos que importan. Lo que hay hoy en la base está en `esquema-vigente` (sección
   Probar): `schema.sql` solo trae lo de V1 y la seguridad. Mientras no haya ninguna base publicada, puedes cambiar `schema.sql`
   directamente y volver a crear las de prueba.
2. Ejecuta `python database/generar_migraciones.py`. Actualiza la huella de R para que Flyway vuelva a aplicar la
   seguridad junto con tu cambio.
3. Agrega la regla nueva a `database/probar_base.py` y ejecútalo.
4. Ejecuta `./mvnw verify`.

Cada migración debe servir también para la versión del código que está publicada, porque se aplica antes que la nueva y porque quizá
haya que volver (sección Volver a la versión anterior). Agregar es seguro. Para quitar o renombrar algo hacen falta dos versiones: la
primera agrega lo nuevo y deja de usar lo viejo; la segunda, ya publicada la primera, lo borra.

## Licencia

Todos los derechos reservados: ver `LICENSE`. El material de otros autores está en `AVISOS.md`.

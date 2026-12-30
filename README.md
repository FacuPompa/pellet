# Pellet API

Backend de gestión para pequeñas distribuidoras y forrajerías, en evolución
hacia productos, existencias y ventas. Actualmente permite registrar clientes,
deudas y cobros en pesos argentinos, consultar saldos y conservar su historial.
Incluye alta, consulta y edición/desactivación del catálogo de productos.
Incluye movimientos básicos, consulta de existencias e historial paginado
de stock, y ventas al contado y a cuenta.

La aplicación registra pagos que ya ocurrieron; no mueve dinero ni integra
pasarelas de pago o facturación fiscal.

## Funcionalidades actuales

- Alta de productos con código único normalizado, nombre y precio en ARS.
- Consulta de producto por ID y catálogo paginado por código e identificador.
- Productos creados activos y con stock cero, fecha y usuario del alta.
- Alta y edición/desactivación/reactivación de productos reservadas a ADMIN;
  consulta para ADMIN y OPERATOR. Código, stock y datos de creación se conservan.

- Movimientos inmutables de stock con motivo, fecha, usuario y cantidades
  anterior/resultante. Carga inicial, entradas y ajustes de entrada/salida.
- Existencias no negativas, transacciones y bloqueo pesimista compartido con
  edición de productos. Movimientos manuales solo ADMIN.
- Registro de clientes y consulta por identificador.
- Registro de deudas asociadas a un cliente y consulta de sus deudas.
- Vencimiento opcional: si se omite, se asigna un mes calendario desde la fecha
  de registro en la zona America/Argentina/Buenos_Aires.
- Cobros parciales o totales con importe, medio de pago y momento de registro.
- Medios de pago: efectivo (CASH), transferencia (BANK_TRANSFER) y tarjeta (CARD).
- Rechazo de cobros superiores al saldo pendiente, incluyendo deudas saldadas.
- Consulta del importe original, total cobrado y saldo pendiente de una deuda.
- Consulta de totales de todas las deudas de un cliente; sin deudas devuelve ceros.
- Autoría de cobros obtenida del usuario autenticado: registeredBy al registrar
  y cancelledBy al anular.
- Anulación de cobros con motivo y fecha, conservando el importe y el registro original.
- Rechazo de una segunda anulación del mismo cobro.
- Historial por deuda con cobros vigentes y anulados, ordenado por fecha de
  registro e identificador; incluye autores, fecha y motivo de anulación.
- Usuarios persistidos con hashes BCrypt y roles OPERATOR y ADMIN.
- Login con JWT de 15 minutos y autenticación Bearer en el perfil dev;
  anulación reservada a ADMIN.
- Validación de importes positivos con hasta dos decimales.

El saldo se calcula desde la deuda y sus cobros vigentes; no se guarda como un saldo
mutable independiente.

## Tecnologías

Java 27 (entorno actual con JDK 27 EA), Spring Boot 4.1.2, Spring MVC,
Spring Data JPA, Bean Validation, Spring Security y Lombok. PostgreSQL 18 con
Docker Compose, migraciones Flyway y Gradle Wrapper 9.8.2.

El código se organiza en DTOs y servicios en domain, entidades y repositorios
JPA en persistence, y controladores, configuración HTTP y errores en web.

## Ejecución local

Requisitos: JDK 27 compatible con el proyecto y Docker con Compose.
Los comandos se ejecutan desde la raíz del repositorio.

1. Definir POSTGRES_PASSWORD para Docker Compose. Puede utilizarse un archivo
   local .env, excluido de Git.
2. Ejecutar `docker compose up -d postgres`.
3. Configurar la ejecución de la aplicación con SPRING_PROFILES_ACTIVE=dev y
   POSTGRES_PASSWORD con la contraseña de esa base. Spring no lee el archivo
   .env de Compose automáticamente.
4. Si se reutiliza una base existente con nombres personalizados, pasar también
   POSTGRES_DB y POSTGRES_USER al entorno de Spring (Compose lee .env; Spring no).
5. Ejecutar PelletApiApplication desde el IDE o `./gradlew bootRun` desde
   una terminal que tenga esas variables disponibles.

PostgreSQL se publica en 127.0.0.1:5433, con base pellet y usuario
pellet_app por defecto. POSTGRES_DB, POSTGRES_USER y POSTGRES_VOLUME permiten
conectar una instalación existente conservando sus datos. Para reutilizar un
volumen creado por otro proyecto de Compose, definir además
POSTGRES_VOLUME_EXTERNAL=true. El proyecto de Compose se llama pellet. Sus datos persisten
en un volumen de Docker. Cambiar la variable
de contraseña después de inicializar el volumen no cambia la contraseña de la
base existente.

La API local escucha en http://127.0.0.1:8080. Flyway aplica las migraciones y
Hibernate valida el esquema mediante ddl-auto=validate.

## Endpoints

| Método | Ruta | Operación |
| --- | --- | --- |
| POST | /api/sales | Registrar venta al contado o a cuenta |
| GET | /api/sales/{saleId} | Consultar detalle de venta |
| POST | /api/auth/login | Autenticar y obtener JWT en header Authorization |
| POST | /api/products | Registrar producto (ADMIN) |
| GET | /api/products/{productId} | Consultar producto |
| PUT | /api/products/{productId} | Editar nombre, precio y activo (ADMIN) |
| GET | /api/products/{productId}/stock | Consultar existencias |
| POST | /api/products/{productId}/stock-movements | Registrar movimiento (ADMIN) |
| GET | /api/products/{productId}/stock-movements?page=0&size=20 | Consultar historial de stock |
| GET | /api/products?page=0&size=20 | Consultar catálogo paginado |
| POST | /api/customers | Registrar cliente |
| GET | /api/customers/{customerId} | Consultar cliente |
| GET | /api/customers/{customerId}/sales?page=0&size=20 | Consultar ventas a cuenta del cliente |
| GET | /api/customers/{customerId}/account-movements | Consultar cuenta corriente |
| GET | /api/customers/{customerId}/balance | Consultar saldo total del cliente |
| POST | /api/debts | Registrar deuda |
| GET | /api/debts/customer/{customerId} | Consultar deudas paginadas de un cliente |
| GET | /api/debts/{debtId}/balance | Consultar saldo de deuda |
| POST | /api/payments | Registrar cobro |
| POST | /api/payments/{paymentId}/cancel | Anular cobro con motivo |
| GET | /api/payments/debt/{debtId}/history | Consultar historial de cobros de una deuda |

Las altas responden 201 y las consultas exitosas 200. Las entradas inválidas
responden 400, los clientes, deudas o cobros inexistentes 404, y los cobros
superiores al saldo o una segunda anulación del mismo cobro 409. Un cliente existente sin deudas devuelve una página con content vacío.

### Paginación de deudas

`GET /api/debts/customer/{customerId}?page=0&size=20` devuelve un objeto con
`content`, `page`, `size`, `totalElements`, `totalPages` y `last`. Esta respuesta
reemplaza la lista plana anterior. Las páginas empiezan en cero; el tamaño
predeterminado es 20 y admite valores de 1 a 100. El orden es vencimiento
ascendente y después identificador ascendente.

Una página fuera del rango devuelve 200 con contenido vacío y conserva los
totales. Parámetros numéricos fuera de los límites devuelven 400 con código
`invalid-pagination`; parámetros no numéricos también reciben 400. Un cliente
inexistente sigue recibiendo 404.

### Catálogo de productos

El alta recibe `code`, `name` y `price`. El código se normaliza quitando espacios
exteriores y convirtiendo a mayúsculas; no puede repetirse. Nombre y código son
obligatorios, con máximos de 255 y 50 caracteres; el precio es positivo y admite
hasta dos decimales. El código normalizado también debe caber en 50 caracteres.

La respuesta incluye `id`, `code`, `name`, `price`, `active`, `stockQuantity`,
`createdAt` y `createdBy`. Estado, stock, fecha y autor se asignan en el servidor.
La consulta paginada devuelve `content`, `page`, `size`, `totalElements`,
`totalPages` y `last`; usa página0/tamaño20 por defecto y tamaño entre1 y100.

Producto inexistente recibe404 con código `product-not-found`; código duplicado
recibe409 con `product-code-already-exists`. La edición recibe obligatoriamente `name`, `price` y `active`; permite
desactivar y reactivar sin borrar. Los productos inactivos siguen siendo
consultables. No hay borrado ni edición directa de existencias. La migración V7
crea products, sin datos de ejemplo.

### Existencias y movimientos

El POST de movimientos recibe `type`, `quantity` y `reason`. Tipos admitidos:
`INITIAL_LOAD`, `ENTRY`, `ADJUSTMENT_IN` y `ADJUSTMENT_OUT`. La cantidad es un
entero positivo hasta2147483647; no se truncan fracciones. Solo ADJUSTMENT_OUT
resta. El motivo es obligatorio y admite hasta255 caracteres. Autor, fecha y
existencias anterior/resultante se asignan en el servidor.

INITIAL_LOAD solo puede ser el primer movimiento; no es obligatorio realizarlo
antes de una entrada. Movimientos sobre productos inactivos se rechazan; sus
existencias siguen consultables. Stock negativo o desbordamiento, producto
inactivo y carga inicial posterior reciben409. Producto inexistente recibe404.
No se editan ni eliminan movimientos: las correcciones son nuevos ajustes.

La migración V8 crea stock_movements con restricciones e índices. Cada operación
bloquea la fila del producto y confirma stock/movimiento en una transacción.
La edición del producto usa el mismo bloqueo. Si la base informa un fallo de
bloqueo pesimista, la API devuelve409 con código `product-update-conflict`.
El historial GET acepta `page` (predeterminado0) y `size` (predeterminado20,
entre1 y100). Devuelve `content`, `page`, `size`, `totalElements`, `totalPages`
y `last`, ordenado por ID ascendente. Incluye todos los datos del movimiento.
Productos inactivos conservan acceso al historial para ADMIN y OPERATOR.
Producto existente sin movimientos o página fuera de rango devuelve200 con
contenido vacío; inexistente404 y parámetros inválidos400. Es una consulta de
solo lectura y no altera existencias.

Esto no aporta idempotencia: reenviar una entrada puede registrarla nuevamente.

### Cobros simultáneos y reintentos

El registro y la anulación bloquean la fila de la deuda hasta confirmar o
revertir la transacción. El segundo cobro sobre esa deuda calcula el saldo
después de obtener el bloqueo. Una anulación también lee el cobro después de
bloquear la deuda, para conservar el motivo, la fecha y el autor de la primera
anulación. Las deudas distintas pueden procesarse en paralelo.

Un cobro superior al saldo devuelve 409 (`payment-exceeds-balance`) y una
segunda anulación devuelve 409 (`payment-already-cancelled`). Ante un fallo de
bloqueo pesimista en cobranzas se responde 409 (`payment-update-conflict`).

`POST /api/payments` exige el encabezado `Idempotency-Key` con un UUID nuevo
por cada cobro intencional. Si falta o tiene un formato inválido, devuelve 400.
Si se corta la conexión, repetí la solicitud con **la misma clave**. La API
devuelve 201 con el ID, importe, fecha y autor originales, incluso si la deuda
ya quedó saldada o el cobro se anuló. El reenvío no reactiva el cobro.

Cambiar la deuda, el importe, el medio de pago o el usuario con una clave ya
registrada devuelve 409 (`idempotency-key-conflict`). Dos cobros legítimos por
el mismo importe necesitan claves distintas. Un intento rechazado no reserva
la clave. V12 garantiza la unicidad en PostgreSQL y conserva sin clave los
cobros anteriores. Los cobros y las ventas tienen claves independientes.

### Ventas

ADMIN y OPERATOR pueden registrar una venta con `POST /api/sales` y consultar
su detalle con `GET /api/sales/{saleId}`. El alta recibe `paymentMethod`
(`CASH`, `BANK_TRANSFER` o `CARD`) e `items`, una lista de 1 a 100 renglones con
`productId` y `quantity`. La cantidad es un entero positivo y cada producto
aparece una sola vez. La API registra el medio de pago informado.

**Reintentos de venta.** Para `POST /api/sales` es obligatorio enviar
`Idempotency-Key` con un UUID distinto por cada venta nueva. Sin clave o con un
formato inválido se responde 400. Guardá la clave antes de enviar la solicitud.
Si se pierde la respuesta, repetí el pedido con esa misma clave y el mismo usuario.
Recibís 201 con la venta original (incluidos precio, fecha y deuda, si corresponde).
El orden de los renglones puede cambiar. El reintento funciona incluso si el
producto ya se agotó o cambió de precio.

Si cambia el usuario, medio de pago, cliente, vencimiento solicitado, producto o
cantidad, la misma clave devuelve 409 (`idempotency-key-conflict`). Omitir el
vencimiento es distinto de indicar una fecha explícita. Dos compras iguales
con claves distintas son ventas independientes.

PostgreSQL serializa los intentos con la misma clave hasta que termina la
transacción. Si falla el alta se revierte todo y la clave queda libre. V13
agrega la clave única y el vencimiento solicitado a las ventas. Las anteriores
se pueden seguir consultando y carecen de clave para reintentos.

El servidor calcula el total y conserva el código, nombre y precio unitario de
cada renglón. La venta registra fecha y operador. Si falta stock o hay un producto
inactivo, se revierte toda la operación. Los movimientos `SALE` se generan al
confirmar la venta y muestran su `saleId` en el historial de existencias.
Para vender a cuenta enviá `customerId` de un cliente registrado en lugar de
`paymentMethod`. Podés enviar `dueDate` (YYYY-MM-DD) o usar el vencimiento
predeterminado de las deudas. Se genera una deuda por el total y se devuelve su
`debtId`. Los cobros posteriores se registran en `POST /api/payments` y el saldo
se consulta en `GET /api/debts/{debtId}/balance`. La deuda, la venta y las salidas
de stock se guardan juntas. V10 incorpora el vínculo entre venta y deuda.

El historial de ventas a cuenta de un cliente devuelve `content`, `page`, `size`,
`totalElements`, `totalPages` y `last`. Cada fila incluye ID de venta, fecha,
total, ID de deuda y vencimiento. El orden es fecha descendente y, en caso de
empate, ID descendente. Usa página 0 y tamaño 20 por defecto, con tamaños de 1
a 100. Un cliente existente sin ventas recibe una página vacía.

### Cuenta corriente

`GET /api/customers/{customerId}/account-movements?page=0&size=20` devuelve
movimientos paginados del cliente, con un tamaño de 1 a 100. Los cargos
(`CHARGE`) y las anulaciones (`PAYMENT_CANCELLATION`) tienen importe positivo.
Los cobros (`PAYMENT`) tienen importe negativo. Una venta a cuenta aparece
como un solo cargo con su `saleId` y `debtId`. Los cobros anulados conservan
su asiento y agregan la reversión con el mismo `paymentId`.

Los movimientos más recientes aparecen primero. Las deudas históricas sin
venta ni fecha de alta quedan al final con `occurredAt` nulo. V11 registra la
fecha de las deudas nuevas. El saldo actual se consulta en
`GET /api/customers/{customerId}/balance`.

## Acceso local

Configurar JWT_SECRET con una clave aleatoria local (por ejemplo, generada con
`openssl rand -base64 32`) en el entorno que ejecuta la aplicación y los tests,
además de las variables de PostgreSQL y SPRING_PROFILES_ACTIVE=dev. La propiedad
security.jwt.secret referencia esa variable; no guardar la clave en Git.

Enviar POST /api/auth/login sin autenticación, con username y password en el
body JSON. Con credenciales válidas responde 200, sin body, y un header
Authorization con el valor Bearer seguido del JWT. En Postman, usar después
Authorization → Bearer Token en las rutas protegidas y pegar solo el token.

Los tokens duran 15 minutos y se verifican firma HMAC256, emisor pellet-api,
expiración y presencia de sujeto. Cada petición carga los roles actuales desde
PostgreSQL. El flujo es stateless; Basic Auth está deshabilitado.

Las cuentas deben existir en app_users. V5 solo crea la tabla, sin insertar
credenciales. Las contraseñas se guardan como hashes BCrypt; no existe registro
público ni carga automática de usuarios.

OPERATOR puede consultar y registrar datos; ADMIN puede además anular cobros.
Credenciales incorrectas en login o peticiones protegidas sin JWT válido reciben
401; un operador que intenta anular recibe 403. Fuera del entorno local se requiere
HTTPS. La renovación de tokens no está implementada.

Los autores se conservan como usernames históricos. Los cobros anteriores a V6
pueden tener autor desconocido (null); no se les atribuye un usuario retroactivamente.

## Colección de Postman

En [docs/postman](docs/postman/README.md) se incluyen la colección de los endpoints
actuales y un entorno de ejemplo sin credenciales. La guía explica importación,
login, captura de tokens/IDs y recorrido con datos sintéticos. Ejecutarlo crea
registros en la base de prueba; no hace rollback ni sustituye los tests Gradle.

## Verificación y CI

Con PostgreSQL local iniciado y las variables del perfil dev disponibles,
ejecutar `./gradlew test --rerun-tasks`.

La batería actual contiene noventa y una pruebas:

- Una prueba de carga del contexto de Spring.
- Tres pruebas unitarias de PaymentEntity: cobro vigente, anulación que conserva
  los datos originales y rechazo de una segunda anulación sin sobrescribirla.
- Siete pruebas de integración con PostgreSQL: persistencia de la anulación,
  exclusión de anulados de saldos de deuda y cliente, registro de un nuevo cobro
  usando el saldo recuperado, historial con desempate por ID, cobro inexistente,
  conservación del autor ante una segunda anulación y autor desconocido en datos
  históricos. Verifican también la persistencia y respuesta de los autores.
- Cuatro pruebas unitarias de CurrentUserService: obtiene el username autenticado
  y rechaza contexto vacío, credenciales sin autenticar y autenticación anónima.

- Siete pruebas de paginación con PostgreSQL: filtro por cliente, orden y
  desempate, metadatos, página fuera del rango, cliente vacío o inexistente y
  límites de parámetros. Incluyen contrato MVC de parámetros predeterminados,
  respuesta paginada y errores 400/404 mediante MockMvc sin cadena de seguridad.

- Trece pruebas del catálogo con PostgreSQL y MockMvc usando la cadena real de
  seguridad/JWT: alta, normalización, persistencia, duplicados, consultas,
  paginación, validaciones y permisos, edición/desactivación/reactivación y
  conservación de código, stock y datos del alta. No simulan dos altas simultáneas.
- Dos pruebas unitarias del servicio: normalización/guardado y rechazo previo
  de código existente.
- Tres pruebas MVC del handler verifican el 409 por código de producto o clave
  de cobro duplicados. Otro fallo de integridad responde 500 con
  mensaje genérico y sin detalles internos.

- Cuatro pruebas unitarias de stock: suma/resta, compensación, cero exacto,
  insuficiencia, desbordamiento e inactividad.
- Ocho pruebas de stock con PostgreSQL: persistencia/reconstrucción, carga inicial,
  rechazo sin efectos, rollback por fallo de inserción, restricciones y tres
  escenarios con transacciones concurrentes (salidas, entradas y edición).
- Diez pruebas HTTP de stock con JWT: secuencia, validación estricta de enteros,
  autor del servidor, permisos, conflictos y productos inexistentes; historial
  paginado, vacío, extremos de página, orden estable con fechas iguales, filtro
  por producto, contenido histórico, lectura de inactivos y ausencia de cambios.

- Cuatro pruebas HTTP de reenvíos de ventas cubren el encabezado, conflictos,
  precios históricos, cambios de usuario, orden de productos y vencimiento.
- Tres pruebas de ventas con PostgreSQL verifican reenvíos simultáneos,
  conflictos con productos distintos y reintento tras revertir por falta de stock.
- Seis pruebas de ventas: precio histórico, validaciones, cobro parcial y
  rollback de ventas al contado y a cuenta con varios productos.

- Tres pruebas HTTP de cobros verifican claves inválidas, reenvíos, dos pagos
  iguales con claves distintas y conflictos por datos o usuario.
- Nueve pruebas de cobranzas en PostgreSQL cubren reintentos simultáneos,
  conflictos entre deudas, anulaciones y reutilización tras un rechazo. Las pruebas
  con transacciones independientes verifican cobros simultáneos, doble anulación y los dos órdenes de un cobro
  frente a una anulación. Comprueban la espera del bloqueo mediante `pg_blocking_pids`.

Las pruebas de integración crean sus propios datos y revierten sus transacciones
al terminar. Las pruebas de concurrencia usan fixtures comprometidos y los
eliminan al finalizar. La cobertura concurrente abarca existencias, edición de productos y cobros por deuda.
Los contratos HTTP y las validaciones de entrada también se comprobaron manualmente
con Postman y DataGrip.

Para ejecutar únicamente las pruebas unitarias de la entidad, sin Spring ni base:
`./gradlew test --tests '*PaymentEntityTest' --rerun-tasks`.

GitHub Actions compila y ejecuta las pruebas en PRs hacia main y en pushes a
main, utilizando PostgreSQL efímero independiente de la base local. El job se
llama Compilar. CI utiliza una clave JWT sintética exclusiva de pruebas,
independiente de la clave local. Todavía no hay despliegue automático (CD).

## Próximos pasos y límites actuales

- Ampliar las pruebas automatizadas de las reglas de negocio.
- Extender la protección contra reenvíos a movimientos manuales de stock.

El control de acceso actual está configurado para el perfil dev.
Los cobros anulados se excluyen del
cálculo de saldos y del saldo disponible al registrar nuevos cobros. No se contemplan saldos a favor ni reparto entre deudas.

Este README se actualizará con cada funcionalidad completada y verificada,
distinguiendo lo implementado de lo pendiente.

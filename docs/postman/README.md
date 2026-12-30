# Pellet API — Postman

Colección del alcance actual: autenticación, clientes, deudas, cobros/anulaciones
con historial y autoría, alta/consulta/edición/desactivación del catálogo y movimientos básicos de stock.
Incluye historial paginado de stock; incluye una prueba de reenvío de ventas al contado.

## Importar y preparar

1. Iniciar PostgreSQL y la aplicación con perfil dev y las variables indicadas
   en el README principal. Tener cuentas ADMIN y OPERATOR cargadas; el proyecto
   no crea cuentas automáticamente.
2. En Postman, usar **Import** para importar estos dos archivos:
   - `Pellet.postman_collection.json`.
   - `Pellet.local.example.postman_environment.json`.
3. Seleccionar el entorno **Pellet - Local (ejemplo sin secretos)**. Conviene
   duplicarlo para uso personal y conservar intacto el archivo de ejemplo.
4. Completar localmente `adminPassword` y `operatorPassword`. Ajustar los usernames
   si las cuentas no se llaman admin/operador. No subir ni compartir esos valores.
5. Mantener `baseUrl` sin barra final; por defecto `http://localhost:8080`.
6. Ejecutar **Login ADMIN** y **Login OPERATOR**. Los scripts capturan los JWT del
   header Authorization, quitando el prefijo Bearer, en `adminToken` y
   `operatorToken`. No hace falta copiar tokens a cada petición.

Los JWT duran15 minutos. Repetir los logins al expirar. Las peticiones heredan el
token de ADMIN salvo las que indican OPERATOR, login o casos sin autenticación.
No hace falta modificar manualmente Authorization.

## Recorrido recomendado

Ejecutar las carpetas y sus peticiones en orden desde la colección o con Runner,
una iteración y ejecución secuencial, sin datos externos:

1. **Autenticación:** logins válidos y errores401/400.
2. **Clientes:** crear un cliente sintético; consultar datos y saldo.
3. **Deudas:** registrar deuda de10000.25 sin dueDate (vencimiento automático),
   consultar página/saldo y comprobar validaciones/404.
4. **Cobros e historial:** registrar1000 como operador; comprobar sobrepago y
   validaciones; verificar403 al anular como operador; anular como ADMIN;
   repetir anulación409; consultar historial y saldo recuperado10000.25.
5. **Productos:** crear producto con código nuevo, consultar, paginar y probar
   duplicado, precios inválidos, permisos y falta/token inválido. Al final se
   edita, desactiva y reactiva el producto creado; se comprueba que no se altera
   su código y se prueban validaciones/permisos de PUT.

6. **Movimientos de stock:** crea un producto propio y captura stockProductId;
   carga10, ingresa5 y ajusta salida2 para obtener13. Comprueba validaciones,
   permisos e inactivo; reactiva, compensa la salida y registra una salida exacta
   para terminar en cero. Consulta historial vacío, inactivo y paginado; comprueba
   errores y permisos. El historial final tiene5 movimientos. No ejecuta
   movimientos sobre el producto del catálogo.

7. **Reenvíos de ventas:** con el producto activo en cero de la carpeta 06,
   ingresá 5 unidades y vendé 2. El alta genera `saleKey` y guarda `saleId`.
   «Reenviar la misma venta» reutiliza la clave y verifica el ID original.
   Cambiar la cantidad con la misma clave da 409. Deben quedar 3 unidades.
   Si se corta la conexión, conservá la clave y usá la petición de reenvío.
   Ejecutar el alta nuevamente genera otra clave y puede registrar otra venta.

Las peticiones incluyen tests del estado HTTP y, cuando corresponde, del código
ApiError, metadatos o autoría. Los resultados aparecen en Test Results.

**El recorrido modifica la base seleccionada:** crea un cliente, una deuda,
un cobro que después anula, un producto de catálogo y otro producto con
movimientos de stock y una venta al contado. No elimina registros ni hace rollback.
Usar una base local de prueba. Cada repetición agrega datos nuevos; no es una
prueba de carga ni una colección idempotente.

Las altas capturan `customerId`, `debtId`, `paymentId` y `productId`; crear producto
genera además un `productCode` único. Antes de cada alta se limpia su ID previo.
Si ejecutás pedidos sueltos, revisá que los IDs sean los del recorrido que querés
probar. Anular un cobro requiere completar antes su alta.

Las peticiones dependientes se omiten con un aviso en la consola si falta un token
o ID requerido. **Una petición omitida no cuenta como una prueba aprobada.**
Si Runner omite peticiones, revisar variables, credenciales y respuestas previas.

`missingId` vale2147483647 para casos de recurso inexistente. Comprobar que ese
ID no exista en la base elegida o sustituirlo por otro ID positivo inexistente.
Los ejemplos usan CASH; también existen BANK_TRANSFER y CARD. Para vencimiento
explícito, agregar dueDate en formato YYYY-MM-DD a una copia del pedido de deuda.

## Publicación y mantenimiento

- Los archivos versionados no contienen contraseñas ni JWT ni respuestas reales.
- Al exportar el entorno personal, eliminar contraseñas, tokens e identificadores
  antes de reemplazar el ejemplo. Marcar una variable como secret no garantiza
  que una exportación esté libre de secretos: revisar siempre el JSON.
- No guardar ejemplos de respuesta con datos de clientes reales.
- Actualizar colección y guía cuando una PR modifique los contratos de la API.
- No hay ejecución automática de esta colección en CI; las pruebas Gradle son
  independientes. Validar formato/scripts no equivale a ejecutar el recorrido.

Referencia de scripts y omisión de peticiones:
[Postman pm.execution](https://learning.postman.com/docs/tests-and-scripts/write-scripts/postman-sandbox-reference/pm-execution/).

### Reintentos de cobro

Cada ejecución de «Registrar cobro como operador» genera un UUID nuevo y lo
guarda en `paymentKey`. Para simular un reintento usá «Reenviar el mismo cobro»
con el mismo entorno. Debe responder 201 y conservar `paymentId`. La petición
siguiente cambia el importe con esa clave y debe responder 409. Si se perdió la
respuesta del alta, reutilizá la clave guardada y el mismo cuerpo aunque todavía
no tengas el ID. Volver a ejecutar el alta genera una operación independiente.

# Revisión de movimientos de stock

## Resultado y alcance

Registro de movimientos, consulta puntual de stock e historial paginado
implementados. Ventas pendientes. No hay edición/borrado de movimientos ni cambios
directos de stock. La corrección se registra como otro movimiento motivado.

## Orden de lectura sugerido

1. StockMovementType y DTO de entrada.
2. ProductEntity.applyStockMovement: reglas sin repositorios.
3. ProductRepository.findByIdForUpdate: bloqueo de fila.
4. StockService.registerMovement: coordinación transaccional.
5. StockMovementEntity y V8: datos y restricciones.
6. StockController, permisos, errores y tests.

## Archivos de aplicación, pruebas y documentación

Rutas relativas a la raíz del repositorio.

| Estado | Archivo | Cambio |
| --- | --- | --- |
| Creado | [StockMovementType.java](../src/main/java/com/facupompa/pellet/domain/model/StockMovementType.java) | Cuatro tipos: carga inicial, entrada y ajustes de entrada/salida. SALE queda pendiente. |
| Creado | [StockMovementEntity.java](../src/main/java/com/facupompa/pellet/persistence/entity/StockMovementEntity.java) | Registro inmutable con producto, cantidad, tipo, motivo, autor, fecha y stock anterior/resultante. |
| Modificado | [ProductEntity.java](../src/main/java/com/facupompa/pellet/persistence/entity/ProductEntity.java) | applyStockMovement valida activo/cantidad, calcula en long y evita negativos/desbordamiento antes de asignar. |
| Creado | [StockMovementRepository.java](../src/main/java/com/facupompa/pellet/persistence/repository/StockMovementRepository.java) | Guardar movimientos y comprobar si el producto tiene alguno. |
| Modificado | [ProductRepository.java](../src/main/java/com/facupompa/pellet/persistence/repository/ProductRepository.java) | findByIdForUpdate usa JPQL y PESSIMISTIC_WRITE. |
| Creado | [CreateStockMovementRequest.java](../src/main/java/com/facupompa/pellet/domain/dto/CreateStockMovementRequest.java) | Cantidad recibida como BigDecimal para rechazar fracciones, positiva, integral y dentro de Integer; motivo obligatorio. |
| Creado | [StockMovementResponse.java](../src/main/java/com/facupompa/pellet/domain/dto/StockMovementResponse.java) | Respuesta con movimiento y su efecto sobre existencias. |
| Creado | [ProductStockResponse.java](../src/main/java/com/facupompa/pellet/domain/dto/ProductStockResponse.java) | Respuesta de existencia actual por producto. |
| Creado | [StockService.java](../src/main/java/com/facupompa/pellet/domain/service/StockService.java) | Una transacción: bloqueo, validación de carga inicial, cambio de stock, movimiento y respuesta. Consulta puntual de stock. |
| Modificado | [ProductService.java](../src/main/java/com/facupompa/pellet/domain/service/ProductService.java) | La edición usa el mismo bloqueo para no sobrescribir existencias o competir con desactivación. |
| Creado | [StockController.java](../src/main/java/com/facupompa/pellet/web/controller/StockController.java) | POST /api/products/{productId}/stock-movements y GET /api/products/{productId}/stock. Autor desde autenticación. |
| Modificado | [DevSecurityConfig.java](../src/main/java/com/facupompa/pellet/web/config/DevSecurityConfig.java) | POST de movimientos solo ADMIN y exclusión CSRF de esa ruta. Lectura ADMIN/OPERATOR existente. |
| Modificado | [RestExceptionHandler.java](../src/main/java/com/facupompa/pellet/web/exception/RestExceptionHandler.java) | Errores de negocio409 y fallo de bloqueo pesimista409; producto inexistente conserva404. |
| Creado | [ProductInactiveException.java](../src/main/java/com/facupompa/pellet/domain/exception/ProductInactiveException.java) | Excepción específica de la regla, traducida a409. |
| Creado | [InsufficientStockException.java](../src/main/java/com/facupompa/pellet/domain/exception/InsufficientStockException.java) | Excepción específica de la regla, traducida a409. |
| Creado | [InitialStockAlreadyRecordedException.java](../src/main/java/com/facupompa/pellet/domain/exception/InitialStockAlreadyRecordedException.java) | Excepción específica de la regla, traducida a409. |
| Creado | [StockLimitExceededException.java](../src/main/java/com/facupompa/pellet/domain/exception/StockLimitExceededException.java) | Excepción específica de la regla, traducida a409. |
| Creado | [V8__create_stock_movements.sql](../src/main/resources/db/migration/V8__create_stock_movements.sql) | Tabla, FK, checks de tipo/cantidad/resultado, índice producto/id y unicidad parcial de carga inicial. V1..V7 intactas. |
| Creado | [ProductStockTest.java](../src/test/java/com/facupompa/pellet/persistence/entity/ProductStockTest.java) | Cuatro tests unitarios de reglas y preservación de producto. |
| Creado | [StockIntegrationTest.java](../src/test/java/com/facupompa/pellet/domain/service/StockIntegrationTest.java) | Ocho tests PostgreSQL: persistencia, restricciones, rollback y concurrencia real. Fixtures propios eliminados al terminar. |
| Creado | [StockHttpIntegrationTest.java](../src/test/java/com/facupompa/pellet/web/controller/StockHttpIntegrationTest.java) | Cinco tests HTTP con JWT, validación estricta, autor servidor, permisos y conflictos; transacciones revertidas. |
| Modificado | [README.md](../README.md) | Alcance real, endpoints, reglas, cobertura y límites. |
| Modificado | [Pellet.postman_collection.json](../docs/postman/Pellet.postman_collection.json) | Carpeta06 con25 peticiones nuevas. Colección total76, sin ejecución contra la API en esta tarea. |
| Modificado | [Pellet.local.example.postman_environment.json](../docs/postman/Pellet.local.example.postman_environment.json) | Variable vacía stockProductId, sin contraseñas ni tokens. |
| Modificado | [README.md](../docs/postman/README.md) | Orden del recorrido, producto independiente y efectos sobre datos. |

Este documento también es nuevo: docs/REVISION-MOVIMIENTOS-STOCK.md.

## Comprobaciones ejecutadas

- Java27, perfil dev, PostgreSQL local: test --rerun-tasks --no-daemon.
-56 tests,0 fallos/errores/omitidos; ejecución18 segundos.
- V8 aplicada y validación JPA exitosa. Fixtures eliminados/revertidos: no quedaron
  movimientos de prueba en la base.
- JSON de Postman, bodies, variables y sintaxis de148 scripts validados; no se
  ejecutó la colección ni se probó importación visual en Postman.
- diff --check sin errores. Sin commit ni push.

## Límites

- El bloqueo evita actualizaciones perdidas y stock negativo en las operaciones
  del producto que comparten este protocolo. No cambia garantías de cobranzas.
- Reenviar una entrada puede duplicarla: idempotencia pendiente.
- El fallo de bloqueo solo se traduce a409 cuando PostgreSQL/Spring lo informa;
  no se configuró un timeout de espera fijo por petición.
- La prueba de rollback fuerza una inserción inválida mediante llamada Java
  directa; una petición HTTP inválida se rechaza antes con400.
- No hay SALE, proveedores ni ventas todavía.

## Ampliación: historial paginado (2026-12-10)

- Nuevo domain/dto/StockMovementPageResponse.
- StockMovementRepository: consulta paginada por producto y countByProductId
  para páginas extremas, sin depender de un offset superior al admitido por JPA.
- StockService: validación y existencia de producto, consulta readOnly, ordenid,
  mapeo compartido toResponse para registro e historial. Sin bloqueo de escritura.
- StockController: GET /api/products/{productId}/stock-movements.
- StockHttpIntegrationTest: cinco pruebas nuevas de paginación, datos y orden
  con fecha igual, filtros, errores, inactivos, permisos y no modificación.
- README y Postman actualizados:86 peticiones, JSON/scripts válidos, no ejecución
  de colección en esta tarea. Tests Gradle:61 sin fallos,25segundos.
- Sin migración ni cambios de Security.

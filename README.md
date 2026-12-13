# Banco · microservicios Java

El servicio Clientes gestiona los datos personales y publica los cambios en una cola de eventos de PostgreSQL. El servicio Cuentas procesa esos eventos y gestiona las cuentas, los movimientos y los reportes por cliente.

El proyecto utiliza Java 21, Spring Boot 3.5.7, Spring Data JPA, Maven y PostgreSQL 16.

## Arranque con Docker

Desde la carpeta que contiene compose.yaml, con Docker Engine y Compose v2 en modo Linux, conexión para descargar imágenes y dependencias, y puertos 8081 y 8082 libres, ejecuta

```sh
docker compose config
docker compose up --build -d
docker compose ps
docker compose logs -f clientes cuentas
```

Espera a ver Started Aplicacion en ambos servicios. Ctrl+C sale de los logs. Comprueba [clientes](http://localhost:8081/api/clientes) y [cuentas](http://localhost:8082/api/cuentas). La primera consulta en una instalación nueva devuelve una lista vacía.

En Windows, inicia Docker Desktop y comprueba que `docker version` muestre tanto el cliente como el servidor. Si usas WSL 2 y Docker indica `Virtual Machine Platform not enabled`, revisa `wsl --status` y la característica de Windows **Plataforma de máquina virtual**. La validación de Compose por sí sola no comprueba el arranque.

Compose crea la base banco y monta BaseDatos.sql para inicializar las tablas en el primer arranque de un volumen vacío. Hibernate valida el esquema. Para usar otra contraseña establece DB_PASSWORD antes del primer arranque. La predeterminada es de demostración. El puerto de PostgreSQL queda interno y las API solo se publican en la interfaz local. No hay autenticación de las API. Usa datos ficticios.

## Demostración con datos nuevos

Elige **una** de las siguientes opciones por base vacía. Ambas crean los mismos datos con claves únicas. Para otra demostración independiente usa un nombre de proyecto nuevo con `docker compose -p banco2 up --build -d` después de detener la anterior con `docker compose down`. Agrega también `-p banco2` a los comandos posteriores. El volumen original se conserva.

* Importa Banco.postman_collection.json en Postman. Ejecuta la colección en orden con 1.000 ms de pausa entre solicitudes. Los scripts guardan los identificadores automáticamente. Un 404 al abrir una cuenta recién creada puede indicar que el evento aún está pendiente. Comprueba el ID y reintenta esa apertura.
* Con Node.js 22 o superior ejecuta `node verificar.mjs`. Lee las solicitudes del JSON, espera el arranque y comprueba estados HTTP, saldos, mensaje de rechazo y reporte. Sale con código distinto de cero si falla. Se pueden configurar CLIENTES_URL y CUENTAS_URL sin /api.

La colección agrega identificaciones DEMO, edades y género de ejemplo para completar campos ausentes. Crea además un cliente temporal para PUT y DELETE. El resultado esperado es

| Titular | Cuenta | Apertura | Operación | Disponible |
|---|---|---:|---:|---:|
| Jose Lema | 478758 | 2000 | −575 | 1425 |
| Marianela Montalvo | 225487 | 100 | +600 | 700 |
| Juan Osorio | 495878 | 0 | +150 | 150 |
| Marianela Montalvo | 496825 | 540 | −540 | 0 |
| Jose Lema | 585545 | 1000 | sin movimiento | 1000 |

### Verificación ampliada

En una instalación vacía, en lugar de la corrida básica, ejecuta `node verificar.mjs --concurrencia`. Tras validar los ejemplos, el script envía dos retiros de 800 sobre la cuenta 585545. Debe aprobarse uno y quedar 200. Esto altera deliberadamente el último saldo de la tabla. Ambas modalidades verifican además que se rechacen duplicados, importes inválidos, movimientos fuera de orden y rangos invertidos.

El flujo [.github/workflows/docker.yml](.github/workflows/docker.yml) levanta los contenedores en un ejecutor Linux de GitHub Actions, ejecuta la verificación ampliada y detiene Cuentas. Crea un cliente mientras el consumidor está detenido. Al arrancar Cuentas comprueba el saldo persistido y espera el reporte del nuevo cliente. Se puede lanzar desde Actions tras publicar el proyecto.

Para ejecutar los scripts propios de Postman por consola en otra instalación vacía, usa Node.js y npm con `npx --yes newman@6.2.3 run Banco.postman_collection.json --delay-request 1000`. La colección contiene 26 solicitudes y 62 comprobaciones. El verificador de Node lee las solicitudes y ejecuta sus propias comprobaciones.

## Contrato HTTP

Todas las rutas comienzan por /api. Los cuerpos son JSON. Consulta ejemplos completos en la colección.

| Puerto | Recurso | Colección | Recurso individual |
|---|---|---|---|
| 8081 | /clientes | GET, POST | GET, PUT, DELETE /clientes/{clienteId} |
| 8082 | /cuentas | GET, POST | GET, PATCH /cuentas/{numeroCuenta} |
| 8082 | /movimientos | GET, POST | GET, PATCH /movimientos/{id} |
| 8082 | /reportes | GET con cliente y fecha | — |

PUT reemplaza los datos editables del cliente, incluida la clave. DELETE realiza baja lógica y reserva la identificación. PATCH admite estado para cuenta y descripcion para movimiento. Los importes admiten hasta dos decimales, un valor positivo deposita y uno negativo retira. Se rechazan cero, fechas futuras y fechas anteriores al último movimiento de esa cuenta. Sin fecha se usa el día de Bogotá. Se admiten fechas históricas para reproducir la prueba.

Envía `edad` como entero de 0 a 130, `estado` como booleano y los importes como números JSON. Usa cadenas de 1 a 30 dígitos para los números de cuenta. Se eliminan los espacios exteriores de la identificación antes de comprobar su unicidad. Se rechazan propiedades repetidas y desconocidas. Para la fecha usa `AAAA-MM-DD`. Una cadena vacía es inválida. Omitir la fecha o enviar `null` utiliza el día actual.

```http
POST /api/movimientos
Content-Type: application/json

{"numeroCuenta":"478758","valor":-575,"fecha":"2022-02-10"}
```

Consulta el informe sustituyendo el UUID por el clienteId de Marianela obtenido en GET /api/clientes.

```http
GET /api/reportes?fecha=2022-02-08,2022-02-10&cliente=<UUID>
```

El rango incluye ambos extremos. El objeto devuelve cliente, cuentas con saldos actuales incluso sin operaciones y movimientos del período en orden descendente con su saldo histórico. Relaciona ambas listas mediante numeroCuenta. Para obtener el saldo inmediatamente anterior a cada operación resta valor a saldo. La respuesta difiere de la tabla plana de referencia para evitar repetir las cuentas.

Los códigos de éxito son 200, 201 para creación y 204 para baja. Entre los errores se usan 400 por entrada inválida, 404 por recurso ausente, 409 por estado incompatible y 422 con `{"mensaje":"Saldo no disponible"}` por sobregiro.

## Pruebas

Docker ejecuta las pruebas al construir cada imagen. Para ejecutarlas sin Docker usa JDK 21 y Maven 3.9 desde la raíz.

```sh
mvn -f clientes/pom.xml test
mvn -f cuentas/pom.xml test
```

Las 18 pruebas incluyen dos unitarias de Cliente y 16 de integración. El perfil de prueba usa H2 en modo PostgreSQL, el mismo BaseDatos.sql y la configuración JSON de cada aplicación. Las pruebas de duplicados y reversión provocan errores SQL deliberados. Comprueba el resumen de Maven con cero fallos y errores.

La comprobación final de compatibilidad requiere ejecutar la demostración sobre Compose. Si falla el arranque revisa `docker compose logs db clientes cuentas`. Cambiar BaseDatos.sql no actualiza volúmenes existentes. Detén los servicios con `docker compose down`.

## Decisiones y límites

* **Rendimiento.** El índice por cuenta, fecha e identificador permite buscar el último movimiento en el mismo orden que usa el reporte. Los listados completos requieren paginación si aumenta el volumen.
* **Escalabilidad.** El bloqueo se limita a la cuenta que se modifica. Las operaciones sobre la misma cuenta se serializan. Los dos servicios comparten PostgreSQL y el consumidor bloquea lotes de hasta 100 eventos. Antes de añadir consumidores conviene medir la espera de los bloqueos y la antigüedad de los eventos pendientes.
* **Resiliencia.** Clientes guarda el cambio y el evento en una transacción. Cuentas procesa los pendientes al volver a arrancar e ignora versiones antiguas. Durante ese intervalo puede seguir viendo el estado previo. Una caída de la base compartida afecta a ambos servicios. Un reintento de un depósito confirmado puede duplicarlo porque no hay clave de idempotencia.

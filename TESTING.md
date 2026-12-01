# Tests del backend

Suite de tests automatizados de los 10 microservicios de `minikosbreb`. Antes de esta suite había 0 tests.

## Resumen

| Módulo | Tests | Desactivados | Cobertura líneas | Cobertura ramas |
|---|---:|---:|---:|---:|
| shared-lib | 24 | 0 | 95.9 % | 85.0 % |
| auth-service | 110 | 0 | 88.9 % | 91.9 % |
| gateway-service | 59 | 0 | 93.0 % | 97.5 % |
| tenant-service | 57 | 0 | 83.6 % | 69.6 % |
| billing-service | 41 | 0 | 80.8 % | 70.4 % |
| payment-service | 51 | 0 | 85.8 % | 79.6 % |
| fleet-service | 46 | 0 | 89.8 % | 55.7 % |
| customer-service | 25 | 0 | 79.9 % | 57.1 % |
| booking-service | 56 | 0 | 80.3 % | 67.1 % |
| meet-service | 46 | 0 | 88.2 % | 66.7 % |
| admin-service | 28 | 0 | 87.8 % | 100 % |
| **Total** | **543** | **0** | **86.3 %** | **74.0 %** |

Medido con `mvn clean verify` el 2026-12-01 (JDK 25). Ya no queda ningún test `@Disabled`.

La cobertura de ramas baja en algunos servicios por código que estos tests no ejecutan: el `equals`/`hashCode` generado por Lombok, las clases `*Config` y los bucles infinitos de los consumidores de Redis Streams.

## Cómo ejecutarlos

Requisitos: JDK 21 o superior (probado con JDK 25) y Maven 3.9. **No hace falta** Postgres, Redis, Docker ni Stripe.

```bash
# Todos los tests + informe de cobertura (target/site/jacoco/index.html en cada módulo)
mvn clean verify

# Un solo servicio
mvn -pl booking-service -am test

# Una sola clase
mvn -pl auth-service -am test -Dtest=AuthServiceTest -Dsurefire.failIfNoSpecifiedTests=false
```

Si `JAVA_HOME` apunta a un JDK que ya no existe, Maven falla con *"The JAVA_HOME environment variable is not defined correctly"*. Para corregirlo:

```bash
export JAVA_HOME=$(/usr/libexec/java_home)
```

### Tests de regresión de bugs

Cada bug corregido tiene al menos un test cuyo `@DisplayName` empieza por su identificador (`BUG-...`). Para localizar el test de un bug:

```bash
grep -rn 'BUG-BOO-01' --include='*Test.java' .
```

## Estrategia

| Tipo | Herramienta | Qué cubre |
|---|---|---|
| Unitarios de servicio | JUnit 5 + Mockito | Reglas de negocio, validaciones, aislamiento por tenant y eventos publicados en Redis Streams |
| Capa web | `@WebMvcTest` + MockMvc | Rutas, códigos HTTP, validación `@Valid`, cabeceras (`X-Tenant-Id`, `X-User-Id`) y el `TenantInterceptor` y la `SecurityConfig` reales |
| Gateway reactivo | `MockServerWebExchange` | Filtros globales (auth, tenant, rate limit) y orden de ejecución |
| Clientes HTTP | `WebClient` con `ExchangeFunction` en memoria | URLs, métodos, cabeceras y manejo de errores, sin red |
| Stripe | `Mockito.mockStatic` | `PaymentIntent`, `Customer`, `Refund` y `PaymentMethod`, sin llamadas reales |
| Criptografía | AES-256-GCM real | Cifrado y descifrado, aislamiento entre tenants y detección de manipulación |
| WebSocket (meet) | `RoomStateService` real + sesiones simuladas | Señalización WebRTC: join, offer/answer/ICE, chat, admit/reject |
| Configuración | SnakeYAML | Tabla de rutas del gateway en `application-dev.yml` |

### Qué no cubre todavía

- **Integración con BD real.** Repositorios JPA, consultas `@Query`, migraciones Flyway y el `search_path` por schema contra Postgres. Esto pide Testcontainers (Postgres + Redis) y Docker en marcha.
- **End-to-end entre servicios.** Por ejemplo registro → tenant creado → suscripción free, con Redis Streams real.
- Los bucles `startConsuming()` en ejecución continua. Se prueba una iteración del bucle y `processMessage`.

## Cambios de build necesarios

Están en el `pom.xml` raíz y en los `pom.xml` de cada módulo:

- **Lombok 1.18.36 → 1.18.42** (propiedad `lombok.version`). La versión anterior no compila con JDK 23 o superior; `mvn compile` fallaba con `TypeTag :: UNKNOWN`.
- **Mockito 5.23 / ByteBuddy 1.18** fijados antes de los BOM de Spring, para que los mocks funcionen en JDK 21–25.
- **Surefire 3.5.2**, que carga Mockito como `-javaagent`.
- **JaCoCo 0.8.14** para la cobertura (`mvn verify`).

## Bugs corregidos

Cada bug corregido conserva un test con su identificador (en `@DisplayName`) que protege el arreglo.

| ID | Servicio | Problema | Arreglo |
|---|---|---|---|
| BUG-SEC-01 | auth, payment, fleet, customer, booking, meet | **Inyección SQL**: `X-Tenant-Id` se concatenaba en `SET search_path` y en los nombres de schema. | `shared-lib` → `TenantIds`: solo se aceptan UUID canónicos. Los interceptores responden **400** ante un tenant inválido y `TenantContext` nunca guarda uno. El gateway elimina las cabeceras internas (`X-User-*`, `X-Schema-Name`, `X-Tenant-Slug`) que mande el cliente. |
| BUG-SEC-02 | auth | `POST /admin/auth/admins` era público. | Solo un **SUPER_ADMIN de plataforma** puede crear admins y cualquier admin de plataforma puede listarlos. Los tokens de admin reciben la autoridad `PLATFORM_ADMIN`, que un usuario de tenant nunca tiene. `createdBy` sale del token, no de `X-Admin-Id`. |
| BUG-AUTH-01 | auth | El refresh token se guardaba en claro y se buscaba por hash, así que no funcionaba nunca. | Se guarda `hash(token)`. |
| BUG-AUTH-03 | auth | A `SKIP_PATHS` les faltaba la `/` inicial. | Corregido. |
| BUG-AUTH-04 | auth | `/auth/logout` sin autenticar daba 500. | Las rutas no públicas exigen autenticación (`anyRequest().authenticated()`) y sin token responden **401**. Un token de un usuario borrado o inactivo ya no da 500. |
| BUG-BIL-01 | billing | `/billing/activate` subía de plan sin comprobar el pago. | Se recupera el PaymentIntent de Stripe y se exige: `succeeded`, tenant y plan correctos en metadata, importe y moneda exactos, y que no se reutilice un pago ya aplicado. El override de admin tiene su propio endpoint (`/billing/admin/subscriptions/{id}/override`), que exige `X-User-Type: ADMIN`. |
| BUG-PAY-01 | payment | AES-GCM con IV fijo y claves de tenant guardadas en claro. | IV aleatorio por cifrado (`v2:base64(iv‖cifrado)`). Las claves de tenant se envuelven con la master key (`w1:`). Los datos antiguos se siguen descifrando. |
| BUG-PAY-02 | payment | La idempotencia no evitaba el segundo cobro. | Un duplicado devuelve el mismo PaymentIntent guardado en Redis; si el primero sigue en curso responde error. Si la creación falla, se libera la clave. |
| BUG-GW-01 / 02 | gateway | La URL de tenant-service se construía sin `/` y la petición se perdía si el tenant no existía. | Se normaliza la URL. Con tenant desconocido la cadena continúa exactamente una vez, y los errores aguas abajo ya no la reejecutan. |
| BUG-GW-03 | gateway, auth | No había forma de validar las API keys. | Nuevo `GET /auth/validate-api-key` (`X-API-Key` + `X-Tenant-Id`), que busca el hash en el schema del tenant y actualiza `last_used_at`. El gateway exige un tenant válido (por subdominio o `X-Tenant-Id`) e inyecta `X-User-Role/Type: API_KEY`. |
| BUG-GW-04 | gateway | `Authorization: Basic` sin API key llamaba a `validateApiKey(null)`. | Responde 401 directamente. |
| BUG-GW-05 | gateway | `admin-auth` y `admin-service` compartían `Path=/api/v1/admin/**`. | `admin-auth` pasa a `/api/v1/admin/auth/**`. Ambas rutas se añaden también a `application-prod.yaml`, donde faltaban. |
| — | gateway, admin | Al hacerse alcanzable, el panel de admin quedaba abierto a cualquier usuario autenticado. | El gateway responde **403** en `/api/v1/admin/**` si el token no es de admin (`X-User-Type` lo fija el gateway). admin-service exige además `X-User-Type: ADMIN`. A los admins no se les envía `X-Tenant-Id`. |
| BUG-ADM-01 | admin | Llamaba a `GET /tenants` (inexistente), así que el panel mostraba 0 tenants. | Usa `/tenants/all`. |
| BUG-MEET-01 | meet | Las claves de Redis eran distintas al escribir y al leer, así que ninguna sala existía para los invitados. | Prefijo único `meet:room:`. |
| BUG-MEET-02 | meet | Condición invertida al entrar en una sala existente. | El invitado entra en la sala de espera, recibe WAITING y el host recibe KNOCK. Quien diga ser host en una sala ya creada se trata como invitado y no puede apropiarse de ella. |
| BUG-GEN-01 | todos | No había `@RestControllerAdvice`, así que cualquier error de negocio (email duplicado, recurso inexistente...) respondía 500. | `shared-lib` → `ApiExceptionHandler`, activado en los 9 servicios servlet con un `GlobalExceptionHandler`. Las respuestas son RFC 7807 (`application/problem+json`, mensaje en `detail`). Excepciones tipadas: `NotFoundException` (404), `ConflictException` (409), `UnauthorizedException` (401) y `UpstreamServiceException` (502, fallos de Stripe). `IllegalArgumentException` → 400; validación `@Valid` → 400 con `errors` por campo; el resto → 500 con un mensaje genérico (el detalle solo va al log). Las excepciones de Spring Security siguen dando 401/403. |
| BUG-AUTH-05 | auth | La semilla `admin@platform.com` (V5) tenía un hash bcrypt que no correspondía a la contraseña de su comentario, así que nadie podía entrar al panel de admin. Además, el login de admin registraba en el log si la contraseña era correcta. | `AdminBootstrap` crea el primer SUPER_ADMIN al arrancar a partir de `ADMIN_EMAIL` / `ADMIN_PASSWORD` (mínimo 12 caracteres) / `ADMIN_NAME`, solo si no existe ninguno activo. La migración V6 desactiva la semilla si sigue intacta (V5 no se toca para no romper el checksum de Flyway). Se elimina el log. |
| BUG-BIL-02 | billing | La entidad `Subscription` declara la columna `requests_used`, pero ninguna migración la creaba, así que billing-service no arrancaba contra una base de datos real (`ddl-auto: validate`). Los tests con mocks no lo detectaban. | Migración V7, que añade la columna. Detectado y verificado al arrancar el backend contra Postgres. |
| BUG-TEN-01 | tenant | La regex del slug (`[^a-z0-9]]`) no saneaba: `john.doe@...` generaba el slug `john.doe`. | `TenantEventConsumer.toSlug`: minúsculas, cualquier secuencia no alfanumérica → `-`, sin guiones al principio ni al final y `tenant` si queda vacío. |
| BUG-TEN-02 | tenant | Bucle infinito en el consumidor si `createWithId` lanzaba `IllegalArgumentException` por otro motivo. | Solo un slug ocupado (`ConflictException`) provoca reintento con sufijo, como máximo 50 veces. Un `userId`/`tenantId` que no es UUID descarta el evento. |
| BUG-TEN-03 | tenant | `create()` (`POST /tenants/create`) no aprovisionaba el schema del tenant. | `create()` delega en `createWithId` con un UUID nuevo, así que hace lo mismo que el alta por evento. |
| BUG-TEN-04 | tenant, billing | `init()` llamaba a `startConsuming()` por auto-invocación, así que `@Async` no aplicaba y el bucle bloqueaba el hilo de arranque. | El consumidor corre en un hilo propio (`tenant-stream-consumer` / `billing-stream-consumer`, daemon) que se detiene con `@PreDestroy`. Se quita `@EnableAsync`. |
| BUG-FLE-01 | fleet | IDOR: tarifas y temporadas se leían y modificaban sin comprobar el tenant. | `addPricing`/`listPricing` exigen que el vehículo sea del tenant (404 si no). `removePricing`/`deleteSeason` ignoran registros de otro tenant. |
| BUG-FLE-02 | fleet | Se aceptaban temporadas con `endDate < startDate`. | 400 si `endDate` es anterior a `startDate` o si `multiplier <= 0`. |
| BUG-FLE-03 | fleet | `TenantAwareDataSource.getConnection(user, pass)` ignoraba las credenciales. | Las pasa al `DataSource` real. |
| BUG-CUS-01 | customer | `GET /customers?search=` ignoraba el parámetro. | Con `search` no vacío llama a `CustomerService.search`. |
| BUG-BOO-01 | booking | `update()` cambiaba las fechas sin volver a comprobar la disponibilidad. | Si cambian las fechas se valida el rango y se comprueba la disponibilidad excluyendo la propia reserva (`AvailabilityService.isAvailable(..., excludedBookingId)`). Responde 409 si hay solape. |
| BUG-BOO-02 | booking | `create()` aceptaba `endDate < startDate`. | 400 si `endDate` no es posterior a `startDate`. |
| BUG-BOO-03 | booking | `list` y `create` estaban mapeados en `/bookings/`, así que `GET /bookings` respondía 404. | Mapeados en `/bookings` y `/bookings/`. |
| BUG-MEET-03 | meet | `removeSession` lanzaba `UnsupportedOperationException` cuando la sala no tenía sala de espera. | Ya no se usa el `Set.of()` inmutable. |
| BUG-MEET-04 | meet | `ADMIT` sobre una sesión inexistente lanzaba NPE (faltaba un `return`). | Responde ERROR al host y no hace nada más. |
| BUG-MEET-05 | meet | Al desconectar nunca se emitía PARTICIPANT_LEFT (iteraba `getRoomSessions("")`). | Se usa la sala de la sesión (`RoomStateService.getSessionRoom`): se avisa al resto y se registra la salida en BD. |
| BUG-MEET-06 | meet | Un `JOIN_ROOM` sin `tenantId` lanzaba NPE. | Sin un `tenantId` UUID válido responde ERROR y no registra la sesión. |
| BUG-ADM-03 | admin | `updatePlan` usaba `Map.of`, así que una actualización parcial lanzaba NPE. | Solo se envían los campos informados; una petición vacía es 400. |

### Cambios de comportamiento a tener en cuenta al desplegar

- **auth-service**: cualquier ruta que no sea pública exige un JWT válido (antes todo era `permitAll`). Las públicas son: register, login, refresh, validate, validate-api-key, admin login, `actuator/health` y `actuator/info`.
- **Refresh tokens existentes**: los guardados antes del arreglo estaban en claro y ya no se encuentran. Nunca funcionaron, así que no afecta a ningún usuario.
- **Secretos de pasarela ya cifrados**: siguen funcionando. Se pasan al formato nuevo al volver a guardar la configuración de pagos.
- **Integraciones con API key**: deben llamar por el subdominio del tenant o enviar `X-Tenant-Id`.
- **Super admin (BUG-AUTH-05)**: hay que definir `ADMIN_EMAIL` y `ADMIN_PASSWORD` en el primer arranque de auth-service. En Docker se leen de `infra-java-sass/.env`; con `start-all.sh`, de `minikosbreb/.env.admin` (ninguno de los dos se versiona). Una vez creado, cambiar las variables no cambia la contraseña.
- **Formato de errores (BUG-GEN-01)**: los errores llegan como JSON ProblemDetail con el mensaje en `detail`. El frontend (`lib/api.ts`, `lib/adminApi.ts`) muestra el cuerpo tal cual con `res.text()`, así que el usuario verá el JSON entero hasta que se lea `detail`. Además, `api.ts` trata cualquier 401 como sesión caducada e intenta refrescar el token.
- **Override de plan desde el panel admin**: ahora usa `/billing/admin/subscriptions/{tenantId}/override`. El frontend no cambia porque llama a admin-service.
- **Alta de tenant por API (BUG-TEN-03)**: `POST /tenants/create` ahora crea el schema del tenant. Si falla el aprovisionamiento, la petición falla y no se publica `TENANT_CREATED`.
- **Tarifas de fleet (BUG-FLE-01)**: `GET/POST /fleet/vehicles/{id}/pricing` responde 404 si el vehículo es de otro tenant.
- **Edición de reservas (BUG-BOO-01)**: mover las fechas a un hueco ocupado responde 409.
- **Meet (BUG-MEET-06)**: `JOIN_ROOM` exige `tenantId` con formato UUID.
- **Admin (BUG-ADM-03)**: actualizar un plan sin ningún campo responde 400.

## Observaciones sin test

- admin-service llama a `PUT /billing/plans/{id}`, pero ese endpoint no existe en billing-service.
- En tenant y billing no hay autorización por rol: cualquier usuario de tenant autenticado puede llamar a `/tenants/all` o `/tenants/{id}/status`, o leer `/billing/subscriptions` de todos los tenants a través del gateway.
- `Stripe.apiKey` es estático y global. Con varios tenants concurrentes, uno puede cobrar con la clave de otro. Conviene usar `RequestOptions` en cada llamada.
- Los servicios confían en las cabeceras que fija el gateway (`X-Tenant-Id`, `X-User-*`). Quien llegue a ellos sin pasar por el gateway puede falsificarlas, así que en producción solo el gateway debe ser accesible.

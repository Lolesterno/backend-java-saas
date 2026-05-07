# Gateway Service

**URL base:** `http://localhost:8080`  
**Puerto:** `8080`

El gateway es el único punto de entrada público. Todos los requests externos deben pasar por aquí.

---

## Routing

| Path | Servicio destino | Puerto interno |
|------|-----------------|----------------|
| `/api/v1/auth/**` | auth-service | 8001 |
| `/api/v1/tenants/**` | tenant-service | 8002 (pendiente) |
| `/api/v1/billing/**` | billing-service | 8003 (pendiente) |

El prefijo `/api/v1` es eliminado antes de hacer el proxy (`StripPrefix=2`).

---

## Autenticación

Todos los endpoints excepto los públicos requieren uno de los siguientes:

**JWT via header:**
```
Authorization: Bearer <access_token>
```

**API Key via header:**
```
X-API-Key: sk_live_... | sk_sandbox_...
```

### Rutas públicas (sin autenticación)
```
POST /api/v1/auth/register
POST /api/v1/auth/login
POST /api/v1/auth/refresh
GET  /actuator/health
```

---

## Rate Limiting

Implementado con Bucket4j + Redis (token bucket).

| Configuración | Valor por defecto |
|---------------|-------------------|
| Capacidad máxima | 100 requests |
| Recarga | 100 tokens cada 60 segundos |
| Scope | Por tenant (si tiene `X-Tenant-Id`) o por IP |
| Redis key | `rate_limit:tenant:<id>` / `rate_limit:ip:<ip>` |

**Response cuando se supera el límite:**
```
HTTP 429 Too Many Requests
```

---

## Filtros globales

| Filtro | Orden | Descripción |
|--------|-------|-------------|
| `RateLimitFilter` | -1 | Se ejecuta primero, antes de autenticar |
| `AuthenticationFilter` | 0 | Valida JWT o API Key contra auth-service |

---

## Headers propagados a servicios internos

Después de autenticar, el gateway enriquece el request con:

| Header | Descripción |
|--------|-------------|
| `X-User-Id` | UUID del usuario autenticado |
| `X-Tenant-Id` | UUID del tenant |
| `X-User-Role` | Rol del usuario (`OWNER`, etc.) |

Los servicios internos confían en estos headers — nunca deben estar expuestos públicamente.

---

## Errores

| Status | Causa |
|--------|-------|
| 401 | Sin token / token inválido |
| 429 | Rate limit excedido |
| 502 | Servicio destino no disponible |
# Auth Service API

**Base URL (directo):** `http://localhost:8001`  
**Base URL (gateway):** `http://localhost:8080/api/v1/auth`  
**Puerto:** `8001`

---

## Autenticación

Los endpoints protegidos requieren el header:
```
Authorization: Bearer <access_token>
```

---

## Endpoints

### POST /register
Registra un nuevo usuario y retorna tokens de acceso.

**Request**
```json
{
  "email": "user@example.com",
  "password": "minimo8caracteres"
}
```

**Response 200**
```json
{
  "accessToken": "eyJhbGci...",
  "refreshToken": "base64url..."
}
```

**Errores**
| Status | Motivo |
|--------|--------|
| 400 | Email inválido o password menor a 8 caracteres |
| 409 | Email ya registrado |

---

### POST /login
Autentica un usuario existente.

**Request**
```json
{
  "email": "user@example.com",
  "password": "minimo8caracteres"
}
```

**Response 200**
```json
{
  "accessToken": "eyJhbGci...",
  "refreshToken": "base64url..."
}
```

**Errores**
| Status | Motivo |
|--------|--------|
| 401 | Credenciales incorrectas |

---

### POST /refresh
Genera un nuevo access token usando el refresh token. El refresh token usado queda revocado.

**Request**
```json
{
  "refreshToken": "base64url..."
}
```

**Response 200**
```json
{
  "accessToken": "eyJhbGci...",
  "refreshToken": "nuevo_base64url..."
}
```

**Errores**
| Status | Motivo |
|--------|--------|
| 400 | Refresh token inválido o expirado |

---

### POST /logout
Revoca el access token actual y todos los refresh tokens del usuario.

**Headers requeridos:** `Authorization: Bearer <access_token>`

**Response 204** — Sin cuerpo

---

### GET /validate
Valida un access token. Usado internamente por el gateway.

**Headers requeridos:** `Authorization: Bearer <access_token>`

**Response 200**
```json
{
  "valid": true,
  "userId": "uuid",
  "tenantId": "uuid",
  "role": "OWNER"
}
```

**Response 200 (inválido)**
```json
{
  "valid": false,
  "userId": null,
  "tenantId": null,
  "role": null
}
```

---

### POST /apikeys/create
Genera una nueva API Key. La clave solo se muestra en este response — no se puede recuperar después.

**Headers requeridos:** `Authorization: Bearer <access_token>`

**Query params**
| Param | Tipo | Default | Descripción |
|-------|------|---------|-------------|
| name | string | requerido | Nombre descriptivo |
| environment | string | `live` | `live` o `sandbox` |

**Response 200**
```json
{
  "id": "uuid",
  "name": "mi-key",
  "environment": "sandbox",
  "key": "sk_sandbox_base64url...",
  "createdAt": "2026-04-09T20:00:00Z"
}
```

---

### GET /apikeys/list
Lista las API Keys activas del tenant.

**Headers requeridos:** `Authorization: Bearer <access_token>`

**Response 200**
```json
[
  {
    "id": "uuid",
    "name": "mi-key",
    "environment": "sandbox",
    "key": null,
    "createdAt": "2026-04-09T20:00:00Z"
  }
]
```

---

### DELETE /apikeys/{id}
Revoca una API Key.

**Headers requeridos:** `Authorization: Bearer <access_token>`

**Response 204** — Sin cuerpo

**Errores**
| Status | Motivo |
|--------|--------|
| 400 | Key no encontrada o no pertenece al tenant |

---

## JWT Claims

El access token contiene los siguientes claims:

```json
{
  "sub": "userId (UUID)",
  "tenantId": "UUID",
  "email": "user@example.com",
  "role": "OWNER",
  "iat": 1234567890,
  "exp": 1234568790
}
```

**Expiración:** 15 minutos  
**Algoritmo:** HS256

---

## Headers internos propagados por el gateway

Una vez autenticado, el gateway agrega estos headers al request hacia los servicios internos:

| Header | Valor |
|--------|-------|
| `X-User-Id` | UUID del usuario |
| `X-Tenant-Id` | UUID del tenant |
| `X-User-Role` | Rol del usuario |
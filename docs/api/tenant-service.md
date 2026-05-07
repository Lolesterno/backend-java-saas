# Tenant Service API

**Base URL (directo):** `http://localhost:8002`  
**Base URL (gateway):** `http://localhost:8080/api/v1/tenants`  
**Puerto:** `8002`  
**Schema DB:** `tenant`

---

## Autenticación

Todos los endpoints requieren:
```
Authorization: Bearer <access_token>
```

---

## Endpoints

### POST /tenants
Crea un nuevo tenant. También crea el branding por defecto y registra al owner como primer miembro.

**Request**
```json
{
  "name": "Mi Empresa",
  "slug": "mi-empresa",
  "ownerId": "uuid-del-usuario"
}
```

**Validaciones**
- `slug`: solo letras minúsculas, números y guiones. Entre 3 y 50 caracteres.
- `slug` debe ser único en la plataforma.

**Response 200**
```json
{
  "id": "uuid",
  "name": "Mi Empresa",
  "slug": "mi-empresa",
  "plan": "free",
  "active": true,
  "ownerId": "uuid",
  "createdAt": "2026-04-10T12:00:00Z"
}
```

---

### GET /tenants/{id}
Retorna la información de un tenant.

**Response 200**
```json
{
  "id": "uuid",
  "name": "Mi Empresa",
  "slug": "mi-empresa",
  "plan": "free",
  "active": true,
  "ownerId": "uuid",
  "createdAt": "2026-04-10T12:00:00Z"
}
```

---

### PUT /tenants/{id}
Actualiza el nombre del tenant.

**Request**
```json
{
  "name": "Mi Empresa Actualizada",
  "slug": "mi-empresa",
  "ownerId": "uuid"
}
```

---

### GET /tenants/{id}/branding
Retorna la configuración de marca blanca del tenant.

**Response 200**
```json
{
  "tenantId": "uuid",
  "displayName": "Mi Empresa",
  "logoUrl": null,
  "primaryColor": "#6366f1",
  "secondaryColor": "#8b5cf6",
  "faviconUrl": null,
  "customDomain": null
}
```

---

### PUT /tenants/{id}/branding
Actualiza la configuración de marca blanca. Solo los campos enviados se actualizan.

**Request**
```json
{
  "displayName": "Mi Empresa SAS",
  "primaryColor": "#ff6b35",
  "secondaryColor": "#004e89",
  "logoUrl": "https://cdn.example.com/logo.png",
  "faviconUrl": "https://cdn.example.com/favicon.ico",
  "customDomain": "app.miempresa.com"
}
```

---

### GET /tenants/{id}/members
Lista los miembros activos del tenant.

**Response 200**
```json
[
  {
    "id": "uuid",
    "userId": "uuid",
    "role": "OWNER",
    "invitedAt": "2026-04-10T12:00:00Z",
    "joinedAt": "2026-04-10T12:00:00Z"
  }
]
```

---

### POST /tenants/{id}/members
Agrega un miembro al tenant.

**Request**
```json
{
  "userId": "uuid-del-usuario",
  "role": "MEMBER"
}
```

**Roles disponibles:** `OWNER`, `ADMIN`, `MEMBER`

---

### DELETE /tenants/{id}/members/{userId}
Desactiva un miembro del tenant (soft delete).

**Response 204** — Sin cuerpo

---

## Planes

| Plan | Descripción |
|------|-------------|
| `free` | Plan por defecto al crear el tenant |
| `pro` | Funcionalidades avanzadas (billing service) |
| `enterprise` | Plan empresarial (billing service) |

---

## Redis Streams

### Eventos consumidos

| Stream | Evento | Acción |
|--------|--------|--------|
| `stream:user:registered` | `USER_REGISTERED` | Crea tenant automáticamente para el nuevo usuario |

### Estructura del evento `USER_REGISTERED`
```json
{
  "eventType": "USER_REGISTERED",
  "userId": "uuid",
  "email": "user@example.com"
}
```

### Consumer Group
- **Group:** `tenant-service-group`
- **Consumer:** `tenant-service-consumer-1`
- **Estrategia:** at-least-once con acknowledgment por mensaje

---

## Schema de base de datos

**Schema PostgreSQL:** `tenant`

### Tablas

**`tenant.tenants`**
| Columna | Tipo | Descripción |
|---------|------|-------------|
| id | UUID | PK |
| name | VARCHAR(255) | Nombre del tenant |
| slug | VARCHAR(100) | Identificador único URL-friendly |
| plan | VARCHAR(50) | Plan activo (`free`, `pro`, `enterprise`) |
| active | BOOLEAN | Estado del tenant |
| owner_id | UUID | Referencia al usuario owner |
| created_at | TIMESTAMPTZ | Fecha de creación |
| updated_at | TIMESTAMPTZ | Última actualización |

**`tenant.tenant_branding`**
| Columna | Tipo | Descripción |
|---------|------|-------------|
| tenant_id | UUID | FK → tenants.id |
| display_name | VARCHAR(255) | Nombre visible en el dashboard |
| logo_url | VARCHAR(500) | URL del logo |
| primary_color | VARCHAR(7) | Color primario hex (default `#6366f1`) |
| secondary_color | VARCHAR(7) | Color secundario hex (default `#8b5cf6`) |
| favicon_url | VARCHAR(500) | URL del favicon |
| custom_domain | VARCHAR(255) | Dominio personalizado |

**`tenant.tenant_members`**
| Columna | Tipo | Descripción |
|---------|------|-------------|
| tenant_id | UUID | FK → tenants.id |
| user_id | UUID | Referencia al usuario |
| role | VARCHAR(50) | Rol en el tenant |
| active | BOOLEAN | Estado del miembro |
| invited_at | TIMESTAMPTZ | Fecha de invitación |
| joined_at | TIMESTAMPTZ | Fecha de aceptación |
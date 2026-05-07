# Architecture Decision Records

## ADR-001: Redis Streams en lugar de Kafka
**Estado:** Activo  
**Fecha:** Abril 2026

**Decisión:** Usar Redis Streams para eventos asincrónicos durante la fase de desarrollo.

**Razón:** Redis ya es parte del stack (rate limiting, blacklist de tokens). Kafka agrega complejidad operacional innecesaria en etapa temprana.

**Plan de migración:** Cuando el volumen supere ~50k eventos/min, migrar a Kafka cambiando solo el adapter en cada productor/consumidor.

---

## ADR-002: Schema-per-tenant en PostgreSQL
**Estado:** Activo  
**Fecha:** Abril 2026

**Decisión:** Cada tenant tiene su propio schema en la misma instancia de PostgreSQL.

**Razón:** Aislamiento real de datos sin overhead de múltiples instancias. Facilita backup/restore por cliente.

**Consideración:** Row-level security como segunda capa de protección.

---

## ADR-003: JWT + API Keys como mecanismos de autenticación
**Estado:** Activo  
**Fecha:** Abril 2026

**Decisión:** JWT para sesiones de dashboard, API Keys para integraciones programáticas.

**Prefijos de API Keys:**
- `sk_live_` — producción
- `sk_sandbox_` — ambiente de pruebas gratuito

**Seguridad:** Las API Keys se almacenan hasheadas con SHA-256. La clave en texto plano solo se muestra al momento de creación.

---

## ADR-004: Validación de tokens centralizada en auth-service
**Estado:** Activo  
**Fecha:** Abril 2026

**Decisión:** El gateway no valida JWT localmente — delega al auth-service via HTTP.

**Razón:** Permite revocar tokens inmediatamente (blacklist en Redis) sin esperar expiración. Un JWT válido criptográficamente pero revocado es rechazado.

**Trade-off:** Latencia adicional por llamada HTTP en cada request. Mitigado con caché en el futuro.
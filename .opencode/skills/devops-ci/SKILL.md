---
name: DevOps y CI
description: Mantiene gates CI reproducibles para Maven, PostgreSQL 16 y Angular sin secretos
---

## Pipeline mínimo

- Checkout y Java 21 con caché Maven.
- PostgreSQL 16 saludable, base `postgres` y variables de test no productivas.
- `.\mvnw.cmd -B verify` o equivalente Linux del wrapper.
- Verificación de que la generación no deja diff.
- Node compatible, `npm ci`, tests Angular sin watch y build.
- Permisos GitHub mínimos y cancelación de ejecuciones obsoletas.

## Revisión

1. Alinea CI con comandos documentados y lockfiles.
2. Confirma que failsafe ejecuta IT y no los omite por falta de PostgreSQL.
3. Mantén V1/V2/V3 inmutables y no regenere el Maven Wrapper.
4. Usa secrets/contextos para valores sensibles; nunca valores reales en YAML.
5. No hagas despliegues, releases, commits o push.

El pipeline valida el trabajo aprobado; no implementa funcionalidad ni Fase C.

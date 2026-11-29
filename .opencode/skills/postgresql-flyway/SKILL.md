---
name: PostgreSQL y Flyway
description: Evoluciona el esquema PostgreSQL 16 y valida migraciones e invariantes concurrentes
---

## Reglas inmutables

- No modifiques V1, V2 ni V3: Flyway ya registró sus checksums.
- Crea la siguiente migración `V<n>__descripcion_espanola.sql`.
- RN-01 depende de `rh_sin_solape`, GiST, `btree_gist` y rangos `[)`.
- No reemplaces restricciones atómicas por comprobaciones read-then-write.

## Flujo

1. Lee el handoff arquitectónico y las migraciones existentes completas.
2. Diseña DDL compatible con una base nueva y una base ya migrada.
3. Evalúa locks, nulabilidad, backfill, unicidad, índices y rollback operativo.
4. Añade IT que cree su esquema aislado y compruebe SQLState y concurrencia.
5. Ejecuta `pms-backend verify` con `PMS_TEST_DB_URL` apuntando a la base
   `postgres`, nunca a `pms`.
6. Comprueba en el log que failsafe ejecutó los IT con `Skipped: 0`.

## Seguridad

No implementes Fase C salvo un bloque identificado y aprobado explícitamente
por Build. No escribas credenciales ni puertos locales en código. V1 necesita permiso para
`CREATE EXTENSION IF NOT EXISTS btree_gist`; documenta la precondición sin
elevar privilegios desde el agente.

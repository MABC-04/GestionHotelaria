---
name: Testing y QA
description: Diseña y ejecuta pruebas reproducibles de modelo, backend, PostgreSQL y Angular
---

## Estrategia

Prioriza riesgos: invariantes MDD, RN-01 concurrente, transacciones, seguridad,
contratos HTTP y flujos de usuario. Cada defecto debe incluir reproducción,
resultado esperado/real, severidad y evidencia.

## Gates

1. Modelo: `.\mvnw.cmd -B -pl pms-model test`.
2. Reactor: `.\mvnw.cmd -B verify`.
3. Backend/IT: `.\mvnw.cmd -B -pl pms-backend verify`.
4. Frontend: desde `pms-frontend`, `npm.cmd test -- --watch=false`.
5. Build UI: `npm.cmd run build`.

Lee el log, no solo `$LASTEXITCODE`: PowerShell puede devolver código anómalo
por stderr aun con `BUILD SUCCESS`.

## Evidencia obligatoria

- Failsafe debe mostrar IT ejecutados y `Skipped: 0`; PostgreSQL ausente puede
  desactivarlos silenciosamente.
- RN-01: 100 contendientes, exactamente 1 confirmación y 99 `23P01`.
- El fixture de modelo conserva exactamente sus violaciones deliberadas salvo
  cambio aprobado.
- No reduzcas aserciones ni cambies producción para maquillar un fallo.
- No implementes Fase C salvo un bloque identificado y aprobado explícitamente
  por Build.

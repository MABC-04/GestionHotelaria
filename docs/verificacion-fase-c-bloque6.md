# Verificación documental de Fase C — Bloque 6 (C-21/C-22)

- **Cierre:** 2026-11-29
- **Estado:** C-21/C-22 y Bloque 6 terminados; **Fase C no terminada**
- **Siguiente gate:** Bloque 7 (C-23/C-24)

Este cierre documenta evidencia ya aprobada y regenera la trazabilidad. No
ejecuta suites completas ni presenta resultados históricos como una corrida
nueva.

> **Instantánea histórica:** los conteos V1–V6 y 53 invariantes pertenecen al
> cierre C-21/C-22 del 2026-11-29. El estado vigente posterior es Flyway V1–V9,
> 56 invariantes y Sprint 4 aceptado; véase `aceptacion-sprint4.md`.

## Alcance consolidado

- Confirmación explícita y concurrente; expiración RN-06 y cancelación RN-05.
- Check-in y estancias con excepciones autorizadas.
- Folios, cargos y pagos simulados con idempotencia por contenido.
- Check-out, saldo pendiente y comprobante interno sin validez fiscal.
- Housekeeping y actualización de recepción de HU-15.
- 53 invariantes, 19 permisos y Flyway V1–V6.

ADR-004 permanece aceptado y sin modificaciones. No apareció una decisión
arquitectónica nueva: la retención TTL y DEC-04 siguen siendo una excepción
temporal declarada.

## API operativa de C-08–C-13

| Método y ruta | Contrato resumido | Evidencia |
|---|---|---|
| `POST /api/reservas/{id}/check-in` | crea estancia y folio; valida RN-02/RN-07 y excepciones | `ReservaController`; `OperacionHotelIT` |
| `GET /api/estancias` | lista estancias autorizadas | `EstanciaController`; `OperacionHotelIT#consultasDeEstanciaYFolio` |
| `GET /api/estancias/{id}` | devuelve detalle de estancia | mismos artefactos |
| `GET /api/estancias/{id}/folio` | devuelve folio asociado | mismos artefactos |
| `POST /api/folios/{id}/cargos` | crea cargo o devuelve éxito idempotente | `FolioController`; `OperacionHotelIT#movimientosIdempotentesYAtomicos` |
| `POST /api/folios/{id}/pagos` | crea pago simulado o devuelve éxito idempotente | mismos artefactos |
| `POST /api/estancias/{id}/check-out` | finaliza o deja saldo pendiente; habitación `SUCIA` | `EstanciaController`; `OperacionHotelIT#checkOutNormalSaldoPendienteYTardio` |
| `GET /api/folios/{id}/comprobante` | comprobante interno no fiscal | `FolioController`; `OperacionHotelIT` |
| `GET /api/limpieza` | lista tareas de housekeeping | `LimpiezaController`; `OperacionHotelIT#housekeepingCadenaBitacoraYConcurrencia` |
| `PATCH /api/habitaciones/{id}/estado-limpieza` | cambia estado con permiso y concurrencia | mismos artefactos |

Un `operacionId` repetido con el mismo payload devuelve el movimiento previo;
con payload diferente produce conflicto. PostgreSQL serializa las carreras de
inventario y folio; el backend traduce las restricciones a errores de dominio.

## UI y aceptación

Rutas vigentes en `app.routes.ts`: `/`, `/disponibilidad`, `/login`,
`/reservas`, `/reservas/nueva`, `/reservas/:id`, `/estancias`,
`/estancias/:id`, `/limpieza` y `/salud`.

Evidencia histórica aprobada:

| Capa | Resultado registrado |
|---|---:|
| Modelo | 21/21 |
| Backend unitario | 17/17 |
| Integración PostgreSQL | 50/50, `skipped=0` |
| Angular | 34/34 |
| Spec afectado de estancia | 4/4 |
| Playwright Chromium | 1/1 |

Los builds previos terminaron correctamente. HU-15 observó el estado
`INSPECCIONADA` sin recarga manual en menos de 5 s; el polling es de 3 s, no
solapa solicitudes y se libera al destruir el componente.

## Entornos y arranque

| Perfil | PostgreSQL | Backend | Frontend |
|---|---|---:|---:|
| defaults del proyecto | `localhost:5432/pms` | 8080 | 4200 |
| local validado | PostgreSQL 16.16, `localhost:5434/pms` | 8080 | 4200 |
| aislado E2E | PostgreSQL 16, `127.0.0.1:55432` | 18080 | 14200 |

PostgreSQL 17 en `5432` pertenece a otros proyectos. El cierre local observó
JDK 23 compilando con target 21; CI usa Temurin 21.

```powershell
$env:JAVA_HOME = '<ruta-a-jdk-21-o-superior>'
$env:PMS_DB_URL = 'jdbc:postgresql://127.0.0.1:5434/pms'
$env:PMS_DB_USER = '<usuario>'
$env:PMS_DB_PASSWORD = '<secreto>'
$env:PMS_JWT_SECRETO = '<secreto-de-al-menos-32-caracteres>'
.\mvnw.cmd -pl pms-backend spring-boot:run

Set-Location pms-frontend
npm.cmd ci
npm.cmd start
```

Para Playwright, usa exclusivamente el clúster temporal `55432`, arranca el
backend con `PMS_PORT=18080` y las variables de base apuntando a ese clúster;
`playwright.config.ts` levanta Angular en `14200`.

```powershell
$env:PMS_E2E_USUARIO = '<usuario-temporal>'
$env:PMS_E2E_CLAVE = '<secreto-solo-en-la-sesion>'
Set-Location pms-frontend
npm.cmd run e2e -- --project=chromium
```

No se versionan credenciales ni rutas locales.

## C-22: trazabilidad generada

```powershell
.\mvnw.cmd -pl pms-generator -am process-classes
```

La salida debe conservar 53 invariantes, referencias actuales y las listas
explícitas de cobertura/brechas. Una segunda generación debe producir los mismos
bytes; `pms-docs/trazabilidad.md` nunca se edita a mano.

Arquitectura y Build actualizaron la fuente con estado de Bloque 6/Fase C
abierta y evidencia C-01–C-20. Los mapas referencian pruebas reales de
`ReservaIT` y `OperacionHotelIT` para RN-05/RN-06, confirmación, expiración,
operación, folio, housekeeping, idempotencia y concurrencia.

La generación se ejecutó dos veces con JDK 23; ambas terminaron en
`BUILD SUCCESS` y produjeron el mismo SHA-256:
`93623B41D9F8102D8F1007E0F8BDABA25AF7767E5AFF4C5F7D632F01E5066E03`.
Se conservaron 53 invariantes y 19 permisos.

## Brechas abiertas

- C-23/C-24 y gate definitivo del Bloque 7.
- Retenciones con TTL y resolución de DEC-04/ADR-004.
- Facturación fiscal; el comprobante actual es interno y los pagos simulados.
- Integraciones externas (OTA/pasarela), bloqueos, grupos/cupos y fases
  posteriores.
- No hay evidencia registrada de ejecución remota de GitHub Actions para este
  cierre.

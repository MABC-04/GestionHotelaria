# Aceptación de Sprint 4

- **Cierre:** 2026-11-30
- **Estado:** aceptado
- **Must:** HU-09, HU-26, HU-27 y HU-30 cumplidas
- **Hito:** M2 aprobado por el flujo operativo combinado de S3 + S4
- **Fase C:** completada el 2026-11-30; C-23/C-24 y el gate del Bloque 7 cerrados
  con corrida nueva (ver `docs/verificacion-fase-c-bloque7.md`)

Este documento consolida únicamente evidencia aprobada por QA. Los conteos de
S4.1, S4.2 y S4.3 corresponden a ejecuciones focalizadas distintas; no se suman
para presentar escenarios repetidos como casos únicos.

## Resultado funcional

| HU | Resultado aceptado | Evidencia |
|---|---|---|
| HU-09 | Perfil con historial de estancias reales finalizadas, excluyendo la reserva consultada; edición de notas y preferencias con auditoría redactada | `HuespedIT`; `sprint4.spec.ts` |
| HU-26 | Usuarios, roles y catálogo de 19 permisos; anti-escalación; protección del último administrador y de las identidades `SISTEMA` | `AdministracionUsuariosIT`; pruebas focalizadas S4.1; `sprint4.spec.ts` |
| HU-27 | Bitácora inmutable, paginada, filtrable por actor/acción y otros campos, con orden estable y redacción | `AdministracionIT#consultaBitacoraPaginadaRedactada`, `#bitacoraInmutable`; `sprint4.spec.ts` |
| HU-30 | Ocupación, ADR y RevPAR por habitaciones-noche; real/proyectado; descuento aplicado; impuestos y cargos excluidos; cancelación por fecha; canales y tendencias | `ReportesIT`; `sprint4.spec.ts` |

HU-30 no reconstruye el estado histórico de fuera de servicio: aplica el estado
actual y lo comunica en la UI. Esta limitación no bloqueó la aceptación.

## Evidencia por corte

| Corte | Evidencia aprobada |
|---|---|
| S4.1 | backend 25/25; Angular 25/25; PostgreSQL 11 escenarios distintos, 0 omitidos |
| S4.2 | backend 6/6; PostgreSQL 10/10, `skipped=0`; modelo 5/5; Angular 19/19; build 377.28 kB; Flyway V1–V9 |
| S4.3 | Playwright Chromium `sprint4.spec.ts` 4/4; regresión independiente `flujo-hotel.spec.ts` 1/1 |

La regresión `flujo-hotel` confirma que el flujo hotelero previo sigue
operativo, pero no se suma a los cuatro escenarios S4 como si fueran cinco
escenarios únicos.

## Seguridad de sesión

El JWT contiene identidad, no una copia autoritativa de permisos. En cada
petición, `JwtAuthenticationFilter` y `UsuarioDetailsService` recargan desde
PostgreSQL el usuario activo y sus 19 permisos vigentes.

S4.3 inició una sesión de recepción, retiró `REPORTE_VER` y reutilizó el token
emitido antes de la revocación:

1. la petición posterior a reportes fue denegada inmediatamente;
2. en la ejecución aprobada se observó HTTP 401;
3. `GET /api/auth/sesion` devolvió la sesión sin `REPORTE_VER`.

El contrato E2E admite denegación 401 o 403. El 401 observado es una diferencia
semántica menor, no un bloqueo funcional.

## Trazabilidad de reglas

| RN | Artefacto normativo | Garantía ejecutable | Endpoint/UI | Prueba |
|---|---|---|---|---|
| RN-12 | `reservas.ocl` / `CatalogoInvariantes` | bitácora append-only, paginación, filtros y redacción | `/api/bitacora`, `/bitacora` | `AdministracionIT`; E2E HU-27 |
| RN-15 | `reservas.ecore`, `reservas.ocl` / `CatalogoInvariantes` | consentimiento y V9 para preferencias | perfil de reserva | `HuespedIT`; E2E HU-09 |
| RN-09 | reglas de descuento de reserva | reportes usan alojamiento con descuento aplicado | `/api/reportes/indicadores`, `/reportes` | `ReportesIT`; E2E HU-30 |
| Permisos | enum `Permiso` (19 valores) | autorización y recarga PostgreSQL por petición | roles, usuarios y `/api/auth/sesion` | `AdministracionUsuariosIT`; E2E HU-26 |

## Brechas que permanecen abiertas

- Ninguna brecha de Fase C: C-23/C-24 y el Bloque 7 quedaron cerrados el
  2026-11-30.
- HU-07: movimiento drag-and-drop.
- HU-18: precios diferenciados por fecha.
- HU-10, HU-22 y HU-25.
- Facturación fiscal e historial de fuera de servicio.

Sprint 5 puede comenzar después de este cierre de S4/M2, pero requiere
autorización separada; no está iniciado y este documento no lo planifica.

## Trazabilidad generada

`pms-docs/trazabilidad.md` conserva 56 invariantes y se genera desde
`GeneradorTrazabilidad.java`. Su cabecera registra Sprint 4 aceptado, Flyway
V1–V9 y evidencia para HU-09, HU-26, HU-27 y HU-30. Dos generaciones
consecutivas producen el mismo SHA-256.

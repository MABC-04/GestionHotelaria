# Verificación de Fase C — Bloque 7 (C-23/C-24)

- **Cierre:** 2026-11-30
- **Estado:** C-23/C-24 terminados; **Fase C completa**
- **Entorno:** PostgreSQL 16.16 aislado en `127.0.0.1:55432`, backend `18080`,
  frontend `14200` (Playwright), JDK 23 con `--release 21`.

Esta verificación es una corrida nueva. No reutiliza las cifras históricas de
C-21/C-22 ni de los bloques anteriores.

## Gate ejecutado

| Capa | Resultado |
|---|---:|
| Modelo (`mvnw -pl pms-model test`) | 35/35, 0 omitidos |
| Backend unitario (`mvnw -pl pms-backend test`) | 76/76, 0 omitidos |
| Integración PostgreSQL (`mvnw verify`) | 101/101, `Skipped: 0` |
| Reactor completo | `BUILD SUCCESS` |
| Angular (`npm test -- --watch=false`) | 97/97 |
| Build Angular | 466.14 kB iniciales (umbral 500 kB) |
| Playwright Chromium (`sprint4.spec.ts`) | 4/4 |
| Playwright Chromium (`flujo-hotel.spec.ts`) | 1/1 (regresión independiente) |

Flyway aplicó V1–V11 desde cero en el clúster aislado. La matriz generada
permanece en 67 invariantes y la regeneración con
`mvnw -pl pms-generator -am process-classes` no produjo cambios: el generador
sigue siendo determinista.

## C-23 — validación del ciclo operativo

El escenario `flujo-hotel.spec.ts` ejecutó sobre servicios reales: reserva →
confirmación → check-in → estancia con folio abierto → cargo → pago → saldo 0 →
check-out → habitación `SUCIA` → tarea de limpieza vista en recepción sin
recarga manual → `INSPECCIONADA`. El estado final observado en base fue
`reserva FINALIZADA`, `habitación 202 INSPECCIONADA` y folio cerrado. RN-01 sigue
cubierta por `SinSolapamientoIT` con 100 contendientes dentro de los 101 IT.

## Correcciones necesarias para el gate

- **Regresión `Clock`:** diez clases `@WebMvcTest` fallaban con
  `NoSuchBeanDefinitionException: java.time.Clock` porque `LimiteAbusoPublicoFilter`
  se incluía en el corte y `RelojConfig` no. Se importó `RelojConfig` en esos
  cortes; el backend unitario pasó de 76 con 28 errores a 76/76.
- **Aislamiento de `AdministracionUsuariosIT`:** la carrera del último
  administrador podía desactivar al gerente `seed`, usado después como actor por
  otros tests. Se añadió `@BeforeEach` que restaura ese actor; los 101 IT quedaron
  sin fallos ni omitidos.
- **E2E:** se cargó `pms-frontend/e2e/fixtures/sprint4.sql` en la base aislada
  (el fixture S4 no está en V1–V11) y se instaló Chromium 1255 para la versión de
  Playwright del lockfile. El flujo hotelero pasó a aportar el motivo de salida
  tardía exigido por el backend cuando el check-out ocurre después de las 12:00.

## C-24 — cierre documental

Este documento, `memoria.md`, `AGENTS.md`, `README.md`, `CHANGELOG.md` y
`docs/aceptacion-sprint4.md` reflejan la Fase C completada. Sprint 5 permanece
parcial y fuera de este cierre: Stripe/webhook, SMTP/Mailpit y Playwright S5
siguen sin ejecución aprobada.

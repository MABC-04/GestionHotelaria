# Changelog

Todas las fechas están en ISO 8601. El proyecto sigue un versionado
`MAJOR.MINOR.PATCH` con hitos por entrega.

## [Sin publicar] — 2026-11-30 — Fase C completada (Bloque 7)

### Corregido

- Diez clases `@WebMvcTest` fallaban por falta del bean `Clock` al incluir
  `LimiteAbusoPublicoFilter` sin `RelojConfig`; se importó la configuración en
  los cortes y el backend unitario quedó en 76/76.
- `AdministracionUsuariosIT` restaura al gerente `seed` antes de cada caso para
  que la carrera del último administrador no afecte a los tests posteriores.

### Verificado

- Gate nuevo del Bloque 7 sobre PostgreSQL 16.16 aislado en `55432`: modelo
  35/35, backend 76/76, IT 101/101 con `Skipped: 0`, Angular 97/97, build
  466.14 kB, Playwright `sprint4.spec.ts` 4/4 y `flujo-hotel.spec.ts` 1/1.
- C-23 validó el ciclo operativo completo; C-24 cerró documentación y registró
  la evidencia en `docs/verificacion-fase-c-bloque7.md`. La matriz sigue en 67
  invariantes. Sprint 5 continúa parcial y fuera de este cierre.

## [Sin publicar] — 2026-11-30 — Sprint 5 parcial sobre V1–V11

### Añadido

- HU-02/HU-19: API y UI públicas de disponibilidad, retención, reserva y
  Checkout Stripe exclusivamente TEST, con restricciones recalculadas en servidor.
- HU-23/HU-24: pre-registro, bandeja operativa, outbox SMTP y recordatorios.
- CU-19/RN-08: no-show manual/automático, idempotente y sin nuevo cargo automático.
- V10 persiste pagos, eventos, credenciales públicas, pre-registro, outbox y
  no-show; V11 añade el consentimiento opcional de comunicaciones.
- Contratos REST y receta portable para Stripe CLI/Mailpit sin secretos.

### Verificado

- S5.1 y S5.2: evidencia aprobada registrada en `memoria.md`; modelo, backend y
  PostgreSQL focalizados sin omitidos.
- S5.3 y S5.4.1: pruebas focalizadas y builds aprobados según el handoff de QA.
- S5.4.2: modelo/MDD 16/16 y backend IT 20/20 sin omitidos, incluida instalación
  V1–V11, actualización V9→V11, requisitos S5 y RN-01 con 100 contendientes.
- S5.4.3 contrastó documentalmente Ecore/OCL/catálogo Java y V1–V11; la matriz
  se regeneró con su herramienta.

### No aceptado / pendiente externo

- Stripe TEST real, webhook mediante Stripe CLI, SMTP/Mailpit y Playwright S5 no
  se ejecutaron ni se aprueban en este cierre.
- Sprint 5 permanece **parcial**; este cierre documental no sustituye su
  aceptación integral. Fase C también sigue abierta por C-23/C-24.

## [Sin publicar] — 2026-11-30 — Sprint 4 aceptado sobre V1–V9

### Añadido

- HU-09: perfil con historial derivado de estancias reales finalizadas,
  actualización de notas y preferencias y auditoría redactada.
- HU-26: ciclo de usuarios y roles sobre 19 permisos, BCrypt, anti-escalación,
  protección de `SISTEMA` y del último administrador.
- HU-27: bitácora inmutable con filtros por entidad, fechas, actor y acción,
  paginación, orden estable y redacción.
- HU-30: ocupación, ADR y RevPAR por habitaciones-noche, separación
  real/proyectada, ingreso de alojamiento neto de descuento y sin
  impuestos/cargos, cancelación por fecha, canales y tendencias.
- V9 añade `huesped.preferencias`; Flyway vigente queda en V1–V9.

### Seguridad

- El JWT transporta solo identidad; usuario y permisos se recargan de
  PostgreSQL en cada petición.
- La aceptación E2E revocó `REPORTE_VER` a una sesión anterior y negó el acceso
  inmediatamente. Se observó HTTP 401 —diferencia semántica menor no
  bloqueante— y `/api/auth/sesion` reflejó el permiso retirado.

### Verificado

- S4.1: backend 25/25, Angular 25/25 y 11 escenarios PostgreSQL distintos con
  0 omitidos.
- S4.2: backend 6/6, PostgreSQL 10/10 (`skipped=0`), modelo 5/5, Angular 19/19
  y build de producción 377.28 kB.
- S4.3: Playwright Chromium 4/4 para Sprint 4; regresión independiente
  `flujo-hotel` 1/1. No se suman como cinco escenarios únicos.
- HU-09, HU-26, HU-27 y HU-30 Must aceptadas. M2 aprobado por el flujo
  operativo S3 + S4.

### Limitaciones y pendiente

- El histórico de fuera de servicio no se puede reconstruir: HU-30 usa el
  estado actual.
- Fase C sigue abierta por C-23/C-24 y el gate definitivo del Bloque 7.
- Pendientes HU-07 drag-and-drop, HU-18 precios diferenciados por fecha,
  HU-10/HU-22/HU-25, facturación fiscal e historial OOS.
- Sprint 5 puede comenzar al haber cerrado S4/M2, pero requiere autorización
  separada; no está iniciado ni se planifica en este cambio.

## [0.2.0] — 2026-11-29 — Sprint 4 integrado sobre V1–V8

Tras alinear `master` con `origin/master` se portaron los módulos del Sprint 4
de la rama local, preservada como `s4-local-backup`.

### Añadido

- `HuespedService`/`Controller` con `GET /api/reservas/{id}/perfil` (notas,
  consentimiento RN-15 e historial).
- `RolService`, `BitacoraService`, `PermisosController` y sus DTOs: roles,
  usuarios, catálogo de 19 permisos, cambio de permisos con
  `USUARIO_ADMINISTRAR` y consulta de bitácora filtrable.
- `ReporteService`/`Controller` con ocupación, ADR, RevPAR, cancelaciones y
  origen por canal (`GET /api/reportes/indicadores`).
- Pantallas `/reportes`, `/bitacora` y `/roles`, y paneles de perfil y bitácora
  en la ficha de reserva.

### Cambiado

- No se añadió migración: la V4 local se descartó para no colisionar con V4/V5
  del remoto (`V5__estancia_folio_cobros.sql` ya persiste estancia y folio).
- `Permisos.VALIDOS` pasó a 19 para coincidir con V6.
- El generador declara cinco pruebas más (RN-12/RN-15); la matriz queda en
  30/56 invariantes con prueba y su estado indica «D1/S4 parcial».

### Verificado

- `mvnw clean verify`: modelo 27/27, backend 48/48 e IT 80/80 (`skipped=0`)
  sobre PostgreSQL 16.16, con Flyway V1–V8.
- `npm test`: 63/63; build de producción 356.35 kB.

### Pendiente

- Fase C sigue abierta hasta C-23/C-24 y el gate del Bloque 7.

## [Sin publicar] — 2026-11-29 — Fase C, avance C-00–C-22

### Añadido

- Ocho invariantes para estancia, folio, cargos y pagos; catálogo total de 53.
- Migración V5 con `estancia`, `folio`, `cargo` y `pago`, coherencia diferida,
  saldo serializado, movimientos append-only y auditoría de pagos.
- Migración V6 con 19 permisos y rol LIMPIEZA, sin usuarios ni credenciales.
- Pruebas `FaseCModeloTest`, `EstanciaFolioIT` y `ActualizacionV4V6IT`.
- Confirmación explícita; expiración RN-06 y cancelación RN-05; check-in,
  estancias, folios, cargos/pagos simulados, check-out, comprobante interno no
  fiscal y housekeeping.
- Diez endpoints operativos de C-08–C-13 con idempotencia semántica, control de
  concurrencia, autorización de excepciones y traducción de conflictos.
- Rutas Angular de estancias y limpieza, polling de HU-15 cada 3 s y aceptación
  Playwright en Chromium.
- Documentación consolidada C-21 y matriz de trazabilidad cerrada en C-22 con
  estado de Bloque 6/Fase C abierta y evidencia real de C-01–C-20.

### Verificado

- Evidencia histórica consolidada: modelo 21/21, backend unitario 17/17 e
  integración 50/50 sin omitidos contra PostgreSQL 16.16; reactor completo en
  `BUILD SUCCESS`.
- Instalación limpia V1–V6 y actualización V4→V6 con dato sentinela conservado.
- Trazabilidad regenerada automáticamente con 53 invariantes.
- Angular 34/34, spec de estancia 4/4, build de producción correcto y E2E 1/1;
  HU-15 observó housekeeping sin recarga en menos de 5 s.

### Corregido

- Interbloqueo `40P01` en pagos concurrentes: los triggers de saldo bloquean el
  folio antes del `INSERT`; la carrera termina con un pago y un rechazo `23514`.
- `SUCIA` queda como postcondición del check-out, no como invariante histórica.

### Pendiente

- Bloque 7 (C-23/C-24) y gate definitivo; Fase C todavía no está completa.
- Retenciones con TTL y resolución de DEC-04/ADR-004.
- Facturación fiscal e integraciones externas; los pagos actuales son simulados
  y el comprobante es exclusivamente interno.
- Bloqueos, grupos/cupos y fases siguientes. No hay evidencia registrada de una
  ejecución remota de GitHub Actions para este cierre.

## [0.1.0] — 2026-11-17 — Entrega 1 (Sprints 0-2)

Primera entrega ejecutable del núcleo de reservas.

### Añadido

**Modelo (`pms-model`)**

- `reservas.ecore` con 24 clases, 12 enumeraciones y 5 tipos de dato
  (`UUID`, `Decimal`, `EDate`, `EDateTime`, `Hora`).
- `reservas.ocl` con 45 invariantes en Complete OCL, agrupadas por RN-01 a
  RN-15 y por el núcleo del §4.2.
- `CatalogoInvariantes`: implementación ejecutable de las 45 invariantes.
- `FactoryReservas`: (de)serialización de UUID, fechas, horas, decimales y
  literales de enum para EMF dinámico.
- Fixture de validación (`reservas-fixture.xmi`) con exactamente 2 violaciones
  esperadas: `sinSolapamientoEnHabitacion` y `descuentoAprobado`.

**Persistencia y backend (`pms-backend`)**

- Migración `V1__inventario.sql`: propiedad, cierre del día, roles, usuarios,
  bitácora append-only, inventario, tarifas, canales, huéspedes, reservas,
  garantías, retenciones y aprobación de descuentos.
- Restricción `rh_sin_solape` (`EXCLUDE USING gist`) que implementa RN-01 en la
  base de datos, con `btree_gist` y predicado parcial sobre `estado_activo`.
- Migración `V2__datos_iniciales.sql`: catálogo operativo de 2026 (sin
  reservas, para no interferir con las pruebas).
- Endpoint `GET /health` con sonda JDBC y contador de migraciones.
- `SinSolapamientoIT`: esquema aleatorio por ejecución, verificación de la
  restricción y prueba de concurrencia con 100 hilos.

**Generación y documentación**

- `pms-generator`: matriz de trazabilidad generada en `process-classes` a
  partir del OCL y del catálogo Java; falla el build si divergen.
- `pms-docs/trazabilidad.md`: 45 invariantes con su contexto, refuerzo en base
  de datos y prueba asociada, más las brechas declaradas.
- ADR-001 (modelo Ecore dinámico), ADR-002 (OCL normativo + validadores Java) y
  ADR-003 (PostgreSQL 16 y `rh_sin_solape`).
- README con puesta en marcha, criterios de done y alcance.

**Frontend (`pms-frontend`)**

- Aplicación Angular 22 (standalone, signals, Vitest).
- Pantalla de salud que consume `/health`, con estados operativo, degradado y
  sin conexión.
- Proxy de desarrollo hacia `http://localhost:8080`.
- 5 pruebas de componente y servicio.

**Build y CI**

- Maven Wrapper 3.9.9 (`mvnw`, `mvnw.cmd`).
- Jar ejecutable con `java -jar` (`target/*-ejecutable.jar`) además de
  `spring-boot:run`. El clasificador mantiene el jar fino como artefacto
  principal, que es el que las pruebas de integración escanean para encontrar
  `classpath:db/migration`.
- GitHub Actions: `mvn verify` contra PostgreSQL 16, comprobación de que la
  matriz está actualizada y build + tests de Angular.

### Verificado

- `.\mvnw.cmd verify` completo en verde sobre **PostgreSQL 16.16 real**:
  10 tests de modelo, 1 de backend y 5 de integración (sin omisiones).
- M1: 100 hilos, 1 reserva confirmada y 99 rechazos `23P01`.
- `GET /health` contra la base `pms` con las 2 migraciones aplicadas.
- `npm ci` + 5 tests de Angular + build de producción (234 kB).

### Limitaciones conocidas

- El motor OCL clásico de Maven Central (`3.3.0-v20130520-1222`) no soporta
  comparaciones ni `daysBetween` sobre `EDate`. El `.ocl` es la especificación
  normativa y la ejecución vive en Java, con tests que impiden la deriva
  (ADR-002).
- Las tablas de estancia, folio, cargo, pago, bloqueos y grupos se modelan pero
  no se persisten todavía (S3/S7).
- `SinSolapamientoIT` se omite sin PostgreSQL local; en CI es obligatorio.

### Pendiente (S3+)

- Estancia, folio, cargos y pagos.
- Bloqueos de habitación y grupos con cut-off.
- `DisponibilidadService`, `RetencionService` y `BitacoraAspect`.
- Tape chart arrastrable en el frontend.
- Integración con OTAs y pasarela de pago.

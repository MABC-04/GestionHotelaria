# Changelog

Todas las fechas están en ISO 8601. El proyecto sigue un versionado
`MAJOR.MINOR.PATCH` con hitos por entrega.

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

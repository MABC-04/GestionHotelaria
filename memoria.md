# Memoria del proyecto — estado actual

- **Fecha:** 2026-11-18
- **Rama:** `master` (4 commits; fases 0, A y B implementadas pendientes de commit)
- **Alcance:** entrega 1 (Sprints 0–2) + fases 0, A y B de aplicación del plan
  `pms-reservas-plan-build.md`
- **Hito M1:** *el sistema nunca vende dos veces la misma habitación* — garantizado
  por PostgreSQL y demostrado con 100 hilos.
- **Roadmap:** ver «Siguientes fases del desarrollo»; fases 0, A y B terminadas,
  sigue la Fase C (estancia, folio y cobros).

## En una frase

El núcleo está construido y **verificado contra PostgreSQL 16.16 real**: modelo
Ecore con 45 invariantes, esquema con `EXCLUDE` que impide el solapamiento,
prueba de concurrencia como gate de release, `/health` operativo y consola
Angular. Las fases 0, A y B han construido la capa de aplicación completa de
S1–S2: `JdbcClient` y DTOs `record`, `@RestControllerAdvice` (`23P01` → `409`),
inventario, tarifas, disponibilidad, tablero, autenticación JWT con permisos por
rol y CRUD de reservas con bitácora. El M1 ya se puede **ejercitar desde la UI**:
la segunda reserva sobre la misma habitación y fechas recibe un `409` visible.
El frontend fue rediseñado con un sistema visual claro premium.

## Qué está terminado y con qué evidencia

| Elemento | Estado | Evidencia |
|---|---|---|
| Metamodelo `reservas.ecore` (24 clases, 12 enums, 5 tipos) | ✅ | `MetamodeloTest` (4 tests) |
| Catálogo OCL (45 invariantes) + implementación Java | ✅ | `CatalogoOclTest` (3 tests, sin deriva) |
| Fixture `.xmi` con exactamente 2 violaciones | ✅ | `FixtureValidacionTest` (3 tests) |
| Esquema `V1` (inventario, reservas, garantías, retenciones, bitácora) | ✅ | aplicado en PG 16.16 |
| Seed `V2` (4 habitaciones, 2 tarifas, 730 precios, roles, huéspedes) | ✅ | `pms` con 730 filas de `precio_noche` |
| Migración `V3` (credenciales bcrypt para JWT) | ✅ | `gerente`/`gerente123`, `recepcion`/`recepcion123` |
| `rh_sin_solape` (`EXCLUDE USING gist` + `btree_gist`) | ✅ | `SinSolapamientoIT` 5/5, `SQLState 23P01` |
| M1 con 100 hilos → 1 confirmación, 99 rechazos | ✅ | `#concurrenciaCienHilos` |
| `GET /health` (sonda JDBC + nº de migraciones) | ✅ | `SaludControllerTest` + smoke real |
| Fase 0: `GET /api/propiedad` con `JdbcClient` y DTO `record` | ✅ | `PropiedadControllerTest` (2) + `PropiedadIT` (1, PG real) |
| Manejo global de errores (`23P01` → 409, validación → 400, 404, rango inválido → 400) | ✅ | `GlobalExceptionHandlerTest` (3 tests) |
| Fase A: `/api/habitaciones`, `/api/tarifas`, `/api/disponibilidad`, `/api/tablero` | ✅ | `DisponibilidadIT` (6, PG real) + 5 tests de contrato |
| RN-04: noche sin precio se declara, totales `null` | ✅ | `DisponibilidadIT#tipoSinPrecioDeclaraSinPrecio` |
| Frontend Fase A: tablero como portada y buscador de disponibilidad | ✅ | 8 tests Angular, build 282 kB |
| Fase B: JWT con permisos por rol y `POST /api/auth/login` | ✅ | `JwtServiceTest` + smoke real (15 permisos de gerente) |
| Fase B: `/api/reservas` (alta, lista, ficha, modificar, cancelar) | ✅ | `ReservaIT` 7/7 (PG real) + smoke: alta → `409` → cancelación |
| RN-09/RN-06/RN-11/RN-12: aprobación, sin garantía y bitácora | ✅ | `ReservaIT` (descuento, hora límite 18:00, bitácora) |
| Rediseño frontend claro premium + componentes `ui/` compartidos | ✅ | 12 tests Angular, build 303 kB |
| Matriz de trazabilidad generada (45 filas + brechas) | ✅ | `pms-generator` en `process-classes` |
| Consola Angular 22 (estados operativo/degradado/sin conexión) | ✅ | 5 tests, build 234 kB |
| CI (PostgreSQL 16 como servicio + diff de matriz + job Angular) | ✅ escrito | `.github/workflows/ci.yml` (aún no ejecutado en GitHub) |

Build de referencia: `.\mvnw.cmd clean verify` → `BUILD SUCCESS` con 10 tests de
modelo, 13 de backend y 19 de integración (0 omitidos) contra PostgreSQL 16.16.
Frontend: 12 tests y build de 303 kB.

## Entorno local en el que se verificó

- JDK 23 compilando con `--release 21`; Maven 3.9.9 vía wrapper del repo.
- Node 26 / npm 11.6.2; Angular 22 con Vitest (`@angular/build:unit-test`).
- **PostgreSQL 16.16 portable** (no hay Docker; `winget` pide UAC y quedó
  pendiente la instalación permanente):
  - binarios: `%TEMP%\opencode\pg16\pgsql\bin`
  - datos: `%TEMP%\opencode\pg16\data` (auth `trust`, usuario `postgres`)
  - arrancar: `& "$env:TEMP\opencode\pg16\pgsql\bin\pg_ctl.exe" -D "$env:TEMP\opencode\pg16\data" -l "$env:TEMP\opencode\pg16\pg.log" start`
  - parar: `& "$env:TEMP\opencode\pg16\pgsql\bin\pg_ctl.exe" -D "$env:TEMP\opencode\pg16\data" stop`
- Los IT usan la base `postgres` con esquemas desechables `pms_it_<hex>`. La
  base `pms` que se daba por creada no existe en este directorio de datos; el
  smoke se hace con `PMS_DB_URL=jdbc:postgresql://localhost:5432/postgres`
  (Flyway aplica V1/V2/V3 en `public`).

## Cómo reproducir la verificación

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-23'      # o cualquier JDK 21+
$env:PMS_TEST_DB_URL='jdbc:postgresql://localhost:5432/postgres'
.\mvnw.cmd -B clean verify

cd pms-frontend
npm.cmd ci; npm.cmd test -- --watch=false; npm.cmd run build
```

Smoke de la API:

```powershell
$env:PMS_DB_URL='jdbc:postgresql://localhost:5432/postgres'
java -jar pms-backend\target\pms-backend-0.1.0-SNAPSHOT-ejecutable.jar
curl http://localhost:8080/health
# {"estado":"UP",...,"baseDatos":{"migraciones":3,"estado":"UP"}}
curl http://localhost:8080/api/propiedad
# {"nombre":"Hotel Andino","moneda":"USD","zonaHoraria":"America/Guayaquil",
#  "horaCheckIn":"15:00","horaCheckOut":"12:00","horaLimiteSinGarantia":"18:00",
#  "fechaOperativa":"2026-01-05"}
curl "http://localhost:8080/api/disponibilidad?desde=2026-11-20&hasta=2026-11-23"
# 4 habitaciones libres: dobles 348.00 USD (300 + 48 imp.), suites 522.00
curl "http://localhost:8080/api/tablero?fecha=2026-11-20"
# {"habitacionesTotales":4,"ocupadas":0,"libres":4,"porcentajeOcupacion":0.0,...}
curl -X POST http://localhost:8080/api/auth/login -H "Content-Type: application/json" `
  -d '{"nombreUsuario":"gerente","clave":"gerente123"}'
# token JWT con 15 permisos del rol GERENTE
curl -X POST http://localhost:8080/api/reservas -H "Authorization: Bearer <token>" `
  -H "Content-Type: application/json" `
  -d '{"habitacionId":"00000000-0000-0000-0000-000000000201","fechaEntrada":"2026-11-20","fechaSalida":"2026-11-23","titularId":"00000000-0000-0000-0000-000000000601","adultos":2,"ninos":0,"descuentoPorcentaje":0,"tipoGarantia":"TARJETA"}'
# 201: código de 8 caracteres y total 348.00; un segundo intento → 409
```

## Mapa de artefactos

| Módulo | Contenido |
|---|---|
| `pms-model` | `.ecore`, `.ocl` (especificación), `CatalogoInvariantes` (ejecución), `FactoryReservas`, `V`, fixture `.xmi` |
| `pms-generator` | `GeneradorTrazabilidad` → `pms-docs/trazabilidad.md`; falla si OCL y Java divergen |
| `pms-backend` | Spring Boot 3.5.3, Flyway `V1`/`V2`/`V3`; controladores de salud, propiedad, inventario, disponibilidad, tablero, reservas y auth; `JdbcClient`, `GlobalExceptionHandler`, JWT; 4 IT |
| `pms-frontend` | Angular 22 standalone rediseñado: `ui/` compartido, tablero, disponibilidad, salud, login y reservas (lista/alta/ficha); JWT con interceptor y guard; proxy `/health`, `/actuator`, `/api` → 8080 |
| `pms-docs` | matriz de trazabilidad generada |
| `docs/` | `verificacion-s0.md` y ADR-001/002/003 |

## Decisiones vigentes

- **ADR-001:** EMF dinámico en S0; sin clases Java generadas del metamodelo.
- **ADR-002:** el `.ocl` es normativo y la ejecución vive en Java (el motor OCL
  clásico de Maven Central no compara `EDate` ni tiene `daysBetween`).
- **ADR-003:** PostgreSQL 16 nativo y `rh_sin_solape` como mecanismo real de
  concurrencia; OCL nunca decide la carrera.
- La entrega 1 se limitó a S0 completo (modelo + OCL + esqueleto backend) más el
  esquema y la garantía de S1–S2. La Fase 0 añadió acceso con `JdbcClient`, DTOs
  `record`, prefijo `/api` y manejo global de errores; la Fase A añadió
  inventario, disponibilidad y tablero, sin JPA; la Fase B añadió JWT, `V3`, reservas y rediseño claro premium.

## Deuda y brechas conocidas

- **API incompleta solo en operación avanzada:** están S1 y S2 (disponibilidad,
  reservas, JWT y pantallas); faltan estancia/folio/cobros (S3) y operación (S6/S7).
- La matriz declara 2/45 invariantes con prueba automatizada y 18/45 con
  refuerzo en base de datos; el resto se valida en modelo/servicio.
- Tablas de estancia, folio, cargo, pago, bloqueos y grupos: modeladas, no
  persistidas (S3/S7).
- Los IT se desactivan en silencio sin PostgreSQL: hay que mirar
  `Tests run: 19, Skipped: 0` para afirmar que M1 propiedad, disponibilidad y
  reservas están verificados.
- Instalación permanente de PostgreSQL pendiente (requiere UAC); hoy se usa la
  copia portable en `%TEMP%`.
- La `distributionUrl` del wrapper y el bit ejecutable de `mvnw` se corrigieron a
  mano: no regenerar el wrapper.
- El CI está escrito pero **no se ha ejecutado en GitHub** (repo local, sin
  remoto).

## Siguientes fases del desarrollo

### Qué se ve hoy en la aplicación

Las fases 0, A y B están implementadas: la portada es el tablero de operación,
hay disponibilidad con buscador, ficha y alta de reservas desde el botón
"Reservar", login JWT y la sonda de salud en `/salud`. El backend expone
`/health`, `/api/auth/login`, `/api/propiedad`, `/api/habitaciones`,
`/api/tarifas`, `/api/disponibilidad`, `/api/tablero` y `/api/reservas`.
El M1 se puede **ejercitar desde la interfaz**: el segundo intento sobre la
misma habitación y fechas muestra un `409`.

El orden que sigue es **C**, y después D en paralelo con el trabajo transversal.

### Fase 0 — Fundaciones de aplicación (sin UI) ✅ terminada el 2026-11-18

- `JdbcClient` para consultas y escrituras; DTOs como `record` en
  `com.hotel.pms.<dominio>`; nada de entidades JPA (decisión confirmada).
- `GlobalExceptionHandler`: `SQLState 23P01` → `409 Conflict` con mensaje
  utilizable; validación → `400` con detalle por campo; `404` explícito.
- Convención de API: prefijo `/api`, JSON en español (`fechaEntrada`,
  `precioTotal`), fechas ISO `YYYY-MM-DD`, importes `BigDecimal`, horas de la
  propiedad en `America/Guayaquil`.
- `spring-boot-starter-validation` y un test de contrato por endpoint.

**Terminado cuando:** existe un endpoint trivial (`GET /api/propiedad`) con su
test y el manejador de errores tiene prueba propia.

**Resultado:** `GET /api/propiedad` con `JdbcClient` y DTO `record` (horas
`HH:mm`, fecha ISO), `ErrorApi` y `@RestControllerAdvice` con `23P01 → 409`,
validación → `400` por campo y `404`; 6 tests de backend y 6 IT en verde, más
smoke real del jar. Sin cambios en frontend ni migraciones.

### Fase A — S1: inventario y disponibilidad (solo lectura) ✅ terminada el 2026-11-18

Backend:

- `GET /api/propiedad` — moneda, zona horaria, horas de check-in/out y hora
  límite sin garantía (✅ ya implementado en la Fase 0).
- `GET /api/habitaciones` — número, piso, tipo, estado de limpieza y
  `fueraDeServicio`.
- `GET /api/tarifas?desde=&hasta=` — plan, política de cancelación, estancia
  mínima/máxima, cierre de llegada y vigencia.
- `GET /api/disponibilidad?desde=&hasta=&tipo=` — por habitación libre: noches,
  precio de cada noche, subtotal, impuestos y total.

Reglas que debe respetar:

- Libre = sin línea activa solapada (`daterange && daterange` sobre
  `reserva_habitacion` con `estado_activo`) y `fuera_de_servicio = false`.
- RN-04: si falta `precio_noche` para alguna noche, la respuesta lo declara
  (`sinPrecio`) en lugar de inventar una tarifa.
- Rango inválido (`desde >= hasta`) → `400`; estancia menor que
  `estancia_minima` → se informa en la respuesta, no se oculta.

Frontend:

- Rutas nuevas: `'' → TableroComponent`, `/disponibilidad`, `/salud` (la sonda
  deja de ser la portada).
- Tablero: ocupación de hoy, habitaciones por estado de limpieza, llegadas y
  salidas del día.
- Disponibilidad: buscador de fechas y tipo; tabla de habitaciones libres con
  desglose de precio y botón "Reservar" (aún inerte hasta la fase B).

**Terminado cuando:** para un rango de 3 noches la pantalla muestra las
habitaciones libres con el total correcto y un `DisponibilidadIT` cubre
solapamiento, fechas contiguas, tipo sin precio y rango inválido.

**Resultado:** cuatro habitaciones libres a 3 noches con totales de 348.00 USD
(dobles) y 522.00 (suites); `DisponibilidadIT` 6/6 con los cuatro casos, más
`tableroReflejaOperacion`; 11 tests de backend, 8 de Angular y build de 282 kB.
Se añadió `/api` al proxy de Angular. Tarifa vigente elegida por código y fechas
por defecto fijas en 2026, según las decisiones tomadas.

### Fase B — S2: reservas (M1 visible en pantalla) ✅ terminada el 2026-11-18

Backend:

- `POST /api/reservas` — reserva + líneas en **una transacción**; total calculado
  desde `precio_noche`; `codigo_confirmacion` de 8 caracteres con reintento ante
  colisión.
- `GET /api/reservas?desde=&hasta=&estado=`, `GET /api/reservas/{id}`.
- `PATCH /api/reservas/{id}` — fechas o habitación; pasa otra vez por la
  restricción de exclusión.
- `POST /api/reservas/{id}/cancelar` — aplica `politica_cancelacion`
  (horas límite, cargo por noches o porcentaje) y libera inventario.

Reglas que debe respetar:

- RN-01: la carrera la resuelve PostgreSQL; el servicio traduce `23P01` a `409`.
- RN-09: descuento > 10 % exige `aprobacion_descuento` con porcentaje suficiente
  y aprobador con `DESCUENTO_APROBAR`; si no, `400`.
- RN-06: `SIN_GARANTIA` fija `hora_limite_llegada` a la hora límite de la
  propiedad (18:00 por defecto).
- RN-11/RN-12: `modificada_por` obligatorio y registro en `bitacora` (append-only)
  en crear, modificar y cancelar.

Frontend:

- `/reservas`: lista con filtros por fecha y estado, y ficha de detalle.
- Formulario de alta desde disponibilidad con la habitación preseleccionada.
- Cancelación con confirmación y cargo estimado; el `409` se muestra como aviso
  claro ("esa habitación ya está vendida en esas fechas").

**Terminado cuando:** desde la UI se crea una reserva para la 101 y un segundo
intento en las mismas fechas recibe `409` visible; `ReservaIT` cubre alta feliz,
solape, descuento sin aprobación, sin garantía y cancelación con cargo.

**Resultado:** `ReservaIT` 7/7, 13 tests de backend y 19 IT en verde; smoke real
con login JWT (15 permisos), alta de la 101 con total 348.00, segundo intento
HTTP 409, disponibilidad 3 habitaciones y cancelación con cargo. Frontend
rediseñado (claro premium, componentes `ui/` compartidos, rutas de reservas y
login), 12 tests y build de 303 kB. Migración `V3` añadida; V1/V2 intactas.

### Fase C — S3: estancia, folio y cobros

- Check-in/check-out, cambios de estado de habitación y autorización de
  supervisor (RN-07: solo `LIMPIA`/`INSPECCIONADA`), late check-out (RN-02).
- Persistir las tablas ya modeladas: `estancia`, `folio`, `cargo`, `pago`
  (pago simulado; sin pasarela).
- UI: acciones de check-in/out desde la ficha de reserva y folio con cargos.

**Terminado cuando:** el ciclo reserva → check-in → cargos → check-out se
completa desde la interfaz y el folio cuadra con el total de la reserva.

### Fase D — S6/S7: operación

- Bloqueos de habitación (RN-01b) y grupos con cut-off (`minimoHabitaciones`).
- Cierre del día (RN-11) y bloqueo de modificaciones retroactivas.
- Retenciones de inventario con TTL de 10 minutos (CU-02) y job de liberación.
- No-show nocturno (RN-08) y cargos automáticos.
- Channel manager/OTA y pasarela de pago (integración, no construcción).
- UI: tape chart arrastrable, cierre del día y panel de ocupación/ADR/RevPAR.

### Trabajo transversal (desde el inicio de la fase B)

- **Autenticación y permisos:** `rol`/`usuario` ya existen con permisos en BD;
  falta sesión y autorización por permiso (`DESCUENTO_APROBAR`,
  `EXCEPCION_CIERRE`, etc.). Varias invariantes dependen del rol, no del dato.
- **Cobertura de invariantes:** hoy 2/45 con prueba automatizada. Objetivo ≥ 60 %
  al cerrar B (todas las de reserva) y 100 % al cerrar C; la matriz lo refleja
  sola.
- **CI real:** crear remoto en GitHub y ejecutar el workflow (hoy escrito pero
  nunca ejecutado).
- **Migraciones:** todo cambio de esquema entra como `V3__...` en adelante.

### Decisiones resueltas antes de la Fase 0 (2026-11-18)

1. **Acceso a datos:** `JdbcClient` con DTOs `record`, sin JPA/Hibernate.
2. **Portada:** mover la salud a `/salud` y usar el tablero como inicio (se
   aplica en la Fase A).
3. **Seed de demo:** **sin** migración `V3` de reservas; el tablero arrancará
   vacío hasta que se den de alta reservas.
4. **Autenticación en B:** Spring Security con JWT (no usuario simulado).

### Riesgos a vigilar en estas fases

- Noches sin `precio_noche` fuera de 2026: el seed solo cubre ese año.
- Colisiones de `codigo_confirmacion` (8 caracteres) bajo carga: reintentar.
- Escribir directo en `reserva_habitacion` sin pasar por el trigger de
  `estado_activo` deja líneas activas fantasma.
- Cancelar una reserva `EN_CASA` con cargo: definir si se permite y con qué
  permiso antes de implementarlo.
- Los IT se desactivan en silencio sin PostgreSQL: revisar `Skipped: 0`.


## Bitácora de la última sesión

- Verificado el esquema y la concurrencia en PostgreSQL 16.16 real (antes solo
  había evidencia condicional).
- Corregido `SinSolapamientoIT#permiteFechasContiguas`: reutilizaba el mismo
  `codigo_confirmacion` y violaba el `UNIQUE`.
- Detectado que `repackage` sin `<classifier>` rompe el escaneo de
  `classpath:db/migration` y hace fallar los 5 IT; el jar ejecutable pasó a
  `*-ejecutable.jar`.
- Añadido `AGENTS.md` con comandos verificados y trampas del entorno.
- Fijado `cli.analytics: false` en `angular.json` para que la CLI no escriba
  UUIDs de máquina en el repo.
- Implementada la Fase 0: `spring-boot-starter-validation`, `JdbcClient` con
  DTO `record`, `GET /api/propiedad`, `ErrorApi` y `GlobalExceptionHandler`
  (`23P01 → 409`, validación → 400, 404), con `PropiedadControllerTest`,
  `GlobalExceptionHandlerTest` y `PropiedadIT`.
- Confirmadas las cuatro decisiones pendientes: JdbcClient, tablero como
  portada, sin seed de demo y JWT en la Fase B.
- Verificado `mvnw clean verify` (10 + 6 + 6 tests, 0 omitidos), frontend
  (5 tests y build) y smoke real: `/api/propiedad` devuelve `15:00` y
  `2026-01-05`. El primer intento de smoke falló porque la base `pms` no existe
  en el data dir portable; se usó `PMS_DB_URL=.../postgres`.
- Los tests de Angular fallaron una vez por timeout de workers de Vitest al
  ejecutarlos en paralelo con el reactor Maven; en solitario pasan (5/5).
- Implementada la Fase A: servicios `JdbcClient` para habitaciones, tarifas,
  disponibilidad y tablero; `RangoInvalidoException` → 400; DTOs con desglose
  por noche, `sinPrecio` y estancia mínima informada; `DisponibilidadIT` con
  esquema efímero y seis casos.
- Frontend: tablero como portada, `/disponibilidad` y `/salud`, proxy `/api`,
  servicios HTTP y componentes con tests (8/8). Build de 282 kB.
- Corregidos tres fallos detectados por los IT: `@RequestParam` necesita el
  nombre explícito (el compilador no pasa `-parameters`), los parámetros nulos
  de PostgreSQL requieren `CAST(... AS text|date)` y el test de "sin precio"
  debe borrar su habitación de prueba para no contaminar los conteos.
- Verificado `mvnw clean verify` (10 + 11 + 12 tests, 0 omitidos) y smoke real:
  4 habitaciones libres, totales 348.00/522.00 USD, tablero 0/4 y rango
  inválido → HTTP 400.
- Implementada la Fase B: `V3__credenciales.sql` con hashes bcrypt, Spring
  Security + JJWT (login, filtro, guard, permisos por rol) y `/api/reservas`
  con alta atómica, reintento de código, modificación, cancelación con política
  y bitácora; `ReservaIT` 7/7. La cotización se hace directamente desde
  `precio_noche` para que la exclusión de PostgreSQL sea la única autoridad.
- Rediseño del frontend integrado: tokens claros premium, componentes
  `ui/`, login/guard/interceptor JWT y pantallas de reservas; 12 tests Angular
  y build de 303 kB.
- Corregidos los fallos del `@WebMvcTest` con seguridad (mocks de `JwtService` y
  `UserDetailsService` + `@WithMockUser`) y el `@PathVariable` sin nombre
  explícito, que se manifestaba como 403 en la cancelación.
- Verificado `mvnw clean verify` (10 + 13 + 19 tests, 0 omitidos) y smoke real:
  login con 15 permisos, alta de la 101 (348.00), segundo intento 409,
  disponibilidad 3 habitaciones y cancelación.

# Memoria del proyecto — estado actual

- **Fecha de cierre documental:** 2026-11-30
- **Estado documental:** Sprint 4 aceptado sobre evidencia S4.1–S4.3
- **Alcance:** entrega 1 (Sprints 0–2), fases 0/A/B, **Bloques 1–6 de Fase C
  (C-00–C-22)**, bloques D0.1/D0.2 y Sprint 4 (perfil, usuarios/roles,
  bitácora y reportes)
- **Hito M1:** *el sistema nunca vende dos veces la misma habitación* — garantizado
  por PostgreSQL y demostrado con 100 hilos.
- **Roadmap:** ver «Siguientes fases del desarrollo»; fases 0, A y B y los
  Bloques 1–6 y C-00–C-22 están terminados. Siguen C-23/C-24 y el gate
  definitivo del Bloque 7.

## En una frase

El núcleo, los Bloques 1–6 de Fase C y D0.1/D0.2 están validados: 56 invariantes
y 19 permisos, Flyway V1–V9, confirmación y RN-05/RN-06, check-in/estancias,
folios/cargos/pagos simulados, check-out con comprobante interno no fiscal,
housekeeping, retenciones TTL, calendario de consulta y administración tarifaria.
PostgreSQL conserva la autoridad concurrente. Sobre esa base se integró el
Sprint 4 aceptado: perfil con historial real, notas y preferencias;
administración de usuarios y roles (19 permisos); bitácora consultable; y panel
de ocupación/ADR/RevPAR. M2 está aprobado por el flujo operativo de S3 + S4.
Fase C **no está completa** hasta C-23/C-24 y el gate definitivo del Bloque 7.

## Qué está terminado y con qué evidencia

| Elemento | Estado | Evidencia |
|---|---|---|
| Metamodelo `reservas.ecore` (24 clases, 12 enums, 5 tipos y 19 permisos) | ✅ | `MetamodeloTest` (6 tests) |
| Catálogo OCL (56 invariantes) + implementación Java | ✅ | `CatalogoOclTest` (3 tests, sin deriva) |
| Reglas C-03/C-04 de estancia, folio y cobros | ✅ Bloque 2 | `FaseCModeloTest` (9 tests) |
| Fixture `.xmi` con exactamente 2 violaciones | ✅ | `FixtureValidacionTest` (3 tests) |
| Esquema `V1` (inventario, reservas, garantías, retenciones, bitácora) | ✅ | aplicado en PG 16.16 |
| Seed `V2` (4 habitaciones, 2 tarifas, 730 precios, roles, huéspedes) | ✅ | `SinSolapamientoIT#migracionesAplicadas` |
| Migración `V3` (credenciales bcrypt de demostración para JWT) | ✅ | Flyway V1–V6 desde cero; las cuentas seed no son una recomendación para producción |
| Migración `V4` (permiso de confirmación y actor técnico) | ✅ | `ReservaIT#permisosConfirmacionYActorSistema` + actualización aislada V1→V4 |
| Migración `V5` (estancia, folio, cargo y pago) | ✅ Bloque 2 | `EstanciaFolioIT` (9), instalación limpia V1–V6 |
| Migración `V6` (roles y permisos operativos, sin usuarios) | ✅ Bloque 2 | `EstanciaFolioIT#permisosV6` + `ActualizacionV4V6IT` |
| Migración `V7` (retenciones por habitación y TTL) | ✅ D0.1 | `RetencionInventarioIT` y regresiones de `ReservaIT` |
| Migración `V8` (tarifas activas sin solape y vigencia de precios) | ✅ D0.2 | `TarifasPreciosIT` 4/4 |
| Migración `V9` (preferencias del huésped) | ✅ S4.2 | `HuespedIT`; instalación S4.2 V1–V9 |
| `rh_sin_solape` (`EXCLUDE USING gist` + `btree_gist`) | ✅ | `SinSolapamientoIT` 5/5, `SQLState 23P01` |
| M1 con 100 hilos → 1 confirmación, 99 rechazos | ✅ | `#concurrenciaCienHilos` |
| `GET /health` (sonda JDBC + nº de migraciones) | ✅ | `SaludControllerTest` + smoke histórico del 2026-11-18 |
| Fase 0: `GET /api/propiedad` con `JdbcClient` y DTO `record` | ✅ | `PropiedadControllerTest` (2) + `PropiedadIT` (1, PG real) |
| Manejo global de errores (`23P01` → 409, validación → 400, 404, rango inválido → 400) | ✅ | `GlobalExceptionHandlerTest` (3 tests) |
| Fase A: `/api/habitaciones`, `/api/tarifas`, `/api/disponibilidad`, `/api/tablero` | ✅ | `DisponibilidadIT` (6, PG real) + 5 tests de contrato |
| RN-04: noche sin precio se declara, totales `null` | ✅ | `DisponibilidadIT#tipoSinPrecioDeclaraSinPrecio` |
| Frontend Fase A: tablero como portada y buscador de disponibilidad | ✅ | historial validado de Fase A; pruebas actuales incluidas en la suite Angular |
| Fase B: JWT con permisos por rol y `POST /api/auth/login` | ✅ | `JwtServiceTest` + evidencia histórica de smoke |
| Fase B: `/api/reservas` (alta, lista, ficha, modificar, cancelar) | ✅ | casos de regresión incluidos en `ReservaIT` 19/19 |
| RN-09/RN-06/RN-11/RN-12: aprobación, sin garantía y bitácora | ✅ | `ReservaIT` (descuento, hora límite 18:00, bitácora) |
| C-00: contrato de confirmación, idempotencia, RN-06 separada del TTL y cancelación restringida | ✅ Bloque 1 | `docs/adr/ADR-004-ciclo-pendiente-confirmada.md` |
| C-01: `POST /api/reservas/{id}/confirmar`, permiso, lock y bitácora única | ✅ Bloque 1 | `ReservaControllerTest` (3) + `ReservaIT` (garantías, estados, fecha operativa y concurrencia) |
| C-02: deadline RN-06, expiración por lotes y cancelación RN-05 | ✅ Bloque 1 | `ExpiracionReservasJobTest` + `ReservaIT` (fronteras, idempotencia y cancelación) |
| C-03/C-04: modelo MDD reforzado de estancia, folio y movimientos | ✅ Bloque 2 | cierre histórico de 53 invariantes; modelo 21/21, 0 omitidos |
| C-05: persistencia transaccional y financiera | ✅ Bloque 2 | `V5__estancia_folio_cobros.sql` + `EstanciaFolioIT` |
| C-06: 19 permisos y asignación operativa | ✅ Bloque 2 | `V6__roles_permisos_operativos.sql` + `EstanciaFolioIT#permisosV6` |
| C-07: instalación V1–V6 y actualización V4→V6 | ✅ Bloque 2 | `EstanciaFolioIT#instalacionLimpiaCompleta` + `ActualizacionV4V6IT` |
| C-08–C-13: operación backend | ✅ Bloque 3 | diez endpoints; `OperacionHotelIT` 9/9 |
| C-14–C-17: UI operativa | ✅ Bloque 4 | rutas de estancias/limpieza; Angular 34/34 y build previo correcto |
| C-18–C-20: aceptación y HU-15 | ✅ Bloque 5 | spec de estancia 4/4; Playwright Chromium 1/1; actualización <5 s |
| C-21: cierre documental | ✅ Bloque 6 | `docs/verificacion-fase-c-bloque6.md` |
| C-22: trazabilidad | ✅ Bloque 6 | cierre histórico; matriz vigente de 56 invariantes |
| S4: HU-09/HU-26/HU-27/HU-30 | ✅ aceptado | S4.1, S4.2 y S4.3; `docs/aceptacion-sprint4.md` |
| Rediseño frontend claro premium + componentes `ui/` compartidos | ✅ sin UI C | 8 archivos/12 tests; build producción 303.33 kB |
| Matriz de trazabilidad generada (56 invariantes) | ✅ Sprint 4 aceptado | generada desde `GeneradorTrazabilidad.java`; referencia HU-09/HU-26/HU-27/HU-30 y evidencia S4.1–S4.3 |
| CI (PostgreSQL 16, matriz, Angular y gate de Failsafe) | ✅ escrito | `.github/workflows/ci.yml`; el gate exige reportes, total IT > 0 y `skipped = 0` |

Evidencia histórica consolidada del 2026-11-29, no reejecutada en C-21/C-22:
reactor `BUILD SUCCESS`, modelo 21/21, backend unitario 17/17 e IT 50/50
(`skipped=0`); Angular 34/34 y build de producción correcto; spec de estancia
4/4; Playwright Chromium 1/1. Flyway aplicó V1–V6 y se validó V4→V6 con dato
sentinela. HU-15 observó `INSPECCIONADA` sin recarga manual en menos de 5 s.

## Entorno documentado para la verificación

- El proyecto requiere JDK 21+ y compila con `--release 21`; Maven se ejecuta
  mediante el wrapper del repositorio. Las versiones observadas en el cierre
  anterior fueron JDK 23 y Maven 3.9.9.
- El frontend permanece en Angular 22 con Vitest (`@angular/build:unit-test`) y
  Playwright Chromium.
- Perfil local validado: PostgreSQL 16.16 en `5434/pms`, backend `8080`,
  frontend `4200`. PostgreSQL 17 en `5432` pertenece a otros proyectos.
- Perfil aislado: PostgreSQL `55432`, backend `18080`, frontend `14200`. Los IT
  apuntan a la base administrativa y crean/eliminan esquemas `pms_it_<hex>`.
- `ActualizacionV4V6IT` creó un esquema desechable en V4, insertó un dato
  sentinela y migró a V6 sin perderlo. No se tocaron bases existentes.
- Los detalles portables del clúster aislado y sus restricciones están en
  `docs/verificacion-fase-c-bloque2.md`; no se versionan rutas ni credenciales
  locales.

## Cómo reproducir la verificación

```powershell
$env:JAVA_HOME='<ruta-a-jdk-21-o-superior>'
$env:PMS_TEST_DB_URL='jdbc:postgresql://<host>:<puerto>/postgres'
$env:PMS_DB_USER='<usuario-pruebas>'
$env:PMS_DB_PASSWORD='<secreto-en-la-sesion>'
.\mvnw.cmd -B verify

```

C-21/C-22 no reejecutan suites ni builds: consolidan la evidencia aprobada y
regeneran la matriz. El gate definitivo corresponde al Bloque 7.

## Mapa de artefactos

| Módulo | Contenido |
|---|---|
| `pms-model` | `.ecore`, `.ocl` (especificación), `CatalogoInvariantes` (ejecución), `FactoryReservas`, `V`, fixture `.xmi` |
| `pms-generator` | `GeneradorTrazabilidad` → `pms-docs/trazabilidad.md`; falla si OCL y Java divergen |
| `pms-backend` | Spring Boot 3.5.3, Flyway V1–V9; salud, inventario, reservas/auth, operación S3 y API de Sprint 4 |
| `pms-frontend` | Angular 22 standalone: operación hotelera, perfil, roles/usuarios, bitácora y reportes; JWT y Playwright |
| `pms-docs` | matriz generada de 56 invariantes |
| `docs/` | verificaciones de S0 y Fase C; ADR-001/002/003/004 |

## Decisiones vigentes

- **ADR-001:** EMF dinámico en S0; sin clases Java generadas del metamodelo.
- **ADR-002:** el `.ocl` es normativo y la ejecución vive en Java (el motor OCL
  clásico de Maven Central no compara `EDate` ni tiene `daysBetween`).
- **ADR-003:** PostgreSQL 16 nativo y `rh_sin_solape` como mecanismo real de
  concurrencia; OCL nunca decide la carrera.
- **ADR-004:** confirmación explícita e idempotente, garantía autorizada, RN-06
  separada del TTL, expiración en zona de propiedad y cancelación limitada a
  `PENDIENTE`/`CONFIRMADA`. La falta de retención es una excepción temporal.
- **C-03–C-13:** `Folio.estancia` es obligatorio 1:1; las tres excepciones de
  estancia tienen actor, fecha y motivo separados; `Cargo`/`Pago` requieren
  `operacionId`. `SUCIA` es postcondición transaccional del check-out, no una
  condición histórica permanente. El backend aplica esas reglas de forma
  transaccional y resuelve idempotencia por payload.
- La entrega 1 se limitó a S0 completo (modelo + OCL + esqueleto backend) más el
  esquema y la garantía de S1–S2. La Fase 0 añadió acceso con `JdbcClient`, DTOs
  `record`, prefijo `/api` y manejo global de errores; la Fase A añadió
  inventario, disponibilidad y tablero, sin JPA; la Fase B añadió JWT, `V3`,
  reservas y rediseño claro premium. Los Bloques 1–2 añadieron confirmación,
  modelo y V4–V6; el Bloque 3 añadió la API operativa; el 4 la UI; el 5 la
  aceptación Chromium y HU-15; el 6 cierra documentación y trazabilidad.

## Deuda y brechas conocidas

- **Fase C parcial:** C-00–C-22 y el Bloque 6 están cerrados. Faltan C-23/C-24
  y el gate definitivo del Bloque 7.
- D0.1 cerró la desviación temporal de DEC-04: crear reservas exige una
  retención y la confirmación garantizada la consume o expira atómicamente.
- La matriz generada contiene 56 invariantes; D0.2 no modificó Ecore/OCL.
- HU-07 sigue parcial: el tape chart es de consulta y el movimiento mediante
  drag-and-drop permanece pendiente por decisión explícita de alcance.
- HU-18 no incluye precios diferenciados por fecha. También quedan pendientes
  HU-10, HU-22 y HU-25.
- La facturación fiscal y el historial de fuera de servicio no están
  implementados. Los reportes históricos aplican el estado actual de OOS.
- Estancia, folio, cargo y pago ya están persistidos por V5. Bloqueos y grupos
  siguen solo modelados (S7).
- PostgreSQL rechaza la repetición de `(folio_id, operacion_id)` por tipo; el
  backend devuelve éxito para payload igual y `409` para payload diferente.
- Los IT se desactivan en silencio sin PostgreSQL. Localmente hay que comprobar
  los XML de Failsafe; CI incorpora un gate que falla sin reportes, con total 0
  o con algún omitido. La regresión histórica de Fase C fue 50/50,
  `skipped = 0`; no se suma con escenarios focalizados posteriores como si
  fueran casos únicos.
- El workflow de CI está escrito, incluido el nuevo gate, pero no hay evidencia
  aportada de una ejecución en GitHub.
- No hubo smoke HTTP real nuevo.
- La `distributionUrl` del wrapper y el bit ejecutable de `mvnw` se corrigieron a
  mano: no regenerar el wrapper.
- Las cuentas de demostración sembradas por V3 no deben reutilizarse como
  configuración segura ni como credenciales de producción.

## Siguientes fases del desarrollo

### Qué se ve hoy en la aplicación

Las fases 0, A y B y los Bloques 1–6 de C están implementados: la portada es el
tablero de operación, hay disponibilidad con buscador, ficha y alta de reservas
desde el botón "Reservar", login JWT y la sonda de salud en `/salud`. El backend
expone `/health`, `/api/auth/login`, `/api/propiedad`, `/api/habitaciones`,
`/api/tarifas`, `/api/disponibilidad`, `/api/tablero`, `/api/reservas` y
`POST /api/reservas/{id}/confirmar`; C-08–C-13 añaden diez endpoints para
check-in, estancias, folios, cargos/pagos, check-out, comprobante y limpieza.
El Sprint 4 añade `/api/reservas/{id}/perfil`, `/api/roles`, `/api/usuarios`,
`/api/permisos`, `PUT /api/roles/{id}/permisos`, `/api/bitacora` y
`/api/reportes/indicadores`, con pantallas `/reportes`, `/bitacora` y `/roles`.
El M1 se puede **ejercitar desde la interfaz**: el segundo intento sobre la
misma habitación y fechas muestra un `409`. La UI incorpora confirmación,
check-in/out, estancias, folio, cobros simulados, housekeeping y, en la ficha,
perfil del huésped y bitácora de la reserva.

Sprint 5 puede comenzar después del cierre de S4/M2, pero requiere autorización
separada y no está iniciado ni planificado en este documento. C-23/C-24 y el
gate definitivo de Fase C continúan pendientes.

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

### Fase C — Bloque 1 (C-00/C-01/C-02) ✅ terminado el 2026-11-29

- **C-00:** ADR-004 fija confirmación explícita, garantía autorizada,
  idempotencia, separación RN-06/TTL y cancelación solo desde `PENDIENTE` o
  `CONFIRMADA`. El enum suma `RESERVA_CONFIRMAR` (16 permisos).
- **C-01:** `POST /api/reservas/{id}/confirmar`, sin body, realiza
  `PENDIENTE → CONFIRMADA` con lock y auditoría; una `CONFIRMADA` responde `200`
  sin duplicar bitácora. `SIN_GARANTIA`, otros estados y una entrada anterior a
  la fecha operativa responden `409`.
- **C-02:** el deadline `SIN_GARANTIA` combina fecha de entrada y hora/zona de
  propiedad y se recalcula al modificar. Un job por minuto procesa lotes con
  `FOR UPDATE SKIP LOCKED`, actor `SISTEMA`, transición `EXPIRADA` y auditoría
  idempotente. RN-05 cobra el total en `NO_REEMBOLSABLE` y conserva umbral local
  y cargo de primera noche para las demás políticas.
- **V4:** amplía el `CHECK`, asigna `RESERVA_CONFIRMAR` a GERENTE/RECEPCION y
  crea el actor técnico `SISTEMA` inactivo, sin permisos ni credencial
  utilizable, exclusivamente para la FK de bitácora.

**Evidencia:** `ReservaControllerTest`, `ExpiracionReservasJobTest` y
`ReservaIT` 19/19; detalle reproducible en
`docs/verificacion-fase-c-bloque1.md`.

**No incluido en este bloque:** retenciones con TTL, C-03–C-24, check-in/
check-out, cambios de estado de habitación, estancia, folio, cargos, pagos, UI
de Fase C y Playwright. El Bloque 2 posterior cerró C-03–C-07, no el resto.

### Fase C — Bloque 2 (C-03–C-07) ✅ terminado el 2026-11-29

- **C-03/C-04:** el metamodelo conserva 24 clases, 12 enums y 5 tipos, amplía
  permisos de 16 a 19 e invariantes de 45 a 53. `Folio.estancia` es obligatorio
  1:1; las tres autorizaciones son independientes y auditables; `Cargo` y `Pago`
  exigen `operacionId`. RN-02 y RN-07 quedan reforzadas.
- **C-05/V5:** crea `estancia`, `folio`, `cargo` y `pago` con pertenencia por FK
  compuesta, unicidades, checks, triggers diferibles, saldo serializado,
  movimientos append-only, bitácora de pago e idempotencia SQL separada por
  tipo. La habitación `SUCIA` se exige al confirmar el check-out, sin congelar
  ese estado para toda la historia.
- **C-06/V6:** el catálogo suma `ESTANCIA_LEER`, `FOLIO_LEER` y
  `ESTANCIA_EXCEPCION_AUTORIZAR`. GERENTE recibe los tres; RECEPCION dispone de
  lectura y `FOLIO_MODIFICAR`; LIMPIEZA solo de
  `HABITACION_ESTADO_CAMBIAR`; SISTEMA conserva cero. No se crean usuarios ni
  credenciales.
- **C-07:** instalación limpia V1–V6 y actualización V4→V6 con dato sentinela
  conservado; modelo 21/21, backend unitario 17/17 e IT 41/41, sin omitidos.
  RN-01 con 100 hilos permanece preservada.

**Evidencia:** `docs/verificacion-fase-c-bloque2.md`,
`FaseCModeloTest`, `EstanciaFolioIT` y `ActualizacionV4V6IT`.

### Fase C — Bloques 3–6 (C-08–C-22) ✅ terminados el 2026-11-29

- **C-08–C-13:** diez endpoints transaccionales para check-in/out, consultas de
  estancia/folio, cargos/pagos simulados, comprobante interno y housekeeping.
  La idempotencia compara contenido: mismo `operacionId` y payload devuelve
  éxito; payload diferente, `409`. `OperacionHotelIT` validó 9/9.
- **C-14–C-17:** rutas Angular de confirmación, estancias, folio, cobros,
  check-out y limpieza; 34/34 pruebas y build previo correcto.
- **C-18–C-20:** Playwright Chromium 1/1 y spec de estancia 4/4. HU-15 actualiza
  housekeeping cada 3 s, sin solapamiento, y mostró el cambio en menos de 5 s.
- **C-21:** documentación consolidada.
- **C-22:** en su cierre histórico se regeneró una matriz de 53 invariantes de
  forma determinista; tras D0.1 el catálogo y la matriz vigentes tienen 56.

### Fase C — Bloque 7 (C-23/C-24) pendiente

- Ejecutar y evaluar el gate definitivo sin reutilizar las cifras históricas
  como si fueran una corrida nueva.
- No declarar Fase C completa antes de ese cierre.
- La facturación fiscal y las integraciones externas permanecen fuera.

### Fase D — S6/S7: operación

- Bloqueos de habitación (RN-01b) y grupos con cut-off (`minimoHabitaciones`).
- Cierre del día (RN-11) y bloqueo de modificaciones retroactivas.
- Retenciones de inventario con TTL de 10 minutos (CU-02) y job de liberación
  ya se adelantaron y validaron en D0.1.
- No-show nocturno (RN-08) y cargos automáticos.
- Channel manager/OTA y pasarela de pago (integración, no construcción).
- UI: tape chart arrastrable, cierre del día y panel de ocupación/ADR/RevPAR.

### Trabajo transversal (desde el inicio de la fase B)

- **Autenticación y permisos:** JWT y autorización por permiso ya existen;
  C-01 añade `RESERVA_CONFIRMAR`, C-06 completa 19 permisos y C-08–C-13 los
  aplican a la operación.
- **Cobertura de invariantes:** el catálogo vigente tiene 56 y los ocho añadidos
  para estancia/folio cuentan con pruebas focalizadas. La matriz generada declara por
  separado cobertura y brechas; el gate final sigue pendiente.
- **CI real:** ejecutar el workflow en GitHub; hoy está escrito y el backend
  comprueba explícitamente que Failsafe produjo IT no omitidos.
- **Migraciones:** V1–V9 son historia inmutable; todo cambio nuevo entra como
  V10 o posterior.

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
- La cancelación de `EN_CASA` y estados posteriores está prohibida por el
  contrato actual; cualquier cambio exige una decisión sucesora.
- Los movimientos concurrentes de un folio deben conservar el orden de locks de
  V5; operaciones multi-folio deberán bloquear por UUID estable.
- La restricción `UNIQUE` de `operacion_id` no compara payloads. No presentar su
  rechazo SQL como idempotencia HTTP completa.
- Los IT se desactivan en silencio sin PostgreSQL: revisar `Skipped: 0`.


## Bitácora de cierres

### Cierre S4.1 — 2026-11-29

- Cerrado exclusivamente el correctivo de seguridad y administración HU-26.
- PostgreSQL es autoridad de permisos en cada petición JWT; claims antiguos no
  conservan permisos revocados ni acceso de usuarios desactivados.
- Backend aplica mínimo privilegio a perfil, bitácora, reportes y administración;
  protege SISTEMA y el último administrador mediante locks `rol → usuario`.
- HU-26 incorpora alta/edición de usuarios, asignación de rol y estado, con
  BCrypt y auditoría sin secretos; Angular sincroniza `/api/auth/sesion`.
- Evidencia focalizada: backend 25/25, Angular 25/25 y build; PostgreSQL 11
  escenarios distintos con 0 omitidos.
- Sin V9: se reutiliza V1–V8 y el catálogo vigente de 19 permisos. S4.2,
  Sprint 5 y C-23/C-24 permanecen fuera de alcance.

### Cierre S4.2 — 2026-11-30

- HU-09 usa únicamente estancias reales finalizadas para el historial, excluye
  la reserva consultada y permite actualizar notas y preferencias con auditoría
  redactada. V9 añade `huesped.preferencias`; RN-15 quedó sincronizada en Ecore,
  OCL, catálogo Java y PostgreSQL.
- HU-27 incorpora página/tamaño, filtros por actor y acción, orden estable y
  metadatos de paginación, conservando `REPORTE_VER`, redacción e inmutabilidad.
- HU-30 calcula ocupación, ADR y RevPAR por habitaciones-noche en el rango
  semiabierto, separa datos reales/proyectados, usa ingresos de alojamiento sin
  impuestos y con descuentos, fecha real de cancelación, canales y tendencias.
  La disponibilidad histórica de fuera de servicio no puede reconstruirse: se
  declara y aplica el estado actual.
- Evidencia focalizada: backend 6/6, PostgreSQL 10/10 con 0 omitidos, modelo 5/5
  y Angular 19/19; build de producción 377.28 kB y Flyway V1–V9. En ese punto
  S4.3 aún permanecía pendiente.

### Cierre S4.3 y aceptación de Sprint 4 — 2026-11-30

- HU-09, HU-26, HU-27 y HU-30 Must quedan cumplidas y Sprint 4 aceptado.
- Playwright Chromium ejecutó 4/4 escenarios de `sprint4.spec.ts`: usuarios y
  revocación, perfil, bitácora y reportes.
- La regresión independiente `flujo-hotel.spec.ts` pasó 1/1. No se suma con la
  suite S4 como si fueran cinco escenarios únicos.
- Una sesión emitida antes de retirar `REPORTE_VER` perdió acceso
  inmediatamente; se observó HTTP 401 para la petición revocada y
  `/api/auth/sesion` devolvió los permisos vigentes sin el retirado. La
  diferencia 401/403 es semántica menor y no bloquea la aceptación.
- M2 queda aprobado por el flujo operativo combinado de S3 + S4.
- Fase C sigue abierta por C-23/C-24. Sprint 5 puede comenzar tras este cierre,
  pero requiere autorización separada; no está iniciado ni se planifica aquí.

### Cierre S4 (integración) — 2026-11-29

- El repositorio local había divergido de `origin/master`: `bf6dd74` contenía
  otra implementación de Fase C/S4. Se preservó como rama `s4-local-backup`, se
  alineó `master` con `origin/master` (`6bd0403`) y se portó solo el Sprint 4.
- Se descartaron la migración `V4__estancia_folio.sql` y los servicios de
  estancia/folio locales para evitar duplicar V4/V5 del remoto. Se conservaron
  los paquetes `administracion`, `huesped`, `reportes` y `seguridad/Permisos`.
- `Permisos.VALIDOS` se adaptó a los 19 permisos de V6; `GeneradorTrazabilidad`
  sumó cinco pruebas (RN-12/RN-15) y su estado dice «D1/S4 parcial».
- Los IT de perfil y reportes insertan reservas por SQL porque el
  `ReservaService` de V5 exige una retención previa.
- Verificado: modelo 27/27, backend unitario 48/48, IT 80/80 (`skipped=0`),
  Angular 63/63, build 356.35 kB y matriz regenerada con 30/56 invariantes con
  prueba. Se conserva el estado de Fase C abierta (C-23/C-24 pendientes).

### Cierre D0.2 — 2026-11-29

- Implementado exclusivamente HU-07/HU-18; D1 y S4 permanecen sin iniciar.
- HU-07 entrega tape chart de consulta 7/14/30 días, navegación, filtros por
  habitación/tipo/piso/estado, reservas y retenciones vigentes sin duplicación.
  Drag-and-drop queda pendiente y HU-07 permanece parcialmente cubierta.
- HU-18 entrega consulta, creación, modificación, activación y desactivación de
  tarifas con vigencia, importes, permisos y auditoría.
- V8 impide solapamientos de tarifas activas y precios fuera de vigencia sin
  modificar V1–V7 ni los importes históricos de reservas.
- Evidencia focalizada: backend 13/13, Angular 9/9 y build; PostgreSQL 13
  escenarios distintos con 0 omitidos.
- C-23/C-24 continúan pendientes de validación manual.

### Cierre D0.1 — 2026-11-29

- Cerrada exclusivamente la retención persistida DEC-04/CU-02/HU-06; D0.2 y S4
  permanecen sin iniciar.
- Contrato aprobado: habitación concreta, rango `[)`, TTL servidor de 10 min y
  estados `ACTIVA/CONSUMIDA/EXPIRADA/LIBERADA`.
- Una garantizada pendiente conserva su retención hasta confirmar; al vencer se
  expiran ambas atómicamente. `SIN_GARANTIA` consume al crear y sigue RN-06.
- Modelo y trazabilidad actualizados a 56 invariantes. V7 serializa conjuntamente
  reservas y retenciones por habitación, preservando `rh_sin_solape`.
- API: crear, consultar y liberar; consumo integrado al alta/confirmación y job
  de expiración separado. Angular retiene al abrir el formulario y muestra TTL.
- Evidencia focalizada: modelo 18/18, backend 16/16, Angular 8/8; PostgreSQL
  ejecutó 43 IT con 0 omitidas (41 verdes inicialmente y 2/2 verdes tras ajustar
  un fixture que forzaba estados sin consumir la retención).
- La expiración TTL genera una única bitácora `EXPIRAR` con actor técnico.
- C-23/C-24 continúan pendientes de validación manual, sin evidencia de ejecución.

### Cierre del Bloque 6 de Fase C — 2026-11-29

- Cerrados C-21/C-22 y el Bloque 6; C-23/C-24 permanecen pendientes.
- README, AGENTS, memoria, changelog y guías reflejan el ciclo operativo, sus
  diez endpoints, rutas Angular, entornos y límites no fiscales.
- Se conserva ADR-004: la retención TTL y DEC-04 siguen abiertas; no hubo una
  nueva decisión arquitectónica que justificara otro ADR.
- Evidencia histórica consolidada, no reejecutada: modelo 21/21, backend 17/17,
  IT 50/50 sin omitidos, Angular 34/34, estancia 4/4, E2E Chromium 1/1 y builds
  previos exitosos. El gate final corresponde al Bloque 7.
- C-22 regeneró dos veces la matriz de 53 invariantes con JDK 23 y ambas
  ejecuciones terminaron en `BUILD SUCCESS`; el SHA-256 idéntico fue
  `93623B41D9F8102D8F1007E0F8BDABA25AF7767E5AFF4C5F7D632F01E5066E03`.
  No se editó el Markdown generado a mano.

### Cierre del Bloque 5 de Fase C — 2026-11-29

- En ese cierre quedaron C-18–C-20 cerrados; C-21 y Bloque 6 aún no se habían
  iniciado.
- C-18/C-19 reutilizaron 34 pruebas Angular y 50 IT PostgreSQL; la auditoría no
  detectó brechas críticas que justificaran duplicar pruebas unitarias o IT.
- Incorporada una aceptación Playwright con Chromium para el flujo hotelero
  integral sobre PostgreSQL aislado, backend 18080 y frontend 14200.
- Corregida HU-15: el detalle de estancia de recepción actualiza cada tres
  segundos, sin solicitudes simultáneas y liberando recursos al destruirse.
- Resultado final: E2E 1/1 y spec afectado 4/4, sin fallos ni omitidos. La vista
  de recepción observó `INSPECCIONADA` sin recarga manual en menos de 5 s.
- Usuario, contraseña, base y procesos E2E fueron temporales y eliminados; los
  servicios habituales 8080/4200 permanecen activos y 5434 no fue modificado.

### Cierre del Bloque 4 de Fase C — 2026-11-29

- Cerrados C-14–C-17; C-18 y Bloque 5 permanecen sin iniciar.
- Implementados contratos tipados, confirmación/check-in, estancias, folio,
  cargos/pagos, check-out, comprobante interno y housekeeping con polling.
- Angular pasó 34/34 pruebas; build de producción correcto, bundle inicial de
  315.99 kB. No se ejecutaron pruebas backend ni E2E en este bloque.
- PostgreSQL 16.16 quedó en V6; backend y frontend responden HTTP 200 en 8080 y
  4200. El proxy de Angular hacia `/health` también responde 200.
- Servicios activos: backend PID 20252 y Angular PID 19272. Sin cambios fuera
  del frontend y este registro de memoria.

### Cierre del Bloque 3 de Fase C — 2026-11-29

- Cerrados C-08–C-13; C-14 en adelante permanece sin iniciar.
- Implementados check-in/out, consultas de estancia y folio, cargos/pagos con
  idempotencia semántica, comprobante interno y housekeeping sobre V5/V6.
- Se corrigieron el rechazo absoluto de habitaciones fuera de servicio y la
  traducción de restricciones financieras `23514` a conflicto de dominio.
- `OperacionHotelIT` pasó 9/9. Reactor consolidado: modelo 21/21, backend
  unitario 17/17 e IT 50/50, sin fallos, errores ni omitidos; `BUILD SUCCESS`.
- Sin cambios en migraciones, modelo, frontend, dependencias, rama o historial
  Git. No se ejecutaron Angular ni C-14+.

### Cierre del Bloque 2 de Fase C — 2026-11-29

- Cerrados documentalmente C-03–C-07, y solo ese bloque, sobre evidencia
  aprobada por QA. C-08–C-24 y la Fase C completa siguen pendientes.
- El modelo quedó en 24 clases, 12 enums, 5 tipos, 19 permisos y 53 invariantes;
  el fixture histórico conserva exactamente dos violaciones.
- V5 añadió estancia, folio, cargo y pago; V6 añadió permisos y el rol LIMPIEZA
  sin usuarios ni credenciales. V1–V4 permanecieron intactas.
- La instalación limpia V1–V6 y la actualización V4→V6 con dato sentinela se
  validaron contra PostgreSQL 16.16 aislado.
- Reactor completo en `BUILD SUCCESS`: modelo 21/21, backend unitario 17/17 e
  IT 41/41, sin fallos, errores ni omitidos. RN-01 con 100 hilos se preservó.
- C-07 detectó y corrigió un interbloqueo `40P01`: los triggers de saldo pasaron
  a `BEFORE INSERT`; la carrera validada termina con un pago aceptado y otro
  rechazado con `23514`. También se corrigió `SUCIA` para que sea postcondición
  del check-out y no invariante histórica.
- El generador terminó en `BUILD SUCCESS` y regeneró de forma automática la
  trazabilidad de 53 invariantes. No se editó el artefacto generado a mano.
- Angular no se volvió a ejecutar ni modificar; se conserva como última
  evidencia válida 12/12 y build de 303.33 kB. No hubo smoke REST nuevo.

### Cierre del Bloque 1 de Fase C — 2026-11-29

- Cerrados documentalmente C-00/C-01/C-02, y solo ese bloque, sobre la evidencia
  aprobada por QA.
- Reactor completo en `BUILD SUCCESS`: modelo 10/10, backend unitario 17/17 e
  IT 31/31, sin fallos, errores ni omitidos, contra PostgreSQL 16.16 aislado.
- Confirmados V1–V4 desde cero y la actualización V1→V2→V3→V4 en `pms_upgrade`;
  GERENTE/RECEPCION recibieron `RESERVA_CONFIRMAR`, SISTEMA no, y `sistema_job`
  quedó inactivo con rol de cardinalidad 0. La base temporal se eliminó.
- Angular pasó 8 archivos/12 tests y el build de producción. El código de salida
  1 observado en PowerShell se debió únicamente a un aviso npm por `stderr`;
  los logs de test y build registraron éxito.
- Regeneración de trazabilidad en `BUILD SUCCESS` (45 invariantes), sin deriva
  de `pms-docs/trazabilidad.md`; `git diff --check` limpio.
- No se ejecutó un smoke HTTP real nuevo.

### Cierre de fases 0/A/B — 2026-11-18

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

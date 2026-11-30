# PMS de reservas hoteleras

Núcleo de un PMS (Property Management System) para reservas hoteleras,
construido con **desarrollo dirigido por modelos**: un metamodelo Ecore, un
catálogo de invariantes OCL y un esquema PostgreSQL que impide vender dos veces
la misma habitación.

Este repositorio partió de la **entrega 1 (Sprints 0-2)** y ha avanzado hasta
el **Sprint 4 aceptado**, S5.1–S5.3 y las correcciones S5.4.1/S5.4.2, además del
**Bloque 6 de Fase C (C-00–C-22)** del plan
[`pms-reservas-plan-build.md`](pms-reservas-plan-build.md), derivado del
[`analisis_sistema_reservas_hotel.md`](analisis_sistema_reservas_hotel.md).

> **Hito M1:** *el sistema nunca vende dos veces la misma habitación.*
> Se demuestra con 100 hilos compitiendo por la última habitación: exactamente
> 1 reserva confirmada y 99 rechazos (`SinSolapamientoIT#concurrenciaCienHilos`).

## Estado de la entrega

| Criterio de done de S0 | Estado |
|---|:---:|
| Regresión histórica de Fase C | ✅ modelo 21/21, backend 17/17, IT 50/50 (`skipped=0`) |
| El fixture produce exactamente 2 violaciones | ✅ `FixtureValidacionTest` |
| Esquema vigente | ✅ Flyway V1–V11 (gate focalizado S5.4.2) |
| `rh_sin_solape` rechaza un insert solapado | ✅ `SinSolapamientoIT` |
| Endpoint `/health` funcionando | ✅ `SaludControllerTest` |
| Matriz de trazabilidad generada automáticamente | ✅ `pms-generator` |

Además: 100 hilos → 1 confirmación y 99 `SQLState 23P01`; ciclo operativo de
confirmación, RN-05/RN-06, check-in, estancia, folio, cargos/pagos simulados,
check-out con comprobante interno no fiscal y housekeeping; frontend Angular y
aceptación Playwright en Chromium. Sprint 4 acepta HU-09, HU-26, HU-27 y HU-30:
perfil e historial real, usuarios/roles, bitácora y métricas. Sprint 5 incorpora
reserva pública, pago Stripe TEST, pre-registro, notificaciones y no-show, pero
su aceptación integral sigue abierta: Stripe/webhook, SMTP/Mailpit y Playwright
S5 no fueron ejecutados. La matriz conserva 67 invariantes y el catálogo 19
permisos. C-00–C-24 y los Bloques 1–7 están cerrados; **Fase C quedó completa**
el 2026-11-30 con el gate definitivo del Bloque 7.

El detalle de S0 está en [`docs/verificacion-s0.md`](docs/verificacion-s0.md);
la consolidación documental más reciente está en
[`docs/verificacion-fase-c-bloque7.md`](docs/verificacion-fase-c-bloque7.md)
(cierre de Fase C) y [`docs/verificacion-fase-c-bloque6.md`](docs/verificacion-fase-c-bloque6.md);
la aceptación y el contrato de Sprint 4 están en
[`docs/aceptacion-sprint4.md`](docs/aceptacion-sprint4.md) y
[`docs/api-sprint4.md`](docs/api-sprint4.md). Los contratos y el estado de
aceptación de Sprint 5 están en
[`docs/contratos-sprint5-s51.md`](docs/contratos-sprint5-s51.md) y
[`docs/aceptacion-sprint5.md`](docs/aceptacion-sprint5.md).

## Stack

| Capa | Tecnología |
|---|---|
| Modelo | Eclipse EMF (Ecore) 2.39, EMF dinámico |
| Restricciones | Complete OCL normativo + validadores Java |
| Backend | Java 21, Spring Boot 3.5, JDBC, Flyway |
| Base de datos | PostgreSQL 16 (`btree_gist`, `EXCLUDE`) |
| Frontend | Angular 22 (standalone) |
| Build | Maven 3.9 (wrapper incluido) |
| Pruebas | JUnit 5, MockMvc, Flyway programático, Vitest y Playwright Chromium |

## Estructura

```
pms-model/       metamodelo .ecore, catálogo .ocl, fixture .xmi y validador
pms-generator/   genera pms-docs/trazabilidad.md desde el OCL
pms-backend/     API Spring Boot, migraciones Flyway, tests de integración
pms-frontend/    consola Angular de reservas, estancias, folios y limpieza
pms-docs/        matriz de trazabilidad generada
docs/adr/        decisiones de arquitectura
```

## Requisitos

- **JDK 21 o superior** (el proyecto compila con `--release 21`).
- **PostgreSQL 16** con la extensión `btree_gist`.
- **Node.js 22.12+ o 24** para el frontend.

### Instalar PostgreSQL en Windows

```powershell
winget install --id PostgreSQL.PostgreSQL.16 -e
```

Crea una base de desarrollo y proporciona las credenciales mediante variables
de entorno. La aplicación usa por defecto `localhost:5432/pms`; no se recomienda
versionar ni reutilizar contraseñas de ejemplo.

```powershell
& "C:\Program Files\PostgreSQL\16\bin\createdb.exe" -U <usuario> pms
```

> `btree_gist` viaja con PostgreSQL; no hay que instalar nada extra.

> **Perfiles observados, no requisitos:** el desarrollo validado usa PostgreSQL
> **16.16** en `5434/pms`; una instalación PostgreSQL 17 en `5432` pertenece a
> otros proyectos y no debe asumirse como base del PMS. Las ejecuciones aisladas
> usaron PostgreSQL `55432`, backend `18080` y frontend `14200`. Si `winget`
> falla por falta de elevación,
> sirven tanto el instalador con UAC como los binarios portables de
> EnterpriseDB (`postgresql-16.x-windows-x64-binaries.zip` + `initdb`).

## Backend

```powershell
# compilar modelo, generar trazabilidad, pruebas y verificación
.\mvnw.cmd verify

# arrancar la API (aplica V1–V11 automáticamente con Flyway)
.\mvnw.cmd -pl pms-backend spring-boot:run

# o con el jar ejecutable que produce el build
java -jar pms-backend\target\pms-backend-0.1.0-SNAPSHOT-ejecutable.jar
```

Configuración por variables de entorno:

| Variable | Uso |
|---|---|
| `PMS_DB_URL` | conexión JDBC; default `jdbc:postgresql://localhost:5432/pms` |
| `PMS_DB_USER` | usuario de base; definir en la sesión |
| `PMS_DB_PASSWORD` | secreto de base; definir en la sesión |
| `PMS_PORT` | puerto HTTP; default `8080` |
| `PMS_JWT_SECRETO` | secreto de firma; definir en la sesión |
| `PMS_STRIPE_CLAVE_TEST` | clave secreta Stripe TEST, solo en la sesión |
| `PMS_STRIPE_SECRETO_WEBHOOK` | secreto TEST entregado por `stripe listen`, solo en la sesión |
| `PMS_STRIPE_URL_EXITO` / `PMS_STRIPE_URL_CANCELACION` | retornos absolutos de Checkout hacia `/reservar#exito` y `/reservar#cancelado` |
| `PMS_SMTP_HOST` / `PMS_SMTP_PORT` | relay SMTP; con Mailpit local: `127.0.0.1` / `1025` |
| `PMS_SMTP_REMITENTE` | remitente de pruebas |
| `PMS_SMTP_USUARIO` / `PMS_SMTP_CLAVE` | autenticación opcional; vacías para Mailpit local |
| `PMS_SMTP_TLS` | `false` para Mailpit local; relays remotos exigen TLS |
| `PMS_SMTP_INTERVALO_MS` | intervalo de outbox; default `60000` |
| `PMS_PRE_REGISTRO_URL` | URL pública absoluta de `/pre-registro` |

Ejemplo portable para el perfil local validado, sin incluir secretos:

```powershell
$env:JAVA_HOME = '<ruta-a-jdk-21-o-superior>'
$env:PMS_DB_URL = 'jdbc:postgresql://127.0.0.1:5434/pms'
$env:PMS_DB_USER = '<usuario>'
$env:PMS_DB_PASSWORD = '<secreto-solo-en-la-sesion>'
$env:PMS_JWT_SECRETO = '<secreto-de-al-menos-32-caracteres>'
.\mvnw.cmd -pl pms-backend spring-boot:run
```

El cierre local observó JDK 23 compilando a `--release 21`; CI usa Temurin 21.
Backend y frontend usan normalmente `8080` y `4200`.

### Stripe TEST, Stripe CLI y Mailpit (pendiente de aceptación)

Instala Stripe CLI y Mailpit desde sus distribuciones oficiales, añádelos al
`PATH` y comprueba `stripe version` y `mailpit --version`. No guardes claves en
archivos, argumentos, logs ni documentación. En terminales separadas:

```powershell
# Buzón local; UI en http://127.0.0.1:8025
mailpit --smtp 127.0.0.1:1025 --listen 127.0.0.1:8025

# Tras autenticar Stripe CLI con una cuenta TEST:
stripe listen --forward-to http://127.0.0.1:8080/api/publico/pagos/webhooks/stripe

# Antes de arrancar el backend, en esa misma sesión:
$env:PMS_STRIPE_CLAVE_TEST = '<clave-TEST-en-la-sesion>'
$env:PMS_STRIPE_SECRETO_WEBHOOK = '<secreto-que-muestra-stripe-listen>'
$env:PMS_STRIPE_URL_EXITO = 'http://127.0.0.1:4200/reservar#exito'
$env:PMS_STRIPE_URL_CANCELACION = 'http://127.0.0.1:4200/reservar#cancelado'
$env:PMS_SMTP_HOST = '127.0.0.1'
$env:PMS_SMTP_PORT = '1025'
$env:PMS_SMTP_REMITENTE = 'no-responder@example.invalid'
$env:PMS_SMTP_USUARIO = ''
$env:PMS_SMTP_CLAVE = ''
$env:PMS_SMTP_TLS = 'false'
$env:PMS_SMTP_INTERVALO_MS = '1000'
$env:PMS_PRE_REGISTRO_URL = 'http://127.0.0.1:4200/pre-registro'
.\mvnw.cmd -pl pms-backend spring-boot:run
```

Para reanudar, vuelve a abrir Mailpit y `stripe listen`, copia su nuevo secreto
webhook a la variable de la sesión nueva y reinicia el backend. Las variables de
proceso no sobreviven al cierre de terminal. Esta receta no constituye
evidencia: en S5.4.2 Stripe CLI y Mailpit no estaban disponibles y las
integraciones externas y Playwright S5 quedaron sin ejecutar.

Endpoints:

- `GET /health` — sonda de negocio (estado de la aplicación y de la base).
- `GET /actuator/health` — sonda estándar de Spring Boot.
- `POST /api/auth/login` — autenticación JWT.
- `GET /api/auth/sesion` — identidad y permisos vigentes recargados de
  PostgreSQL.
- `/api/propiedad`, `/api/habitaciones`, `/api/tarifas`,
  `/api/disponibilidad` y `/api/tablero` — consulta operativa.
- `/api/reservas` y `POST /api/reservas/{id}/confirmar` — ciclo de reservas,
  incluida RN-05/RN-06.

Los diez endpoints operativos añadidos en el Bloque 3 son:

| Método y ruta | Uso |
|---|---|
| `POST /api/reservas/{id}/check-in` | crea estancia y folio de forma transaccional |
| `GET /api/estancias` | lista estancias |
| `GET /api/estancias/{id}` | consulta una estancia |
| `GET /api/estancias/{id}/folio` | consulta el folio de la estancia |
| `POST /api/folios/{id}/cargos` | registra un cargo simulado |
| `POST /api/folios/{id}/pagos` | registra un pago simulado |
| `POST /api/estancias/{id}/check-out` | finaliza o deja saldo pendiente |
| `GET /api/folios/{id}/comprobante` | devuelve comprobante interno **no fiscal** |
| `GET /api/limpieza` | lista tareas de housekeeping |
| `PATCH /api/habitaciones/{id}/estado-limpieza` | avanza el estado de limpieza |

Los movimientos usan `operacionId`: payload igual devuelve éxito idempotente y
payload distinto produce conflicto. Locks y restricciones de V1/V5 resuelven
las carreras; las excepciones de check-in/check-out exigen permiso y evidencia.

Sprint 4 añade perfil (`GET`/`PUT /api/reservas/{id}/perfil`), administración
de roles y usuarios (`/api/roles`, `/api/usuarios`, `/api/permisos`), bitácora
paginada (`GET /api/bitacora`) y métricas
(`GET /api/reportes/indicadores`). El JWT transporta solo identidad: cada
petición recarga usuario y permisos desde PostgreSQL, por lo que una revocación
se aplica a una sesión ya emitida. Véase el contrato completo en
[`docs/api-sprint4.md`](docs/api-sprint4.md).

Sprint 5 añade los recursos públicos bajo `/api/publico` (disponibilidad,
sesiones, retención, reserva/estado, Checkout/webhook y pre-registro), la bandeja
`GET /api/pre-registros` y `POST /api/reservas/{id}/no-show`. Véase
`docs/contratos-sprint5-s51.md`.

### Pruebas

| Test | Qué demuestra |
|---|---|
| `MetamodeloTest` | 30 clases, 17 enums, 5 tipos, referencias y opuestos resueltos |
| `CatalogoOclTest` | 67 invariantes sin deriva entre OCL y Java |
| `FaseCModeloTest` | ocho invariantes nuevas y refuerzos RN-02/RN-07 |
| `FixtureValidacionTest` | exactamente 2 violaciones (memoria y `.xmi`) |
| `SaludControllerTest` | `/health` responde sin base de datos |
| `SinSolapamientoIT` | esquema, `rh_sin_solape` y 100 hilos concurrentes |
| `EstanciaFolioIT` | garantías SQL de estancia, folio y cobros introducidas en V5–V6 |
| `ActualizacionV4V6IT` | actualización V4→V6 sin pérdida del dato sentinela |
| `OperacionHotelIT` | 9 casos de check-in/out, folio, idempotencia, excepciones y housekeeping |

`SinSolapamientoIT` se omite si no hay PostgreSQL escuchando. Para ejecutarlo
contra otra instancia:

```powershell
$env:PMS_TEST_DB_URL = "jdbc:postgresql://localhost:5432/postgres"
.\mvnw.cmd -pl pms-backend verify
```

Cada ejecución crea un esquema `pms_it_<aleatorio>` y lo elimina al terminar; no
toca la base de desarrollo.

## Frontend

```powershell
cd pms-frontend
npm.cmd ci
npm.cmd start
```

Abre `http://localhost:4200`. La pantalla consulta la API mediante el proxy de
desarrollo hacia `http://localhost:8080`. Rutas: `/`, `/disponibilidad`,
`/login`, `/reservas`, `/reservas/nueva`, `/reservas/:id`, `/estancias`,
`/estancias/:id`, `/limpieza` y `/salud`.

La aceptación aislada requiere PostgreSQL en `55432` y un backend ya arrancado
en `18080`; Playwright levanta Angular en `14200`:

```powershell
$env:PMS_E2E_USUARIO = '<usuario-temporal>'
$env:PMS_E2E_CLAVE = '<secreto-solo-en-la-sesion>'
cd pms-frontend
npm.cmd run e2e -- --project=chromium
```

No reutilices el clúster de desarrollo para el E2E. La evidencia de S4.3 es
Chromium 4/4 para los escenarios de Sprint 4 y 1/1 para la regresión
`flujo-hotel`; son suites distintas y no se presentan como cinco escenarios
únicos. La revocación de permisos negó inmediatamente una petición de la sesión
anterior con HTTP 401 y `/api/auth/sesion` reflejó el permiso retirado. El 401,
en vez de 403, es una diferencia semántica menor no bloqueante.

## Modelo y OCL

- `pms-model/src/main/resources/model/reservas.ecore`: 30 clases, 17
  enumeraciones, 5 tipos de dato (`UUID`, `Decimal`, `EDate`, `EDateTime`,
  `Hora`) y 19 permisos.
- `pms-model/src/main/resources/model/reservas.ocl`: 67 invariantes en Complete
  OCL, agrupadas por regla de negocio (RN-01 a RN-15) y por el núcleo del §4.2.
- `pms-model/.../CatalogoInvariantes.java`: ejecución de esas 67 reglas.

El motor OCL clásico de Maven Central **no soporta comparaciones sobre
`EDate`**. La especificación se mantiene en OCL y la ejecución en Java, con un
test que impide la deriva. La decisión está razonada en
[ADR-002](docs/adr/ADR-002-motor-ocl.md).

### Regenerar la matriz de trazabilidad

Se regenera sola en cada build. Manualmente:

```powershell
.\mvnw.cmd -pl pms-generator -am process-classes
```

Resultado: [`pms-docs/trazabilidad.md`](pms-docs/trazabilidad.md).

La matriz conserva 67 invariantes y distingue la evidencia parcial de Sprint 5.
Su fuente es `GeneradorTrazabilidad.java`; el Markdown generado
no debe corregirse a mano.

## Decisiones de arquitectura

- [ADR-001 — Modelo Ecore dinámico durante el Sprint 0](docs/adr/ADR-001-modelo-ecore-dinamico.md)
- [ADR-002 — OCL normativo y validadores Java ejecutables](docs/adr/ADR-002-motor-ocl.md)
- [ADR-003 — PostgreSQL 16 nativo y la restricción `rh_sin_solape`](docs/adr/ADR-003-postgresql-y-exclusion.md)
- [ADR-004 — Ciclo explícito de reserva pendiente y confirmada](docs/adr/ADR-004-ciclo-pendiente-confirmada.md)

## Alcance y siguientes pasos

**Incluido:** S0–S4, S5.1–S5.3 y correcciones S5.4.1/S5.4.2, fases 0/A/B y
C-00–C-22. Están operativos confirmación,
RN-05/RN-06, estancia, folio, cobros simulados, check-out, comprobante interno,
housekeeping, perfil de huésped, usuarios/roles, bitácora y reportes. S4.1
registró backend 25/25, Angular 25/25 y 11 escenarios PostgreSQL distintos sin
omitidos. S4.2 registró backend 6/6, PostgreSQL 10/10 (`skipped=0`), modelo 5/5,
Angular 19/19 y build de 377.28 kB. S4.3 registró Playwright Chromium 4/4 y la
regresión separada `flujo-hotel` 1/1. M2 queda aprobado por el flujo operativo
de S3 + S4.

**Pendiente:** aceptación integral de Sprint 5 (Stripe TEST/webhook, SMTP/Mailpit
y Playwright S5); HU-07 drag-and-drop;
HU-18 precios diferenciados por fecha; HU-10/HU-22/HU-25; facturación fiscal;
historial de fuera de servicio; OTA, bloqueos y grupos/cupos. Los cobros de folio
siguen simulados, Stripe está limitado a TEST y el comprobante no tiene validez
fiscal. Este cierre documental no acepta integralmente Sprint 5.

El detalle de sprints, riesgos y criterios de M2-M4 está en el
[plan de build](pms-reservas-plan-build.md).

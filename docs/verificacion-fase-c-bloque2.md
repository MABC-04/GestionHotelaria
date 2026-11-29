# Verificación de Fase C — Bloque 2 (C-03–C-07)

- **Cierre:** 2026-11-29
- **Rama:** `master`
- **Estado del cierre:** validado sin crear commit
- **Resultado:** Bloque 2 terminado; **Fase C no terminada**

Este documento registra la evidencia aprobada de C-03–C-07. Cubre modelo,
persistencia, permisos y verificación. No atribuye a este bloque servicios,
endpoints, smoke REST, UI ni los trabajos C-08–C-24.

## Alcance validado

| Trabajo | Resultado | Evidencia principal |
|---|---|---|
| C-03 | Metamodelo actualizado sin cambiar sus 24 clases, 12 enums y 5 tipos; 19 permisos y relaciones reforzadas | `reservas.ecore`; `MetamodeloTest` |
| C-04 | Ocho invariantes nuevas, catálogo OCL/Java en 53 y pruebas focalizadas | `reservas.ocl`; `CatalogoInvariantes`; `FaseCModeloTest` |
| C-05 | Persistencia de estancia, folio, cargos y pagos | `V5__estancia_folio_cobros.sql`; `EstanciaFolioIT` |
| C-06 | Permisos operativos y rol LIMPIEZA sin usuarios ni credenciales | `V6__roles_permisos_operativos.sql`; `EstanciaFolioIT#permisosV6` |
| C-07 | Instalación V1–V6, actualización V4→V6 y regresión completa | `EstanciaFolioIT`; `ActualizacionV4V6IT`; reactor Maven |

V1–V4 permanecieron intactas. Tampoco cambiaron el frontend ni sus
dependencias, y el backend conserva acceso con `JdbcClient`, sin JPA/Hibernate.

## Decisiones MDD de C-03/C-04

- `Folio.estancia` es una referencia obligatoria y opuesta a
  `Estancia.folio`: el contrato es 1:1.
- Las excepciones de supervisor, habitación no lista y salida tardía son tres
  autorizaciones independientes. Cada una exige indicador, actor, fecha y
  motivo no vacío.
- `Cargo.operacionId` y `Pago.operacionId` son UUID obligatorios.
- RN-02 conserva sus fronteras exactas: llegada a la hora de check-in y salida a
  la hora de check-out no necesitan excepción; antes o después, respectivamente,
  sí la necesitan.
- RN-07 acepta una habitación `LIMPIA` o `INSPECCIONADA`; una excepción requiere
  evidencia completa. La estancia debe referirse además a una habitación de una
  línea de su propia reserva.
- `SUCIA` es una postcondición transaccional al confirmar el check-out. No es una
  condición que deba conservar para siempre una estancia histórica, porque
  limpieza puede cambiar legítimamente el estado después.

La especificación normativa sigue en `reservas.ocl` y su ejecución en
`CatalogoInvariantes.java`, conforme a ADR-002. `CatalogoOclTest` impide que
ambos catálogos diverjan.

### Catálogo de invariantes: 45 → 53

| Nueva invariante | Regla/caso | Garantía |
|---|---|---|
| `habitacionCorrespondeReserva` | RN-07 | la habitación de la estancia pertenece a una línea de esa reserva |
| `estadoEstanciaCoherente` | CU-06 | estancia activa/finalizada concuerda con reserva, habitación y folio |
| `saldoFolioConsistente` | CU-06 | saldo no negativo e igual a cargos menos pagos |
| `estadoFolioConsistente` | CU-06 | `ABIERTO`, `CERRADO` o `SALDO_PENDIENTE` concuerda con salida y saldo |
| `cargoPositivo` | CU-12 | monto de cargo estrictamente mayor que cero |
| `pagoPositivo` | CU-12 | monto de pago estrictamente mayor que cero |
| `pagoAuditado` | RN-12 | todo pago tiene bitácora correlacionada y monto canónico |
| `operacionesIdUnicasPorTipo` | CU-12 | `operacionId` no se repite dentro de cargos ni dentro de pagos del folio |

`FaseCModeloTest` también prueba el refuerzo de las invariantes existentes
`earlyCheckInRequiereAutorizacion`, `lateCheckOutRequiereAutorizacion` y
`habitacionLista`. El fixture histórico no se reescribió y continúa produciendo
exactamente dos violaciones.

### Trazabilidad breve

| RN/caso | Artefacto normativo | Garantía ejecutable | Endpoint/UI | Prueba |
|---|---|---|---|---|
| RN-01 | `reservas.ocl` + ADR-003 | `rh_sin_solape` de V1, rango `[)` | API/UI de reservas previa | `SinSolapamientoIT` (5), incluida carrera de 100 hilos |
| RN-02 | invariantes de check-in/out | catálogo Java y evidencia de las autorizaciones en V5 | pendiente C-08+ | `FaseCModeloTest#fronterasYAutorizacionesRn02`; `EstanciaFolioIT#fechasFolioYAutorizaciones` |
| RN-07 | `habitacionLista` y `habitacionCorrespondeReserva` | catálogo Java, FK compuestas y coherencia diferida de V5 | pendiente C-08+ | casos RN-07 de `FaseCModeloTest`; `EstanciaFolioIT` |
| RN-12 | `pagoAuditado` | trigger diferible que exige bitácora correlacionada | pendiente C-08+ | `FaseCModeloTest#pagoAuditado`; `EstanciaFolioIT#bitacoraDePagoDiferida` |
| CU-06 | invariantes de estancia y folio | restricciones y triggers diferibles de V5 | pendiente C-08+ | `FaseCModeloTest`; `EstanciaFolioIT#coherenciaDiferidaActivaYFinal` |
| CU-12 | invariantes de movimientos | checks, locks, unicidad y append-only de V5 | pendiente C-08+ | pruebas financieras, concurrentes y de inmutabilidad de `EstanciaFolioIT` |

## Modelo de datos V5

V5 crea:

- `estancia`, con FK a reserva, línea, habitación y propiedad;
- `folio`, único y obligatorio por estancia;
- `cargo` y `pago`, asociados al folio.

Las FK compuestas prueban que reserva y habitación pertenecen a la misma
propiedad y que la línea corresponde a esa reserva y habitación. Se garantiza
una sola estancia por reserva, una sola estancia activa por habitación y un
solo folio por estancia. Fechas, estados, montos, concepto, método y las tres
autorizaciones tienen restricciones explícitas.

Los triggers diferibles validan al `COMMIT` la coherencia entre estancia,
reserva, habitación y folio, lo que permite que check-in/check-out futuros
actualicen el agregado en cualquier orden dentro de una misma transacción. El
check-out exige que la habitación quede `SUCIA` en esa transición.

### Garantías financieras directas

- El folio inicia con saldo cero y su saldo no se modifica directamente.
- Insertar un cargo o pago bloquea la fila de folio y actualiza su saldo.
- No se admiten pagos superiores al saldo.
- Dos pagos concurrentes sobre el mismo saldo se serializan.
- Cargos y pagos son append-only: `UPDATE`/`DELETE` reciben `SQLState 55000`.
- Todo pago exige una bitácora correlacionada, comprobada al `COMMIT`.
- `UNIQUE (folio_id, operacion_id)` existe por separado en `cargo` y `pago`;
  reutilizar el UUID entre tipos está permitido.

## Permisos V6

El catálogo pasa de 16 a 19 permisos con:

- `ESTANCIA_LEER`;
- `FOLIO_LEER`;
- `ESTANCIA_EXCEPCION_AUTORIZAR`.

| Rol | Resultado validado |
|---|---|
| GERENTE | recibe los tres permisos nuevos; total 19 |
| RECEPCION | lectura de estancia/folio y `FOLIO_MODIFICAR`, sin autorización de excepción; total 10 |
| LIMPIEZA | nuevo rol con solo `HABITACION_ESTADO_CAMBIAR` |
| SISTEMA | conserva cero permisos |

V6 no crea usuarios ni credenciales. En particular, no crea un usuario de
LIMPIEZA.

## Autoridad de PostgreSQL y responsabilidades futuras

| PostgreSQL garantiza ahora | Backend C-08+ debe resolver |
|---|---|
| pertenencia, cardinalidades y unicidad activa | transacción completa de check-in/check-out |
| coherencia diferida de estados y postcondición `SUCIA` | mensajes de dominio y traducción HTTP |
| montos, saldo, sobrepago y estados financieros | autorización JWT antes de operar |
| movimientos append-only y auditoría de pago | construir el asiento de bitácora con el actor autenticado |
| rechazo de `operacionId` repetido por tipo (`23505`) | payload igual: éxito idempotente; payload diferente: `409` |
| serialización de movimientos de un folio | orden estable de locks para operaciones multi-folio/agregado |

Las FK de actor prueban identidad referencial, no autorización. Los permisos de
V6 son datos para la seguridad futura; no existen todavía servicios o endpoints
de estancia/folio que los apliquen.

## Instalación y actualización

### Instalación limpia

`EstanciaFolioIT#instalacionLimpiaCompleta` migró esquemas desechables desde
cero y comprobó exactamente V1–V6, las cuatro tablas y sus restricciones e
índices operativos.

### Actualización soportada

`ActualizacionV4V6IT`:

1. creó un esquema desechable y aplicó Flyway hasta V4;
2. insertó una reserva sentinela;
3. ejecutó las migraciones restantes;
4. comprobó versión final V6, conservación del sentinela, tablas nuevas y
   permisos;
5. eliminó el esquema.

No se modificó ni reutilizó una base existente.

## Resultado comprobado

Ejecución aprobada contra PostgreSQL 16.16 aislado:

| Suite | Resultado |
|---|---:|
| `MetamodeloTest` | 6/6 |
| `CatalogoOclTest` | 3/3 |
| `FaseCModeloTest` | 9/9 |
| `FixtureValidacionTest` | 3/3 |
| **Modelo** | **21/21** |
| Backend unitario | 17/17 |
| `ActualizacionV4V6IT` | 1/1 |
| `DisponibilidadIT` | 6/6 |
| `EstanciaFolioIT` | 9/9 |
| `SinSolapamientoIT` | 5/5 |
| `PropiedadIT` | 1/1 |
| `ReservaIT` | 19/19 |
| **Total IT** | **41/41** |

Failures: 0; errors: 0; skipped: 0; reactor completo: `BUILD SUCCESS`. La
regresión RN-01 de 100 hilos permaneció verde.

El generador ejecutado en `process-classes` terminó en `BUILD SUCCESS` y
regeneró automáticamente `pms-docs/trazabilidad.md` con 53 invariantes. Ese
archivo no se editó manualmente.

Angular no se ejecutó ni se modificó durante este bloque. Su última evidencia
válida sigue siendo 12/12 y build de producción de 303.33 kB, procedente del
cierre anterior; no se presenta como una ejecución de C-07.

## Defectos detectados y corregidos durante C-07

1. **Interbloqueo `40P01` en pagos concurrentes.** Los triggers de saldo
   ejecutados después del `INSERT` permitían un orden de locks conflictivo. Se
   movieron a `BEFORE INSERT`, de modo que el folio se bloquea antes de publicar
   el movimiento. La carrera validada termina con un pago aceptado y otro
   rechazado con `23514`; el saldo queda consistente.
2. **Semántica histórica de `SUCIA`.** Exigir ese estado a toda estancia
   finalizada impedía cambios posteriores legítimos de limpieza. La garantía se
   acotó al evento transaccional de check-out y se validó al `COMMIT`.

## Comandos reproducibles

Los valores entre `<...>` pertenecen a la sesión local. No deben escribirse
secretos en archivos ni en la documentación.

```powershell
$env:JAVA_HOME = '<ruta-a-jdk-21-o-superior>'
$env:PMS_TEST_DB_URL = 'jdbc:postgresql://<host>:<puerto>/postgres'
$env:PMS_DB_USER = '<usuario-pruebas-con-permisos-requeridos>'
$env:PMS_DB_PASSWORD = '<secreto-solo-en-la-sesion>'

# Reactor: modelo, backend unitario e IT.
.\mvnw.cmd -B verify

# Comprobaciones focalizadas opcionales.
.\mvnw.cmd -B -pl pms-model test
.\mvnw.cmd -B -pl pms-backend verify "-Dit.test=EstanciaFolioIT"
.\mvnw.cmd -B -pl pms-backend verify "-Dit.test=ActualizacionV4V6IT"

# Regeneración determinista; nunca editar el Markdown resultante a mano.
.\mvnw.cmd -pl pms-generator -am process-classes
git diff --exit-code -- pms-docs/trazabilidad.md
git diff --check
```

La URL de pruebas debe apuntar a la base administrativa `postgres`. Cada IT
crea y elimina un esquema `pms_it_<hex>`. El usuario necesita poder crear
esquemas y ejecutar `CREATE EXTENSION IF NOT EXISTS btree_gist` de V1. Para
afirmar que PostgreSQL se ejercitó, deben aparecer los 41 IT y `Skipped: 0`;
`BUILD SUCCESS` por sí solo no basta.

## Coherencia con ADR-004 y Bloque 1

Este bloque no cambia la decisión de ADR-004:

- la confirmación sigue siendo explícita e idempotente;
- RN-06 sigue separada del TTL de retención;
- la excepción temporal de confirmación sin retención continúa abierta;
- PostgreSQL conserva la autoridad de RN-01.

ADR-004 decía correctamente que C-00/C-01 no habilitaban estancia, folio ni
cobros. C-03–C-07 los habilitan únicamente en modelo y persistencia; no
reescriben el contrato de confirmación ni convierten V5 en una API operativa.
Los 19 casos de `ReservaIT` y las 17 pruebas unitarias del backend permanecieron
verdes, por lo que el Bloque 1 no sufrió regresión.

## Límites y siguiente bloque

- C-08–C-24 no se iniciaron.
- No hay servicios ni endpoints REST de estancia, folio, cargo o pago.
- No hubo smoke REST nuevo.
- No hay UI de Fase C ni Playwright para estos flujos.
- La semántica de idempotencia por payload corresponde al backend futuro.
- La retención con TTL de DEC-04/CU-02 sigue pendiente según ADR-004.
- No se ejecutó GitHub Actions; el workflow existente no constituye evidencia
  de una corrida remota.
- La Fase C completa solo podrá cerrarse cuando se satisfagan sus criterios
  globales, incluido el ciclo operativo desde la interfaz y el folio cuadrado.

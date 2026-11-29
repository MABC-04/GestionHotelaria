# Verificación de Fase C — Bloque 1 (C-00/C-01/C-02)

- **Cierre:** 2026-11-29
- **Rama:** `master`
- **Estado del cierre:** validado sin crear commit
- **Resultado:** Bloque 1 terminado; **Fase C no terminada**

Este documento registra la evidencia aprobada de C-00/C-01/C-02. No convierte
los bloques restantes en alcance realizado ni sustituye los tests que
referencia.

## Alcance validado

### C-00 — decisión y contrato

ADR-004 establece:

- confirmación explícita `PENDIENTE → CONFIRMADA`;
- permiso `RESERVA_CONFIRMAR` (el enum pasa a 16 permisos);
- garantía `TARJETA`, `DEPOSITO` o `EMPRESA` autorizada;
- confirmación idempotente de una reserva ya `CONFIRMADA`;
- RN-06 y el TTL de retención como conceptos separados;
- cancelación únicamente desde `PENDIENTE` o `CONFIRMADA`.

La confirmación sin retención es una excepción temporal documentada. No se
declara implementado el contrato completo de retención de DEC-04/CU-02.

### C-01 — confirmación

`POST /api/reservas/{id}/confirmar` no recibe body. Con permiso, garantía
autorizada y fecha válida, bloquea la reserva y realiza la transición con una
entrada de bitácora. Una segunda confirmación devuelve `200` sin nueva
mutación. Devuelven conflicto `409`:

- `SIN_GARANTIA`;
- estados distintos de `PENDIENTE`/`CONFIRMADA`;
- una entrada anterior a la fecha operativa.

La prueba concurrente ejecuta dos confirmaciones y comprueba una sola
transición auditable.

### C-02 — expiración y cancelación

- Para `SIN_GARANTIA`, el deadline combina `fechaEntrada` con la hora límite y
  zona horaria de la propiedad, y se recalcula al modificar la reserva.
- El tiempo se obtiene de un `Clock` inyectable.
- Un job cada minuto procesa lotes con `FOR UPDATE SKIP LOCKED`, registra al
  actor técnico `SISTEMA`, cambia a `EXPIRADA` y es idempotente.
- La cancelación admite `PENDIENTE` y `CONFIRMADA`; otros estados producen
  `409`.
- RN-05 cobra el porcentaje total para `NO_REEMBOLSABLE`; las demás políticas
  conservan el umbral calculado en hora local y el cargo de primera noche.

## Decisiones y artefactos

| Decisión o garantía | Artefacto ejecutable | Prueba o evidencia |
|---|---|---|
| Contrato C-00 y desviación temporal | `docs/adr/ADR-004-ciclo-pendiente-confirmada.md` | decisión aceptada |
| Permiso `RESERVA_CONFIRMAR` | `pms-model/src/main/resources/model/reservas.ecore` | `MetamodeloTest`; `ReservaIT#permisosConfirmacionYActorSistema` |
| Endpoint sin body y traducción HTTP | `ReservaController`, `GlobalExceptionHandler` | `ReservaControllerTest` (3 casos) |
| Lock, transición, garantía, fecha operativa y bitácora | `ReservaService#confirmar` | casos C-01 de `ReservaIT` |
| Deadline en zona de propiedad y `Clock` | `ReservaService`; `RelojConfig` | `ReservaIT#modificarRecalculaDeadlineSinGarantia` y fronteras RN-06 |
| Job periódico y lote concurrente | `ExpiracionReservasJob`; `ReservaService#expirarSinGarantiaVencidas` | `ExpiracionReservasJobTest`; `ReservaIT#expirarEnFronterasEIdempotencia` |
| Cancelación y cargo RN-05 | `ReservaService#cancelar` | casos de cancelación de `ReservaIT` |
| Dependencia técnica mínima | `V4__permiso_confirmacion_y_actor_sistema.sql` | Flyway desde cero, prueba V1→V4 y `ReservaIT` |
| IT obligatorios en CI | `.github/workflows/ci.yml` | gate posterior a `mvn verify` sobre XML Failsafe |

### Trazabilidad breve por regla

| RN/decisión | Artefacto normativo | Garantía ejecutable | Endpoint/UI | Prueba |
|---|---|---|---|---|
| RN-01 | `reservas.ocl` + ADR-003 | `rh_sin_solape` en V1 | API de reservas; UI B | `SinSolapamientoIT` (5), incluida carrera 1/99 y `23P01` |
| RN-05 | invariantes `flexible`, `moderada`, `noReembolsable`, `cargoCancelacionConforme` | `ReservaService#cancelar` | `POST /api/reservas/{id}/cancelar`; UI B | cancelación de `ReservaIT`, incluido total no reembolsable |
| RN-06 | invariantes `sinGarantiaTieneHoraLimite`, `expiradaSoloSinGarantia`, `confirmadaRequiereGarantia` + ADR-004 | deadline y expiración en `ReservaService` | confirmación por API; sin UI C | fronteras, modificación e idempotencia en `ReservaIT` |
| C-01 | ADR-004 | lock, permiso y bitácora | `POST /api/reservas/{id}/confirmar`; sin UI | `ReservaControllerTest` y casos C-01 de `ReservaIT` |

## Resultado comprobado

### Reactor y PostgreSQL

Ejecución aprobada con JDK 23, compilación `--release 21`, y PostgreSQL 16.16
aislado:

| Suite | Resultado |
|---|---:|
| Modelo | 10/10 |
| Backend unitario | 17/17 |
| `DisponibilidadIT` | 6/6 |
| `SinSolapamientoIT` | 5/5 |
| `PropiedadIT` | 1/1 |
| `ReservaIT` | 19/19 |
| **Total IT** | **31/31** |

Failures: 0; errors: 0; skipped: 0; resultado del reactor: `BUILD SUCCESS`.
La carrera de `SinSolapamientoIT` conservó el resultado 1/99 y el rechazo
autoritativo `SQLState 23P01`.

Flyway validó y aplicó V1–V4 desde cero en esquemas desechables.

### Actualización V1→V4

Se creó la base aislada temporal `pms_upgrade` dentro del clúster desechable y
se aplicaron V1, V2, V3 y V4 en ese orden. Cada SQL terminó correctamente. Se
comprobó:

- GERENTE y RECEPCION contienen `RESERVA_CONFIRMAR`;
- SISTEMA no contiene ese permiso;
- `sistema_job` está inactivo;
- el rol SISTEMA tiene cardinalidad de permisos 0.

Después se eliminó `pms_upgrade`. No se tocaron bases existentes.

### Frontend

- 8 archivos y 12 tests pasaron.
- El build de producción terminó correctamente.
- Bundle inicial: 303.33 kB; estimado transferido: 82.11 kB.
- Salida: `dist/pms-frontend`.

PowerShell observó código de salida 1 únicamente porque un aviso npm se escribió
en `stderr`; los logs de test y build demuestran éxito. No se interpreta ese
código aislado como fallo del frontend.

### Trazabilidad y limpieza

`.\mvnw.cmd -pl pms-generator -am process-classes` terminó en `BUILD SUCCESS`,
generó 45 invariantes y no dejó cambios en
`pms-docs/trazabilidad.md`. `git diff --check` quedó limpio.

## Comandos reproducibles

Los valores entre `<...>` son variables del entorno local. No deben
versionarse secretos.

### Reactor y frontend

```powershell
$env:JAVA_HOME = '<ruta-a-jdk-21-o-superior>'
$env:PMS_TEST_DB_URL = 'jdbc:postgresql://<host>:<puerto>/postgres'
$env:PMS_DB_USER = '<usuario-pruebas>'
$env:PMS_DB_PASSWORD = '<secreto-en-la-sesion>'

.\mvnw.cmd -B verify
.\mvnw.cmd -pl pms-generator -am process-classes
git diff --exit-code -- pms-docs/trazabilidad.md
git diff --check

Push-Location pms-frontend
npm.cmd ci
npm.cmd test -- --watch=false
npm.cmd run build
Pop-Location
```

Para afirmar que PostgreSQL fue ejercitado, el log debe mostrar las 31 pruebas
IT y `Skipped: 0`; `BUILD SUCCESS` sin esos reportes no basta.

### Clúster PostgreSQL desechable y aislado

El modo `trust` solo es admisible para este clúster temporal, ligado
exclusivamente a `127.0.0.1` y al puerto dedicado `55432`. No debe usarse en una
interfaz de red, una base compartida ni producción.

```powershell
$PgBin = '<directorio-bin-de-postgresql-16>'
$Datos = Join-Path $env:TEMP 'pms-pg16-desechable'
$UsuarioLocal = '<usuario-local-del-cluster>'

& "$PgBin\initdb.exe" -D $Datos -A trust -U $UsuarioLocal
Add-Content (Join-Path $Datos 'postgresql.conf') "listen_addresses = '127.0.0.1'"
Add-Content (Join-Path $Datos 'postgresql.conf') "port = 55432"
& "$PgBin\pg_ctl.exe" -D $Datos -l (Join-Path $Datos 'postgresql.log') start

$env:PMS_TEST_DB_URL = 'jdbc:postgresql://127.0.0.1:55432/postgres'
$env:PMS_DB_USER = $UsuarioLocal
$env:PMS_DB_PASSWORD = '<valor-solo-para-la-sesion-desechable>'
.\mvnw.cmd -B verify

& "$PgBin\pg_ctl.exe" -D $Datos stop
Remove-Item -Recurse -Force $Datos
```

### Comprobación manual de actualización en la base aislada

Ejecutar únicamente contra el puerto `55432` del clúster anterior:

```powershell
$Migraciones = 'pms-backend\src\main\resources\db\migration'
& "$PgBin\createdb.exe" -h 127.0.0.1 -p 55432 -U $UsuarioLocal pms_upgrade

Get-ChildItem $Migraciones -Filter 'V*.sql' |
  Sort-Object Name |
  ForEach-Object {
    & "$PgBin\psql.exe" -X -v ON_ERROR_STOP=1 -h 127.0.0.1 -p 55432 `
      -U $UsuarioLocal -d pms_upgrade -f $_.FullName
    if ($LASTEXITCODE -ne 0) { throw "Falló $($_.Name)" }
  }

& "$PgBin\psql.exe" -X -v ON_ERROR_STOP=1 -h 127.0.0.1 -p 55432 `
  -U $UsuarioLocal -d pms_upgrade -c @'
SELECT nombre, 'RESERVA_CONFIRMAR' = ANY(permisos) AS puede_confirmar
  FROM rol
 WHERE nombre IN ('GERENTE', 'RECEPCION', 'SISTEMA')
 ORDER BY nombre;
SELECT u.nombre_usuario, u.activo, cardinality(r.permisos) AS permisos
  FROM usuario u JOIN rol r ON r.id = u.rol_id
 WHERE u.nombre_usuario = 'sistema_job';
'@

& "$PgBin\dropdb.exe" -h 127.0.0.1 -p 55432 -U $UsuarioLocal pms_upgrade
```

La comprobación aprobada produjo `true` para GERENTE/RECEPCION, `false` para
SISTEMA, y `activo = false`, `permisos = 0` para `sistema_job`.

## Gate de CI

Después de `mvn verify`, el workflow suma los atributos `tests` y `skipped` de
`pms-backend/target/failsafe-reports/TEST-*.xml`. Falla si:

1. no existe ningún reporte;
2. el total de tests es 0; o
3. algún IT aparece omitido.

Así se evita aceptar un reactor verde cuando PostgreSQL no estuvo disponible.
El workflow está escrito; este cierre no aporta una ejecución nueva en GitHub.

## Límites, desviaciones y pendientes antes del Bloque 2

- No hubo smoke HTTP real nuevo; no se atribuye a este cierre evidencia de red.
- La confirmación funciona temporalmente sin retención. Debe implementarse o
  sucederse formalmente la excepción de ADR-004 antes de cerrar el flujo con
  TTL.
- C-03–C-24 siguen fuera.
- Estancia, folio, cargos, pagos, check-in/check-out y cambios de estado de
  habitación siguen fuera.
- No existe UI de Fase C ni cobertura Playwright de este bloque.
- El actor `SISTEMA` es una dependencia técnica inactiva y sin permisos, no una
  cuenta operativa ni una credencial reutilizable.
- Las cuentas seed de demostración no son una recomendación de seguridad para
  ningún despliegue.

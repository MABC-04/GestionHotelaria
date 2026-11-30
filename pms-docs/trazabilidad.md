# Matriz de trazabilidad

> Documento **generado automáticamente** por `pms-generator` en la fase `process-classes`. No editar a mano.
> Regenerar con `./mvnw.cmd -pl pms-generator -am process-classes`.

- **Versión:** 0.1.0-SNAPSHOT (S5.2; Fase C continúa abierta)
- **Estado:** C-01–C-22 y D0.1–D0.2 implementados; Sprint 4 aceptado (HU-09, HU-26, HU-27 y HU-30) y M2 aprobado; HU-07 cubierta solo para consulta (movimiento/drag-and-drop pendiente); S5.1 cerrado; S5.2 cerrado: backend público, pagos TEST, pre-registro, notificaciones y no-show validados con pruebas focalizadas y gate PostgreSQL 16.16 de 47/47 sin omitidos; C-23/C-24 pendientes manuales; Fase C continúa abierta
- **Metamodelo:** `reservas.ecore` (30 clases, 17 enumeraciones, 5 tipos de dato)
- **Especificación:** `reservas.ocl` (67 invariantes en 21 contextos)
- **Implementación:** `CatalogoInvariantes` (67 validadores Java)
- **Persistencia:** migraciones Flyway `V1`–`V10` (`V5__estancia_folio_cobros.sql`, `V6__roles_permisos_operativos.sql`, `V7__retenciones_por_habitacion.sql`, `V8__tarifas_y_precios.sql`, `V9__preferencias_huesped.sql`, `V10__pagos_publicos_y_no_show.sql`)

## Resumen de enforcement

| Mecanismo | Invariantes | Cobertura |
|---|---:|---:|
| Modelo (validador Java) | 67 | 100 % |
| Base de datos (CHECK, UNIQUE, EXCLUDE, trigger) | 42 | 63 % |
| Prueba automatizada | 43 | 64 % |

> El invariante OCL **nunca** es el mecanismo de concurrencia. PostgreSQL resuelve las carreras con `rh_sin_solape` y, para retenciones, con el bloqueo de habitación de `validar_retencion_inventario` y `proteger_linea_con_retenciones`; se demuestra en `SinSolapamientoIT#concurrenciaCienHilos` y en las carreras de `RetencionInventarioIT`.

## Distribución por regla de negocio

| Regla | Invariantes |
|---|---:|
| CU-06 | 3 |
| CU-12 | 3 |
| DEC-04 | 5 |
| HU-02 | 5 |
| HU-02/HU-05 | 1 |
| HU-02/HU-23 | 1 |
| HU-23 | 1 |
| HU-24 | 1 |
| RN-01 | 1 |
| RN-01b | 1 |
| RN-02 | 3 |
| RN-03 | 1 |
| RN-04 | 6 |
| RN-05 | 4 |
| RN-06 | 3 |
| RN-07 | 3 |
| RN-08 | 3 |
| RN-09 | 2 |
| RN-10 | 3 |
| RN-11 | 2 |
| RN-12 | 3 |
| RN-13 | 1 |
| RN-14 | 2 |
| RN-15 | 3 |
| §4.2 (núcleo) | 6 |

## Evidencia implementada

| Hitos | Requisitos | Implementación | Pruebas existentes |
|---|---|---|---|
| C-01 | RN-06; contrato `Reserva::confirmar` | `ReservaController`, `ReservaService#confirmar` | `ReservaControllerTest`; casos de confirmación de `ReservaIT` |
| C-02 | RN-05, RN-06 | `ExpiracionReservasJob`; cancelación y expiración en `ReservaService` | `ExpiracionReservasJobTest`; `ReservaIT#expirarEnFronterasEIdempotencia`, `#cancelacionConCargo`, `#cancelacionNoReembolsable` |
| C-03–C-07 | RN-02, RN-07, RN-12; CU-06, CU-12 | modelo MDD de estancia/folio; Flyway V5–V6; 19 permisos | `FaseCModeloTest`; `EstanciaFolioIT`; `ActualizacionV4V6IT` |
| C-08–C-13 | CU-05, CU-06, CU-12; RN-02, RN-07, RN-12; HU-14/HU-15 | `EstanciaController`, `EstanciaService`, `FolioController`, `FolioService`, `LimpiezaController`, `LimpiezaService` | `OperacionHotelIT` (check-in/out, folio, idempotencia, concurrencia y housekeeping) |
| C-14–C-17 | operación UI de C-01 y C-08–C-13 | `reserva-detalle`, `estancias`, `limpieza`; servicios de estancia, folio y limpieza | `reserva-detalle.component.spec.ts`, `estancia-detalle.component.spec.ts`, `limpieza.component.spec.ts`, `operaciones-http.spec.ts` |
| C-18–C-20 | aceptación operativa; HU-15 | flujo integrado y actualización periódica de housekeeping | `flujo-hotel.spec.ts`; `estancia-detalle.component.spec.ts` |
| D0.1 | DEC-04; CU-02; HU-06 | modelo MDD de retención por habitación; Flyway V7; serialización conjunta de reserva y retención | `RetencionInventarioTest`; `RetencionInventarioIT`; `ReservaIT#confirmarGarantiasAutorizadas`, `#confirmarEsIdempotente`, `#confirmarRetencionVencidaPersisteExpiracion` |
| D0.2 | HU-07 (consulta; movimiento/drag-and-drop pendiente); HU-18 | `GET /api/calendario` y UI 7/14/30 con navegación, filtros, rangos `[)`, reservas `PENDIENTE`/`CONFIRMADA`/`EN_CASA` y retenciones vigentes deduplicadas, fecha/zona operativa y sin PII; tarifas GET lista/detalle, POST/PATCH/estado y UI con `TARIFA_MODIFICAR`, bitácora e históricos; Flyway V8 (`tarifa_activa_sin_solape`, `precio_noche_monto_positivo` y triggers de vigencia/precios) | `CalendarioControllerTest`, `CalendarioServiceTest`, `CalendarioIT`; `TarifaControllerTest`, `InventarioServiceTest`, `InventarioServiceIT`, `TarifasPreciosIT`; `calendario.component.spec.ts`, `calendario.service.spec.ts`, `tarifas.component.spec.ts`, `tarifa.service.spec.ts` (gates: backend 13/13; Angular 9/9 + build; PostgreSQL 13 escenarios/0 omitidos; subset V8 4/4) |
| S4.1 | HU-26 | JWT de identidad con permisos recargados desde PostgreSQL; administración de usuarios/roles; anti-escalación; protección de último administrador y `SISTEMA` | backend 25/25; Angular 25/25; PostgreSQL 11 escenarios distintos/0 omitidos |
| S4.2 | HU-09; HU-27; HU-30; RN-12; RN-15 | perfil e historial de estancias, notas/preferencias y Flyway V9; bitácora paginada y redactada; indicadores por habitaciones-noche reales/proyectadas | backend 6/6; PostgreSQL 10/10 (`skipped=0`); modelo 5/5; Angular 19/19 |
| S4.3 / M2 | HU-09; HU-26; HU-27; HU-30 | aceptación integral de Sprint 4 y regresión del flujo operativo S3 | `sprint4.spec.ts` 4/4; `flujo-hotel.spec.ts` 1/1 (Chromium) |
| S5.1 | HU-02; HU-19; HU-23; HU-24; CU-19/RN-08 | modelo MDD de pagos, credenciales, pre-registro, outbox y no-show; contratos `/api/publico`; Flyway V10 | `S51ModeloTest`; `PagosPublicosNoShowIT`; `ActualizacionV9V10IT` |
| S5.2 | HU-02; HU-19; HU-23; HU-24; CU-19/RN-08 | backend público con credenciales separadas de JWT; Stripe Checkout TEST confirmado solo por webhook; pre-registro, outbox SMTP, recordatorios, compensaciones durables, no-show y límites antiabuso | backend focalizado 21/21; `S52BackendIT` 6/6; regresión PostgreSQL 47/47 sin omitidos |

## Matriz completa

| Regla | Invariante | Contexto | Modelo | Base de datos | Prueba |
|---|---|---|:---:|---|:---:|
| RN-01 | `sinSolapamientoEnHabitacion` | `ReservaHabitacion` | ✅ | `rh_sin_solape` (EXCLUDE gist) | `SinSolapamientoIT#rechazaSolapamiento`, `#concurrenciaCienHilos`; `FixtureValidacionTest` |
| RN-01b | `bloqueoNoSolapaReserva` | `BloqueoHabitacion` | ✅ | — | — |
| RN-02 | `horasEstandar` | `Propiedad` | ✅ | `propiedad_horas_estandar` | — |
| RN-02 | `lateCheckOutRequiereAutorizacion` | `Estancia` | ✅ | — | `FaseCModeloTest#fronterasYAutorizacionesRn02`; `OperacionHotelIT#checkOutNormalSaldoPendienteYTardio` |
| RN-02 | `earlyCheckInRequiereAutorizacion` | `Estancia` | ✅ | — | `FaseCModeloTest#fronterasYAutorizacionesRn02`; `OperacionHotelIT#checkInExcepcionalConEvidenciaY403` |
| RN-03 | `datosMinimos` | `Reserva` | ✅ | `NOT NULL` + `reserva_fechas` | — |
| RN-04 | `todasLasNochesTienenPrecio` | `ReservaHabitacion` | ✅ | — | — |
| RN-04 | `tarifaVigente` | `ReservaHabitacion` | ✅ | — | — |
| RN-04 | `estanciaMinimaCumplida` | `ReservaHabitacion` | ✅ | — | — |
| RN-04 | `estanciaMaximaCumplida` | `ReservaHabitacion` | ✅ | — | — |
| RN-04 | `cierreDeLlegada` | `ReservaHabitacion` | ✅ | — | — |
| RN-04 | `cierreDeSalida` | `ReservaHabitacion` | ✅ | `tarifa.cierre_salida_dias` CHECK (V10) + servicios interno y público | `S51ModeloTest`; `S52BackendIT` |
| RN-05 | `flexible` | `PoliticaCancelacion` | ✅ | `politica_flexible` | — |
| RN-05 | `moderada` | `PoliticaCancelacion` | ✅ | `politica_moderada` | `ReservaIT#cancelacionConCargo` |
| RN-05 | `noReembolsable` | `PoliticaCancelacion` | ✅ | `politica_no_reembolsable` | `ReservaIT#cancelacionNoReembolsable` |
| RN-05 | `cargoCancelacionConforme` | `Reserva` | ✅ | — | `ReservaIT#cancelacionConCargo`, `#cancelacionNoReembolsable` |
| RN-06 | `sinGarantiaTieneHoraLimite` | `Reserva` | ✅ | — | `ReservaIT#sinGarantiaFijaHoraLimite`, `#modificarRecalculaDeadlineSinGarantia` |
| RN-06 | `expiradaSoloSinGarantia` | `Reserva` | ✅ | — | `ReservaIT#expirarEnFronterasEIdempotencia` |
| RN-06 | `confirmadaRequiereGarantia` | `Reserva` | ✅ | — | `ReservaIT#confirmarGarantiasAutorizadas`, `#confirmarRechazaPermisoYGarantia` |
| RN-07 | `habitacionLista` | `Estancia` | ✅ | — | `FaseCModeloTest#habitacionLista`; `OperacionHotelIT#checkInFelizYDuplicadoAtomico`, `#checkInExcepcionalConEvidenciaY403` |
| RN-07 | `habitacionNoBloqueada` | `Estancia` | ✅ | — | `OperacionHotelIT#checkInNuncaAdmiteHabitacionFueraDeServicio` |
| RN-08 | `noShowTrasHoraLimite` | `Reserva` | ✅ | `validar_y_aplicar_no_show` (V10) | `S51ModeloTest`; `PagosPublicosNoShowIT`; `S52BackendIT` |
| RN-08 | `noShowConCargo` | `Reserva` | ✅ | `validar_y_aplicar_no_show` + pagos netos (V10) | `S51ModeloTest`; `PagosPublicosNoShowIT`; `S52BackendIT` |
| RN-08 | `noShowOperacionIdempotente` | `Reserva` | ✅ | `registrar_no_show` + UNIQUE de operación (V10) | `S51ModeloTest`; `PagosPublicosNoShowIT`; `S52BackendIT` |
| RN-09 | `descuentoAprobado` | `Reserva` | ✅ | — | `FixtureValidacionTest` (violación esperada) |
| RN-09 | `descuentoEnRango` | `Reserva` | ✅ | `descuento_porcentaje` CHECK 0..100 | — |
| RN-10 | `minimoHabitaciones` | `BloqueoGrupo` | ✅ | — | — |
| RN-10 | `cutoffValido` | `GrupoReserva` | ✅ | — | — |
| RN-10 | `vencidoLiberaInventario` | `GrupoReserva` | ✅ | — | — |
| RN-11 | `cierreNoRetrocede` | `Propiedad` | ✅ | — | — |
| RN-11 | `noModificableTrasCierre` | `Reserva` | ✅ | — | — |
| RN-12 | `entradaCompleta` | `Bitacora` | ✅ | `bitacora_cambio_real` + trigger | `AdministracionIT#bitacoraRegistraCambioDePermisos` |
| RN-12 | `modificacionesAuditadas` | `Reserva` | ✅ | trigger append-only (parcial) | `ReservaIT#modificarRecalcula` |
| RN-13 | `fueraDeServicioSinReservasActivas` | `Habitacion` | ✅ | — | — |
| RN-14 | `overbookingControlado` | `Propiedad` | ✅ | `propiedad_overbooking` (parcial) | — |
| RN-14 | `overbookingDesactivadoPorDefecto` | `Propiedad` | ✅ | `propiedad_overbooking` | — |
| RN-15 | `consentimientoAntesDeTratar` | `Huesped` | ✅ | `huesped_consentimiento` | `HuespedIT#consentimientoAntesDeTratar`; `PrivacidadHuespedTest` |
| RN-15 | `derechoDeSupresion` | `Huesped` | ✅ | `huesped_supresion` (notas y preferencias, V9) | `HuespedIT#consentimientoAntesDeTratar`; `PrivacidadHuespedTest` |
| RN-15 | `correoValido` | `Huesped` | ✅ | `huesped_correo` | `HuespedIT#consentimientoAntesDeTratar` |
| §4.2 | `fechasCoherentes` | `Reserva` | ✅ | `reserva_fechas` | — |
| §4.2 | `codigoConfirmacionUnico` | `Reserva` | ✅ | `codigo_confirmacion` UNIQUE | — |
| §4.2 | `fechasDentroDeReserva` | `ReservaHabitacion` | ✅ | — | — |
| §4.2 | `tipoHabitacionCoherente` | `ReservaHabitacion` | ✅ | — | — |
| DEC-04 | `ttlDiezMinutos` | `RetencionInventario` | ✅ | `retencion_ttl` | `RetencionInventarioTest#ttlExacto`; `RetencionInventarioIT#creaConTtlExactoEIdempotenciaPorToken` |
| DEC-04 | `fechasRetencionCoherentes` | `RetencionInventario` | ✅ | `retencion_fechas` | `RetencionInventarioTest#fechasCoherentes`; `RetencionInventarioIT` (V7) |
| DEC-04 | `habitacionRetenidaCoherente` | `RetencionInventario` | ✅ | `retencion_habitacion_tipo_fk` + `retencion_cantidad_unitaria` (V7) | `RetencionInventarioTest#habitacionConcretaYTipoCoherente`; `RetencionInventarioIT#carreraReservaRetencion` |
| DEC-04 | `estadoRetencionCoherente` | `RetencionInventario` | ✅ | `retencion_consumo_estado` + `trg_retencion_validar` (V7) | `RetencionInventarioTest#consumoTrazable`, `#estadosNoConsumidos`; `RetencionInventarioIT#liberaYConsumeIdempotentemente`, `#lineaPropiaAdmitidaYBypassIncompatibleRechazado`, `#transicionesDeReservaGobiernanRetencion` |
| DEC-04 | `expiradaNoConsumible` | `RetencionInventario` | ✅ | `retencion_expirada` + `retencion_consumo_estado` (V7) | `RetencionInventarioTest#estadosNoConsumidos`; `RetencionInventarioIT#vencimientoEfectivoYJobAtomico`, `#confirmarVencidaExpiraReservaSinConfirmacionParcial`; `ReservaIT#confirmarRetencionVencidaPersisteExpiracion` |
| §4.2 | `totalConsistente` | `Reserva` | ✅ | — | — |
| §4.2 | `capacidadRespetada` | `ReservaHabitacion` | ✅ | — | — |
| RN-07 | `habitacionCorrespondeReserva` | `Estancia` | ✅ | `estancia_linea_reserva_fk` (FK compuesta, V5) | `FaseCModeloTest#habitacionCorrespondeReserva`; `EstanciaFolioIT#pertenenciaYUnicidadDeEstancia`; `OperacionHotelIT#checkInPrecondicionesAtomicas` |
| CU-06 | `estadoEstanciaCoherente` | `Estancia` | ✅ | `ctr_estancia_coherencia` + `ctr_checkout_habitacion_sucia` (transición check-out, V5) | `FaseCModeloTest#estadoEstanciaCoherente`; `EstanciaFolioIT#coherenciaDiferidaActivaYFinal`; `OperacionHotelIT#checkInFelizYDuplicadoAtomico`, `#checkOutNormalSaldoPendienteYTardio` |
| CU-06 | `saldoFolioConsistente` | `Folio` | ✅ | triggers de saldo con bloqueo de folio (`trg_cargo_actualizar_folio`, `trg_pago_actualizar_folio`, V5) | `FaseCModeloTest#saldoFolioConsistente`; `EstanciaFolioIT#reglasFinancieras`, `#sobrepagoConcurrente`; `OperacionHotelIT#movimientosIdempotentesYAtomicos`, `#carreraMismoOperacionId` |
| CU-06 | `estadoFolioConsistente` | `Folio` | ✅ | `folio_estado_ck` + `ctr_folio_coherencia` (V5) | `FaseCModeloTest#estadoFolioConsistente`; `EstanciaFolioIT#coherenciaDiferidaActivaYFinal`, `#reglasFinancieras`; `OperacionHotelIT#checkOutNormalSaldoPendienteYTardio` |
| CU-12 | `cargoPositivo` | `Cargo` | ✅ | `cargo_monto_positivo_ck` (V5) | `FaseCModeloTest#movimientosPositivos`; `EstanciaFolioIT#reglasFinancieras` |
| CU-12 | `pagoPositivo` | `Pago` | ✅ | `pago_monto_positivo_ck` (V5) | `FaseCModeloTest#movimientosPositivos`; `EstanciaFolioIT#reglasFinancieras` |
| RN-12 | `pagoAuditado` | `Pago` | ✅ | `ctr_pago_bitacora` (V5) | `FaseCModeloTest#pagoAuditado`; `EstanciaFolioIT#bitacoraDePagoDiferida`; `OperacionHotelIT#movimientosIdempotentesYAtomicos` |
| CU-12 | `operacionesIdUnicasPorTipo` | `Folio` | ✅ | `cargo_folio_operacion_uk` + `pago_folio_operacion_uk` (V5) | `FaseCModeloTest#operacionesIdUnicasPorTipo`; `EstanciaFolioIT#idempotenciaEInmutabilidad`; `OperacionHotelIT#movimientosIdempotentesYAtomicos`, `#carreraMismoOperacionId` |
| HU-02 | `transaccionPagoCoherente` | `TransaccionPago` | ✅ | CHECK/UNIQUE + `validar_transaccion_pago` (V10) | `S51ModeloTest`; `PagosPublicosNoShowIT`; `S52BackendIT` |
| HU-02 | `monedaPagoPropiedad` | `TransaccionPago` | ✅ | `validar_transaccion_pago` (V10) | `S51ModeloTest`; `PagosPublicosNoShowIT`; `S52BackendIT` |
| HU-02 | `eventoPagoUnico` | `EventoPago` | ✅ | `evento_proveedor_referencia_uk` (V10) | `S51ModeloTest`; `PagosPublicosNoShowIT`; `S52BackendIT` |
| HU-02 | `ultimoEventoPagoVigente` | `TransaccionPago` | ✅ | `aplicar_evento_proveedor_pago` (V10) | `S51ModeloTest`; `PagosPublicosNoShowIT`; `S52BackendIT` |
| HU-02/HU-05 | `reembolsoTransaccionCoherente` | `TransaccionPago` | ✅ | `transaccion_reembolso_ck` (V10) | `S51ModeloTest`; `PagosPublicosNoShowIT`; `S52BackendIT` |
| HU-02 | `operacionPagoDurable` | `OperacionPago` | ✅ | CHECK/UNIQUE de `operacion_pago` (V10) | `S51ModeloTest`; `PagosPublicosNoShowIT`; `S52BackendIT` |
| HU-23 | `preRegistroSoloReservaConfirmada` | `PreRegistro` | ✅ | `validar_pre_registro` (V10) | `S51ModeloTest`; `PagosPublicosNoShowIT`; `S52BackendIT` |
| HU-02/HU-23 | `credencialPublicaSegura` | `CredencialPublica` | ✅ | CHECK/UNIQUE + `validar_credencial_publica` (V10) | `S51ModeloTest`; `PagosPublicosNoShowIT`; `S52BackendIT` |
| HU-24 | `outboxNotificacionDeduplicable` | `Notificacion` | ✅ | UNIQUE de outbox SMTP (V10) | `S51ModeloTest`; `PagosPublicosNoShowIT`; `S52BackendIT` |

## Brechas declaradas

Una brecha no es un olvido: es una decisión de alcance. Las invariantes sin mecanismo en base de datos se validan en el modelo y en el servicio; las que no tienen prueba todavía son deuda técnica registrada para los sprints siguientes.

- **Sin refuerzo en base de datos (25):** `bloqueoNoSolapaReserva`, `lateCheckOutRequiereAutorizacion`, `earlyCheckInRequiereAutorizacion`, `todasLasNochesTienenPrecio`, `tarifaVigente`, `estanciaMinimaCumplida`, `estanciaMaximaCumplida`, `cierreDeLlegada`, `cargoCancelacionConforme`, `sinGarantiaTieneHoraLimite`, `expiradaSoloSinGarantia`, `confirmadaRequiereGarantia`, `habitacionLista`, `habitacionNoBloqueada`, `descuentoAprobado`, `minimoHabitaciones`, `cutoffValido`, `vencidoLiberaInventario`, `cierreNoRetrocede`, `noModificableTrasCierre`, `fueraDeServicioSinReservasActivas`, `fechasDentroDeReserva`, `tipoHabitacionCoherente`, `totalConsistente`, `capacidadRespetada`
- **Sin prueba automatizada (24):** `bloqueoNoSolapaReserva`, `horasEstandar`, `datosMinimos`, `todasLasNochesTienenPrecio`, `tarifaVigente`, `estanciaMinimaCumplida`, `estanciaMaximaCumplida`, `cierreDeLlegada`, `flexible`, `descuentoEnRango`, `minimoHabitaciones`, `cutoffValido`, `vencidoLiberaInventario`, `cierreNoRetrocede`, `noModificableTrasCierre`, `fueraDeServicioSinReservasActivas`, `overbookingControlado`, `overbookingDesactivadoPorDefecto`, `fechasCoherentes`, `codigoConfirmacionUnico`, `fechasDentroDeReserva`, `tipoHabitacionCoherente`, `totalConsistente`, `capacidadRespetada`

## Contratos que sostienen esta matriz

1. `CatalogoOclTest` — cada invariante del OCL tiene implementación y viceversa.
2. `FixtureValidacionTest` — el fixture produce exactamente 2 violaciones (`sinSolapamientoEnHabitacion`, `descuentoAprobado`).
3. `FaseCModeloTest` — cubre las autorizaciones reforzadas y las 8 invariantes de estancia, folio, cargos y pagos.
4. `SinSolapamientoIT` — PostgreSQL aplica el esquema y rechaza solapamientos con `SQLState 23P01`, incluso con 100 hilos concurrentes.
5. `EstanciaFolioIT` — V1–V6 refuerza coherencia, finanzas, idempotencia y auditoría contra PostgreSQL real.
6. `ActualizacionV4V6IT` — la actualización V4→V6 conserva datos y permisos operativos.
7. `ReservaIT` — confirma, expira y cancela con fronteras, idempotencia y concurrencia.
8. `OperacionHotelIT` — cubre operación hotelera, folio, housekeeping e idempotencia con carreras reales.
9. `RetencionInventarioTest` — cubre TTL, rango, habitación concreta y estados en el modelo MDD.
10. `RetencionInventarioIT` — V7 cubre restricciones, funciones, transiciones idempotentes y carreras reserva-retención contra PostgreSQL real.

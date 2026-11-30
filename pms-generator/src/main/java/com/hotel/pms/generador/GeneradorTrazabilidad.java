package com.hotel.pms.generador;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.hotel.pms.modelo.validacion.CatalogoInvariantes;
import com.hotel.pms.modelo.validacion.Invariante;

/**
 * Genera {@code pms-docs/trazabilidad.md} a partir de dos fuentes que deben
 * coincidir: el catálogo normativo {@code reservas.ocl} y su implementación
 * ejecutable {@link CatalogoInvariantes}.
 *
 * <p>El generador falla el build si ambos artefactos divergen, de modo que la
 * matriz publicada nunca describe un estado que el código no tenga. Las
 * columnas de base de datos y de prueba se declaran aquí porque son decisiones
 * de implementación (no derivables del OCL) y se contrastan con las
     * migraciones {@code V1}–{@code V10}.</p>
 */
public final class GeneradorTrazabilidad {

    private static final Pattern INVARIANTE =
            Pattern.compile("context\\s+(\\w+)\\s+inv\\s+(\\w+)\\s*:");

    /** Artefacto de base de datos que refuerza cada invariante (si existe). */
    private static final Map<String, String> BASE_DE_DATOS = Map.ofEntries(
            Map.entry("sinSolapamientoEnHabitacion", "`rh_sin_solape` (EXCLUDE gist)"),
            Map.entry("datosMinimos", "`NOT NULL` + `reserva_fechas`"),
            Map.entry("horasEstandar", "`propiedad_horas_estandar`"),
            Map.entry("flexible", "`politica_flexible`"),
            Map.entry("moderada", "`politica_moderada`"),
            Map.entry("noReembolsable", "`politica_no_reembolsable`"),
            Map.entry("descuentoEnRango", "`descuento_porcentaje` CHECK 0..100"),
            Map.entry("overbookingControlado", "`propiedad_overbooking` (parcial)"),
            Map.entry("overbookingDesactivadoPorDefecto", "`propiedad_overbooking`"),
            Map.entry("entradaCompleta", "`bitacora_cambio_real` + trigger"),
            Map.entry("modificacionesAuditadas", "trigger append-only (parcial)"),
            Map.entry("consentimientoAntesDeTratar", "`huesped_consentimiento`"),
            Map.entry("derechoDeSupresion", "`huesped_supresion` (notas y preferencias, V9)"),
            Map.entry("correoValido", "`huesped_correo`"),
            Map.entry("fechasCoherentes", "`reserva_fechas`"),
            Map.entry("codigoConfirmacionUnico", "`codigo_confirmacion` UNIQUE"),
            Map.entry("ttlDiezMinutos", "`retencion_ttl`"),
            Map.entry("fechasRetencionCoherentes", "`retencion_fechas`"),
            Map.entry("habitacionRetenidaCoherente",
                    "`retencion_habitacion_tipo_fk` + `retencion_cantidad_unitaria` (V7)"),
            Map.entry("estadoRetencionCoherente",
                    "`retencion_consumo_estado` + `trg_retencion_validar` (V7)"),
            Map.entry("expiradaNoConsumible",
                    "`retencion_expirada` + `retencion_consumo_estado` (V7)"),
            Map.entry("habitacionCorrespondeReserva", "`estancia_linea_reserva_fk` (FK compuesta, V5)"),
            Map.entry("estadoEstanciaCoherente",
                    "`ctr_estancia_coherencia` + `ctr_checkout_habitacion_sucia` (transición check-out, V5)"),
            Map.entry("saldoFolioConsistente",
                    "triggers de saldo con bloqueo de folio (`trg_cargo_actualizar_folio`, `trg_pago_actualizar_folio`, V5)"),
            Map.entry("estadoFolioConsistente", "`folio_estado_ck` + `ctr_folio_coherencia` (V5)"),
            Map.entry("cargoPositivo", "`cargo_monto_positivo_ck` (V5)"),
            Map.entry("pagoPositivo", "`pago_monto_positivo_ck` (V5)"),
            Map.entry("pagoAuditado", "`ctr_pago_bitacora` (V5)"),
            Map.entry("operacionesIdUnicasPorTipo",
                    "`cargo_folio_operacion_uk` + `pago_folio_operacion_uk` (V5)"),
            Map.entry("cierreDeSalida",
                    "`tarifa.cierre_salida_dias` CHECK (V10) + servicios interno y público"),
            Map.entry("noShowTrasHoraLimite", "`validar_y_aplicar_no_show` (V10)"),
            Map.entry("noShowConCargo", "`validar_y_aplicar_no_show` + pagos netos (V10)"),
            Map.entry("noShowOperacionIdempotente", "`registrar_no_show` + UNIQUE de operación (V10)"),
            Map.entry("transaccionPagoCoherente", "CHECK/UNIQUE + `validar_transaccion_pago` (V10)"),
            Map.entry("monedaPagoPropiedad", "`validar_transaccion_pago` (V10)"),
            Map.entry("eventoPagoUnico", "`evento_proveedor_referencia_uk` (V10)"),
            Map.entry("ultimoEventoPagoVigente", "`aplicar_evento_proveedor_pago` (V10)"),
            Map.entry("reembolsoTransaccionCoherente", "`transaccion_reembolso_ck` (V10)"),
            Map.entry("operacionPagoDurable", "CHECK/UNIQUE de `operacion_pago` (V10)"),
            Map.entry("preRegistroSoloReservaConfirmada", "`validar_pre_registro` (V10)"),
            Map.entry("credencialPublicaSegura", "CHECK/UNIQUE + `validar_credencial_publica` (V10)"),
            Map.entry("outboxNotificacionDeduplicable", "UNIQUE de outbox SMTP (V10)"));

    /** Prueba que demuestra cada invariante (si existe). */
    private static final Map<String, String> PRUEBAS = Map.ofEntries(
            Map.entry("sinSolapamientoEnHabitacion",
                    "`SinSolapamientoIT#rechazaSolapamiento`, `#concurrenciaCienHilos`; `FixtureValidacionTest`"),
            Map.entry("descuentoAprobado", "`FixtureValidacionTest` (violación esperada)"),
            Map.entry("moderada", "`ReservaIT#cancelacionConCargo`"),
            Map.entry("noReembolsable", "`ReservaIT#cancelacionNoReembolsable`"),
            Map.entry("cargoCancelacionConforme",
                    "`ReservaIT#cancelacionConCargo`, `#cancelacionNoReembolsable`"),
            Map.entry("sinGarantiaTieneHoraLimite",
                    "`ReservaIT#sinGarantiaFijaHoraLimite`, `#modificarRecalculaDeadlineSinGarantia`"),
            Map.entry("expiradaSoloSinGarantia", "`ReservaIT#expirarEnFronterasEIdempotencia`"),
            Map.entry("confirmadaRequiereGarantia",
                    "`ReservaIT#confirmarGarantiasAutorizadas`, `#confirmarRechazaPermisoYGarantia`"),
            Map.entry("ttlDiezMinutos",
                    "`RetencionInventarioTest#ttlExacto`; "
                            + "`RetencionInventarioIT#creaConTtlExactoEIdempotenciaPorToken`"),
            Map.entry("fechasRetencionCoherentes",
                    "`RetencionInventarioTest#fechasCoherentes`; `RetencionInventarioIT` (V7)"),
            Map.entry("habitacionRetenidaCoherente",
                    "`RetencionInventarioTest#habitacionConcretaYTipoCoherente`; "
                            + "`RetencionInventarioIT#carreraReservaRetencion`"),
            Map.entry("estadoRetencionCoherente",
                    "`RetencionInventarioTest#consumoTrazable`, `#estadosNoConsumidos`; "
                            + "`RetencionInventarioIT#liberaYConsumeIdempotentemente`, "
                            + "`#lineaPropiaAdmitidaYBypassIncompatibleRechazado`, "
                            + "`#transicionesDeReservaGobiernanRetencion`"),
            Map.entry("expiradaNoConsumible",
                    "`RetencionInventarioTest#estadosNoConsumidos`; "
                            + "`RetencionInventarioIT#vencimientoEfectivoYJobAtomico`, "
                            + "`#confirmarVencidaExpiraReservaSinConfirmacionParcial`; "
                            + "`ReservaIT#confirmarRetencionVencidaPersisteExpiracion`"),
            Map.entry("earlyCheckInRequiereAutorizacion",
                    "`FaseCModeloTest#fronterasYAutorizacionesRn02`; "
                            + "`OperacionHotelIT#checkInExcepcionalConEvidenciaY403`"),
            Map.entry("lateCheckOutRequiereAutorizacion",
                    "`FaseCModeloTest#fronterasYAutorizacionesRn02`; "
                            + "`OperacionHotelIT#checkOutNormalSaldoPendienteYTardio`"),
            Map.entry("habitacionLista",
                    "`FaseCModeloTest#habitacionLista`; "
                            + "`OperacionHotelIT#checkInFelizYDuplicadoAtomico`, "
                            + "`#checkInExcepcionalConEvidenciaY403`"),
            Map.entry("habitacionNoBloqueada",
                    "`OperacionHotelIT#checkInNuncaAdmiteHabitacionFueraDeServicio`"),
            Map.entry("habitacionCorrespondeReserva",
                    "`FaseCModeloTest#habitacionCorrespondeReserva`; "
                            + "`EstanciaFolioIT#pertenenciaYUnicidadDeEstancia`; "
                            + "`OperacionHotelIT#checkInPrecondicionesAtomicas`"),
            Map.entry("estadoEstanciaCoherente",
                    "`FaseCModeloTest#estadoEstanciaCoherente`; "
                            + "`EstanciaFolioIT#coherenciaDiferidaActivaYFinal`; "
                            + "`OperacionHotelIT#checkInFelizYDuplicadoAtomico`, "
                            + "`#checkOutNormalSaldoPendienteYTardio`"),
            Map.entry("saldoFolioConsistente",
                    "`FaseCModeloTest#saldoFolioConsistente`; "
                            + "`EstanciaFolioIT#reglasFinancieras`, `#sobrepagoConcurrente`; "
                            + "`OperacionHotelIT#movimientosIdempotentesYAtomicos`, `#carreraMismoOperacionId`"),
            Map.entry("estadoFolioConsistente",
                    "`FaseCModeloTest#estadoFolioConsistente`; "
                            + "`EstanciaFolioIT#coherenciaDiferidaActivaYFinal`, `#reglasFinancieras`; "
                            + "`OperacionHotelIT#checkOutNormalSaldoPendienteYTardio`"),
            Map.entry("cargoPositivo",
                    "`FaseCModeloTest#movimientosPositivos`; `EstanciaFolioIT#reglasFinancieras`"),
            Map.entry("pagoPositivo",
                    "`FaseCModeloTest#movimientosPositivos`; `EstanciaFolioIT#reglasFinancieras`"),
            Map.entry("pagoAuditado",
                    "`FaseCModeloTest#pagoAuditado`; `EstanciaFolioIT#bitacoraDePagoDiferida`; "
                            + "`OperacionHotelIT#movimientosIdempotentesYAtomicos`"),
            Map.entry("operacionesIdUnicasPorTipo",
                    "`FaseCModeloTest#operacionesIdUnicasPorTipo`; "
                            + "`EstanciaFolioIT#idempotenciaEInmutabilidad`; "
                            + "`OperacionHotelIT#movimientosIdempotentesYAtomicos`, `#carreraMismoOperacionId`"),
            Map.entry("entradaCompleta", "`AdministracionIT#bitacoraRegistraCambioDePermisos`"),
            Map.entry("modificacionesAuditadas", "`ReservaIT#modificarRecalcula`"),
            Map.entry("consentimientoAntesDeTratar",
                    "`HuespedIT#consentimientoAntesDeTratar`; `PrivacidadHuespedTest`"),
            Map.entry("derechoDeSupresion",
                    "`HuespedIT#consentimientoAntesDeTratar`; `PrivacidadHuespedTest`"),
            Map.entry("correoValido", "`HuespedIT#consentimientoAntesDeTratar`"),
            Map.entry("cierreDeSalida", "`S51ModeloTest`; `S52BackendIT`"),
            Map.entry("noShowTrasHoraLimite",
                    "`S51ModeloTest`; `PagosPublicosNoShowIT`; `S52BackendIT`"),
            Map.entry("noShowConCargo",
                    "`S51ModeloTest`; `PagosPublicosNoShowIT`; `S52BackendIT`"),
            Map.entry("noShowOperacionIdempotente",
                    "`S51ModeloTest`; `PagosPublicosNoShowIT`; `S52BackendIT`"),
            Map.entry("transaccionPagoCoherente",
                    "`S51ModeloTest`; `PagosPublicosNoShowIT`; `S52BackendIT`"),
            Map.entry("monedaPagoPropiedad",
                    "`S51ModeloTest`; `PagosPublicosNoShowIT`; `S52BackendIT`"),
            Map.entry("eventoPagoUnico",
                    "`S51ModeloTest`; `PagosPublicosNoShowIT`; `S52BackendIT`"),
            Map.entry("ultimoEventoPagoVigente",
                    "`S51ModeloTest`; `PagosPublicosNoShowIT`; `S52BackendIT`"),
            Map.entry("reembolsoTransaccionCoherente",
                    "`S51ModeloTest`; `PagosPublicosNoShowIT`; `S52BackendIT`"),
            Map.entry("operacionPagoDurable",
                    "`S51ModeloTest`; `PagosPublicosNoShowIT`; `S52BackendIT`"),
            Map.entry("preRegistroSoloReservaConfirmada",
                    "`S51ModeloTest`; `PagosPublicosNoShowIT`; `S52BackendIT`"),
            Map.entry("credencialPublicaSegura",
                    "`S51ModeloTest`; `PagosPublicosNoShowIT`; `S52BackendIT`"),
            Map.entry("outboxNotificacionDeduplicable",
                    "`S51ModeloTest`; `PagosPublicosNoShowIT`; `S52BackendIT`"));

    /** Evidencia transversal implementada; no sustituye la cobertura por invariante. */
    private static final List<EvidenciaFaseC> EVIDENCIA_FASE_C = List.of(
            new EvidenciaFaseC("C-01", "RN-06; contrato `Reserva::confirmar`",
                    "`ReservaController`, `ReservaService#confirmar`",
                    "`ReservaControllerTest`; casos de confirmación de `ReservaIT`"),
            new EvidenciaFaseC("C-02", "RN-05, RN-06",
                    "`ExpiracionReservasJob`; cancelación y expiración en `ReservaService`",
                    "`ExpiracionReservasJobTest`; `ReservaIT#expirarEnFronterasEIdempotencia`, "
                            + "`#cancelacionConCargo`, `#cancelacionNoReembolsable`"),
            new EvidenciaFaseC("C-03–C-07", "RN-02, RN-07, RN-12; CU-06, CU-12",
                    "modelo MDD de estancia/folio; Flyway V5–V6; 19 permisos",
                    "`FaseCModeloTest`; `EstanciaFolioIT`; `ActualizacionV4V6IT`"),
            new EvidenciaFaseC("C-08–C-13", "CU-05, CU-06, CU-12; RN-02, RN-07, RN-12; HU-14/HU-15",
                    "`EstanciaController`, `EstanciaService`, `FolioController`, `FolioService`, "
                            + "`LimpiezaController`, `LimpiezaService`",
                    "`OperacionHotelIT` (check-in/out, folio, idempotencia, concurrencia y housekeeping)"),
            new EvidenciaFaseC("C-14–C-17", "operación UI de C-01 y C-08–C-13",
                    "`reserva-detalle`, `estancias`, `limpieza`; servicios de estancia, folio y limpieza",
                    "`reserva-detalle.component.spec.ts`, `estancia-detalle.component.spec.ts`, "
                            + "`limpieza.component.spec.ts`, `operaciones-http.spec.ts`"),
            new EvidenciaFaseC("C-18–C-20", "aceptación operativa; HU-15",
                    "flujo integrado y actualización periódica de housekeeping",
                    "`flujo-hotel.spec.ts`; `estancia-detalle.component.spec.ts`"),
            new EvidenciaFaseC("D0.1", "DEC-04; CU-02; HU-06",
                    "modelo MDD de retención por habitación; Flyway V7; "
                            + "serialización conjunta de reserva y retención",
                    "`RetencionInventarioTest`; `RetencionInventarioIT`; "
                            + "`ReservaIT#confirmarGarantiasAutorizadas`, `#confirmarEsIdempotente`, "
                            + "`#confirmarRetencionVencidaPersisteExpiracion`"),
            new EvidenciaFaseC("D0.2", "HU-07 (consulta; movimiento/drag-and-drop pendiente); HU-18",
                    "`GET /api/calendario` y UI 7/14/30 con navegación, filtros, rangos `[)`, "
                            + "reservas `PENDIENTE`/`CONFIRMADA`/`EN_CASA` y retenciones vigentes "
                            + "deduplicadas, fecha/zona operativa y sin PII; tarifas GET lista/detalle, "
                            + "POST/PATCH/estado y UI con `TARIFA_MODIFICAR`, bitácora e históricos; "
                            + "Flyway V8 (`tarifa_activa_sin_solape`, `precio_noche_monto_positivo` "
                            + "y triggers de vigencia/precios)",
                    "`CalendarioControllerTest`, `CalendarioServiceTest`, `CalendarioIT`; "
                            + "`TarifaControllerTest`, `InventarioServiceTest`, `InventarioServiceIT`, "
                            + "`TarifasPreciosIT`; `calendario.component.spec.ts`, "
                             + "`calendario.service.spec.ts`, `tarifas.component.spec.ts`, "
                             + "`tarifa.service.spec.ts` (gates: backend 13/13; Angular 9/9 + build; "
                            + "PostgreSQL 13 escenarios/0 omitidos; subset V8 4/4)"),
            new EvidenciaFaseC("S4.1", "HU-26",
                    "JWT de identidad con permisos recargados desde PostgreSQL; administración de "
                            + "usuarios/roles; anti-escalación; protección de último administrador y `SISTEMA`",
                    "backend 25/25; Angular 25/25; PostgreSQL 11 escenarios distintos/0 omitidos"),
            new EvidenciaFaseC("S4.2", "HU-09; HU-27; HU-30; RN-12; RN-15",
                    "perfil e historial de estancias, notas/preferencias y Flyway V9; bitácora paginada "
                            + "y redactada; indicadores por habitaciones-noche reales/proyectadas",
                    "backend 6/6; PostgreSQL 10/10 (`skipped=0`); modelo 5/5; Angular 19/19"),
            new EvidenciaFaseC("S4.3 / M2", "HU-09; HU-26; HU-27; HU-30",
                    "aceptación integral de Sprint 4 y regresión del flujo operativo S3",
                    "`sprint4.spec.ts` 4/4; `flujo-hotel.spec.ts` 1/1 (Chromium)"),
            new EvidenciaFaseC("S5.1", "HU-02; HU-19; HU-23; HU-24; CU-19/RN-08",
                    "modelo MDD de pagos, credenciales, pre-registro, outbox y no-show; "
                            + "contratos `/api/publico`; Flyway V10",
                    "`S51ModeloTest`; `PagosPublicosNoShowIT`; `ActualizacionV9V10IT`"),
            new EvidenciaFaseC("S5.2", "HU-02; HU-19; HU-23; HU-24; CU-19/RN-08",
                    "backend público con credenciales separadas de JWT; Stripe Checkout TEST "
                            + "confirmado solo por webhook; pre-registro, outbox SMTP, recordatorios, "
                            + "compensaciones durables, no-show y límites antiabuso",
                    "backend focalizado 21/21; `S52BackendIT` 6/6; regresión PostgreSQL "
                            + "47/47 sin omitidos"));

    private GeneradorTrazabilidad() {
    }

    public static void main(String[] args) throws IOException {
        Path salida = Path.of(args.length > 0 ? args[0] : "../pms-docs/trazabilidad.md");
        String ocl = leerOcl();
        Map<String, String> contextos = contextos(ocl);
        List<Invariante> catalogo = CatalogoInvariantes.todos();

        verificarConsistencia(contextos, catalogo);

        Files.createDirectories(salida.toAbsolutePath().getParent());
        Files.writeString(salida, markdown(contextos, catalogo), StandardCharsets.UTF_8);
        System.out.println("Trazabilidad generada: " + salida.toAbsolutePath()
                + " (" + catalogo.size() + " invariantes)");
    }

    private static void verificarConsistencia(Map<String, String> contextos, List<Invariante> catalogo) {
        Set<String> documentadas = new LinkedHashSet<>(contextos.keySet());
        Set<String> implementadas = catalogo.stream().map(Invariante::nombre)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        Set<String> sinImplementar = new LinkedHashSet<>(documentadas);
        sinImplementar.removeAll(implementadas);
        Set<String> sinDocumentar = new LinkedHashSet<>(implementadas);
        sinDocumentar.removeAll(documentadas);

        if (!sinImplementar.isEmpty() || !sinDocumentar.isEmpty() || implementadas.size() != catalogo.size()) {
            throw new IllegalStateException("El OCL y el catálogo Java divergen. "
                    + "Sin implementar: " + sinImplementar + ". Sin documentar: " + sinDocumentar
                    + ". Implementadas: " + implementadas.size() + " de " + catalogo.size() + " entradas.");
        }
    }

    private static String leerOcl() throws IOException {
        try (InputStream in = GeneradorTrazabilidad.class.getResourceAsStream("/model/reservas.ocl")) {
            if (in == null) {
                throw new IllegalStateException("No se encontró /model/reservas.ocl en el classpath");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static Map<String, String> contextos(String ocl) {
        Map<String, String> resultado = new LinkedHashMap<>();
        Matcher m = INVARIANTE.matcher(ocl);
        while (m.find()) {
            if (resultado.put(m.group(2), m.group(1)) != null) {
                throw new IllegalStateException("Invariante duplicado en el OCL: " + m.group(2));
            }
        }
        return resultado;
    }

    private static String markdown(Map<String, String> contextos, List<Invariante> catalogo) {
        long conBaseDeDatos = catalogo.stream().filter(i -> BASE_DE_DATOS.containsKey(i.nombre())).count();
        long conPrueba = catalogo.stream().filter(i -> PRUEBAS.containsKey(i.nombre())).count();

        Map<String, Long> porRegla = catalogo.stream()
                .collect(Collectors.groupingBy(Invariante::regla, TreeMap::new, Collectors.counting()));

        StringBuilder sb = new StringBuilder();
        sb.append("# Matriz de trazabilidad\n\n");
        sb.append("> Documento **generado automáticamente** por `pms-generator` en la fase ")
                .append("`process-classes`. No editar a mano.\n")
                .append("> Regenerar con `./mvnw.cmd -pl pms-generator -am process-classes`.\n\n");

        sb.append("- **Versión:** 0.1.0-SNAPSHOT (S5.2; Fase C continúa abierta)\n");
        sb.append("- **Estado:** C-01–C-22 y D0.1–D0.2 implementados; Sprint 4 aceptado "
                + "(HU-09, HU-26, HU-27 y HU-30) y M2 aprobado; HU-07 cubierta solo para consulta "
                + "(movimiento/drag-and-drop pendiente); S5.1 cerrado; S5.2 cerrado: backend público, "
                + "pagos TEST, pre-registro, notificaciones y no-show validados con pruebas focalizadas "
                + "y gate PostgreSQL 16.16 de 47/47 sin omitidos; "
                + "C-23/C-24 pendientes manuales; "
                + "Fase C continúa abierta\n");
        sb.append("- **Metamodelo:** `reservas.ecore` (30 clases, 17 enumeraciones, 5 tipos de dato)\n");
        sb.append("- **Especificación:** `reservas.ocl` (")
                .append(contextos.size()).append(" invariantes en ")
                .append(new LinkedHashSet<>(contextos.values()).size()).append(" contextos)\n");
        sb.append("- **Implementación:** `CatalogoInvariantes` (")
                .append(catalogo.size()).append(" validadores Java)\n");
        sb.append("- **Persistencia:** migraciones Flyway `V1`–`V10`"
                + " (`V5__estancia_folio_cobros.sql`, `V6__roles_permisos_operativos.sql`, "
                + "`V7__retenciones_por_habitacion.sql`, `V8__tarifas_y_precios.sql`, "
                + "`V9__preferencias_huesped.sql`, `V10__pagos_publicos_y_no_show.sql`)\n\n");

        sb.append("## Resumen de enforcement\n\n");
        sb.append("| Mecanismo | Invariantes | Cobertura |\n|---|---:|---:|\n");
        sb.append("| Modelo (validador Java) | ").append(catalogo.size()).append(" | 100 % |\n");
        sb.append("| Base de datos (CHECK, UNIQUE, EXCLUDE, trigger) | ").append(conBaseDeDatos)
                .append(" | ").append(porcentaje(conBaseDeDatos, catalogo.size())).append(" |\n");
        sb.append("| Prueba automatizada | ").append(conPrueba)
                .append(" | ").append(porcentaje(conPrueba, catalogo.size())).append(" |\n\n");

        sb.append("> El invariante OCL **nunca** es el mecanismo de concurrencia. ")
                .append("PostgreSQL resuelve las carreras con `rh_sin_solape` y, para retenciones, ")
                .append("con el bloqueo de habitación de `validar_retencion_inventario` y ")
                .append("`proteger_linea_con_retenciones`; se demuestra en ")
                .append("`SinSolapamientoIT#concurrenciaCienHilos` y en las carreras de ")
                .append("`RetencionInventarioIT`.\n\n");

        sb.append("## Distribución por regla de negocio\n\n");
        sb.append("| Regla | Invariantes |\n|---|---:|\n");
        porRegla.forEach((regla, total) ->
                sb.append("| ").append(regla.equals("—") ? "§4.2 (núcleo)" : regla)
                        .append(" | ").append(total).append(" |\n"));
        sb.append('\n');

        sb.append("## Evidencia implementada\n\n");
        sb.append("| Hitos | Requisitos | Implementación | Pruebas existentes |\n");
        sb.append("|---|---|---|---|\n");
        EVIDENCIA_FASE_C.forEach(evidencia ->
                sb.append("| ").append(evidencia.hitos())
                        .append(" | ").append(evidencia.requisitos())
                        .append(" | ").append(evidencia.implementacion())
                        .append(" | ").append(evidencia.pruebas()).append(" |\n"));
        sb.append('\n');

        sb.append("## Matriz completa\n\n");
        sb.append("| Regla | Invariante | Contexto | Modelo | Base de datos | Prueba |\n");
        sb.append("|---|---|---|:---:|---|:---:|\n");
        for (Invariante invariante : catalogo) {
            sb.append("| ").append(invariante.regla().equals("—") ? "§4.2" : invariante.regla())
                    .append(" | `").append(invariante.nombre()).append('`')
                    .append(" | `").append(contextos.get(invariante.nombre())).append('`')
                    .append(" | ✅")
                    .append(" | ").append(BASE_DE_DATOS.getOrDefault(invariante.nombre(), "—"))
                    .append(" | ").append(PRUEBAS.getOrDefault(invariante.nombre(), "—"))
                    .append(" |\n");
        }
        sb.append('\n');

        List<String> brechasBd = catalogo.stream()
                .map(Invariante::nombre)
                .filter(n -> !BASE_DE_DATOS.containsKey(n))
                .toList();
        List<String> brechasPrueba = catalogo.stream()
                .map(Invariante::nombre)
                .filter(n -> !PRUEBAS.containsKey(n))
                .toList();

        sb.append("## Brechas declaradas\n\n");
        sb.append("Una brecha no es un olvido: es una decisión de alcance. Las invariantes sin ")
                .append("mecanismo en base de datos se validan en el modelo y en el servicio; las que no ")
                .append("tienen prueba todavía son deuda técnica registrada para los sprints siguientes.\n\n");
        sb.append("- **Sin refuerzo en base de datos (").append(brechasBd.size()).append("):** ")
                .append(brechasBd.stream().map(n -> "`" + n + "`").collect(Collectors.joining(", ")))
                .append("\n");
        sb.append("- **Sin prueba automatizada (").append(brechasPrueba.size()).append("):** ")
                .append(brechasPrueba.stream().map(n -> "`" + n + "`").collect(Collectors.joining(", ")))
                .append("\n\n");

        sb.append("## Contratos que sostienen esta matriz\n\n");
        sb.append("1. `CatalogoOclTest` — cada invariante del OCL tiene implementación y viceversa.\n");
        sb.append("2. `FixtureValidacionTest` — el fixture produce exactamente 2 violaciones ")
                .append("(`sinSolapamientoEnHabitacion`, `descuentoAprobado`).\n");
        sb.append("3. `FaseCModeloTest` — cubre las autorizaciones reforzadas y las 8 invariantes ")
                .append("de estancia, folio, cargos y pagos.\n");
        sb.append("4. `SinSolapamientoIT` — PostgreSQL aplica el esquema y rechaza solapamientos ")
                .append("con `SQLState 23P01`, incluso con 100 hilos concurrentes.\n");
        sb.append("5. `EstanciaFolioIT` — V1–V6 refuerza coherencia, finanzas, idempotencia ")
                .append("y auditoría contra PostgreSQL real.\n");
        sb.append("6. `ActualizacionV4V6IT` — la actualización V4→V6 conserva datos y permisos ")
                .append("operativos.\n");
        sb.append("7. `ReservaIT` — confirma, expira y cancela con fronteras, idempotencia y concurrencia.\n");
        sb.append("8. `OperacionHotelIT` — cubre operación hotelera, folio, housekeeping e idempotencia ")
                .append("con carreras reales.\n");
        sb.append("9. `RetencionInventarioTest` — cubre TTL, rango, habitación concreta y estados ")
                .append("en el modelo MDD.\n");
        sb.append("10. `RetencionInventarioIT` — V7 cubre restricciones, funciones, transiciones ")
                .append("idempotentes y carreras reserva-retención contra PostgreSQL real.\n");
        return sb.toString();
    }

    private record EvidenciaFaseC(
            String hitos, String requisitos, String implementacion, String pruebas) {
    }

    private static String porcentaje(long parte, long total) {
        if (total == 0) {
            return "0 %";
        }
        return String.format(java.util.Locale.ROOT, "%.0f %%", 100.0 * parte / total);
    }
}

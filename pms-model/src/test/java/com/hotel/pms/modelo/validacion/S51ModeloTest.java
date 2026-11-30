package com.hotel.pms.modelo.validacion;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.UUID;

import org.eclipse.emf.ecore.EObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.hotel.pms.modelo.ModeloReservas;

class S51ModeloTest {

    @Test
    @DisplayName("RN-06 admite expiración por TTL web o por garantía SIN_GARANTIA")
    void expiracionPorTtlOGarantia() {
        ModeloReservas m = ModeloReservas.vacio();
        EObject web = reserva(m, "EXPIRADA");
        assertViola(m, "expiradaSoloSinGarantia");

        EObject retencion = objeto(m, "RetencionInventario");
        enumerado(m, retencion, "estado", "EstadoRetencion", "EXPIRADA");
        poner(retencion, "reserva", web);
        assertPasa(m, "expiradaSoloSinGarantia");

        ModeloReservas tradicional = ModeloReservas.vacio();
        EObject reserva = reserva(tradicional, "EXPIRADA");
        EObject garantia = objeto(tradicional, "Garantia");
        enumerado(tradicional, garantia, "tipo", "TipoGarantia", "SIN_GARANTIA");
        poner(garantia, "reserva", reserva);
        assertPasa(tradicional, "expiradaSoloSinGarantia");
    }

    @Test
    @DisplayName("RN-08 admite procesamiento tardío y descuenta pagos netos")
    void noShowTardioYCargoPendiente() {
        ModeloReservas m = ModeloReservas.vacio();
        EObject reserva = reserva(m, "NO_SHOW");
        poner(reserva, "fechaEntrada", LocalDate.parse("2026-12-10"));
        poner(reserva, "horaLimiteLlegada", LocalTime.of(18, 0));
        poner(reserva, "fechaNoShow", LocalDateTime.parse("2026-12-11T01:00"));
        poner(reserva, "operacionNoShowId", UUID.randomUUID());
        enumerado(m, reserva, "origenNoShow", "OrigenNoShow", "AUTOMATICO");

        EObject politica = objeto(m, "PoliticaCancelacion");
        poner(politica, "cargoPorcentaje", new BigDecimal("100"));
        poner(politica, "cargoNoches", 0);
        poner(reserva, "politicaCancelacion", politica);
        poner(reserva, "total", new BigDecimal("100.00"));

        transaccion(m, reserva, "APROBADO", "60.00");
        transaccion(m, reserva, "REEMBOLSADO", "40.00");
        poner(reserva, "cargoNoShow", new BigDecimal("40.00"));

        assertPasa(m, "noShowTrasHoraLimite");
        assertPasa(m, "noShowOperacionIdempotente");
        assertPasa(m, "noShowConCargo");

        poner(reserva, "fechaNoShow", LocalDateTime.parse("2026-12-10T18:00"));
        enumerado(m, reserva, "origenNoShow", "OrigenNoShow", "MANUAL");
        assertPasa(m, "noShowTrasHoraLimite");
        assertPasa(m, "noShowOperacionIdempotente");

        EObject duplicada = reserva(m, "NO_SHOW");
        poner(duplicada, "operacionNoShowId", V.uuid(reserva, "operacionNoShowId"));
        enumerado(m, duplicada, "origenNoShow", "OrigenNoShow", "AUTOMATICO");
        assertViola(m, "noShowOperacionIdempotente");

        poner(reserva, "fechaNoShow", LocalDateTime.parse("2026-12-10T17:59"));
        assertViola(m, "noShowTrasHoraLimite");
    }

    @Test
    @DisplayName("Eventos duplicados o antiguos no sustituyen el último aplicado")
    void eventosDuplicadosYFueraDeOrden() {
        ModeloReservas m = ModeloReservas.vacio();
        EObject reserva = reserva(m, "CONFIRMADA");
        EObject transaccion = transaccion(m, reserva, "APROBADO", "100.00");
        EObject reciente = evento(m, transaccion, "evt_reciente", "APROBADO", "2026-12-01T10:00", true);
        evento(m, transaccion, "evt_antiguo", "PENDIENTE", "2026-12-01T09:00", false);

        assertPasa(m, "transaccionPagoCoherente");
        assertPasa(m, "eventoPagoUnico");
        assertPasa(m, "ultimoEventoPagoVigente");
        poner(reciente, "eventoProveedorId", "evt_antiguo");
        assertViola(m, "eventoPagoUnico");
        poner(reciente, "eventoProveedorId", "evt_reciente");
        evento(m, transaccion, "evt_futuro", "RECHAZADO", "2026-12-01T11:00", false);
        assertViola(m, "ultimoEventoPagoVigente");

        EObject repetida = transaccion(m, reserva, "PENDIENTE", "100.00");
        poner(repetida, "identidadIdempotente", V.texto(transaccion, "identidadIdempotente"));
        assertViola(m, "transaccionPagoCoherente");
    }

    @Test
    @DisplayName("Moneda, pre-registro, credencial y outbox respetan el contrato público")
    void contratosPublicos() {
        ModeloReservas m = ModeloReservas.vacio();
        EObject propiedad = objeto(m, "Propiedad");
        poner(propiedad, "moneda", "USD");
        EObject reserva = reserva(m, "CONFIRMADA");
        poner(reserva, "propiedad", propiedad);
        EObject transaccion = transaccion(m, reserva, "PENDIENTE", "10.00");
        poner(transaccion, "moneda", "USD");
        poner(transaccion, "referenciaCheckout", null);
        assertPasa(m, "transaccionPagoCoherente");
        assertPasa(m, "monedaPagoPropiedad");
        poner(transaccion, "moneda", "MXN");
        assertViola(m, "monedaPagoPropiedad");

        EObject preRegistro = objeto(m, "PreRegistro");
        poner(preRegistro, "reserva", reserva);
        enumerado(m, preRegistro, "estadoReservaAlCompletar", "EstadoReserva", "CONFIRMADA");
        poner(preRegistro, "aceptaTratamientoDatos", true);
        assertPasa(m, "preRegistroSoloReservaConfirmada");

        EObject credencial = objeto(m, "CredencialPublica");
        enumerado(m, credencial, "proposito", "PropositoCredencial", "PAGO_RESERVA");
        poner(credencial, "alcance", "reserva:" + V.uuid(reserva, "id"));
        poner(credencial, "tokenHash", "sha256:abc");
        poner(credencial, "creadaEn", LocalDateTime.parse("2026-12-01T10:00"));
        poner(credencial, "expiraEn", LocalDateTime.parse("2026-12-01T10:15"));
        poner(credencial, "reserva", reserva);
        assertPasa(m, "credencialPublicaSegura");

        EObject retencion = objeto(m, "RetencionInventario");
        EObject sesion = objeto(m, "CredencialPublica");
        enumerado(m, sesion, "proposito", "PropositoCredencial", "SESION_RESERVA");
        poner(sesion, "alcance", "retencion:" + V.uuid(retencion, "id"));
        poner(sesion, "tokenHash", "sha256:def");
        poner(sesion, "creadaEn", LocalDateTime.parse("2026-12-01T10:00"));
        poner(sesion, "expiraEn", LocalDateTime.parse("2026-12-01T10:10"));
        poner(sesion, "retencion", retencion);
        assertPasa(m, "credencialPublicaSegura");

        EObject primera = notificacion(m, reserva, "confirmacion:" + V.uuid(reserva, "id"));
        assertPasa(m, "outboxNotificacionDeduplicable");
        EObject duplicada = notificacion(m, reserva, "confirmacion:" + V.uuid(reserva, "id"));
        assertViola(m, "outboxNotificacionDeduplicable");
        poner(duplicada, "claveDedupe", "recordatorio:" + V.uuid(reserva, "id"));
        assertPasa(m, "outboxNotificacionDeduplicable");
        assertTrue(primera != duplicada);
    }

    @Test
    @DisplayName("Reembolso y operaciones durables siguen el contrato de V10")
    void reembolsoYOperacionDurable() {
        ModeloReservas m = ModeloReservas.vacio();
        EObject propiedad = objeto(m, "Propiedad");
        EObject reserva = reserva(m, "CANCELADA");
        poner(reserva, "propiedad", propiedad);
        EObject pago = transaccion(m, reserva, "REEMBOLSADO", "100.00");
        assertPasa(m, "reembolsoTransaccionCoherente");
        poner(pago, "importeReembolsado", new BigDecimal("99.99"));
        assertViola(m, "reembolsoTransaccionCoherente");

        EObject reconciliar = operacion(m, propiedad, null, "RECONCILIAR", "PENDIENTE", "reconciliar:2026-12-01");
        assertPasa(m, "operacionPagoDurable");

        EObject reembolsar = operacion(m, propiedad, null, "REEMBOLSAR", "PENDIENTE", "reembolsar:pago");
        assertViola(m, "operacionPagoDurable");
        poner(reembolsar, "transaccion", pago);
        assertPasa(m, "operacionPagoDurable");

        poner(reconciliar, "estado", m.literal("EstadoOperacionPago", "COMPLETADA"));
        assertViola(m, "operacionPagoDurable");
        poner(reconciliar, "completadaEn", LocalDateTime.parse("2026-12-01T10:05"));
        assertPasa(m, "operacionPagoDurable");
    }

    private static EObject reserva(ModeloReservas m, String estado) {
        EObject reserva = objeto(m, "Reserva");
        enumerado(m, reserva, "estado", "EstadoReserva", estado);
        return reserva;
    }

    private static EObject transaccion(ModeloReservas m, EObject reserva, String estado, String monto) {
        EObject transaccion = objeto(m, "TransaccionPago");
        poner(transaccion, "proveedor", "STRIPE");
        poner(transaccion, "operacionIdempotente", "CREAR_CHECKOUT");
        poner(transaccion, "identidadIdempotente", "checkout:" + UUID.randomUUID());
        poner(transaccion, "payloadHash", "a".repeat(64));
        if (!"PENDIENTE".equals(estado)) {
            poner(transaccion, "referenciaCheckout", "cs_test_" + UUID.randomUUID());
        }
        poner(transaccion, "importe", new BigDecimal(monto));
        poner(transaccion, "importeReembolsado",
                "REEMBOLSADO".equals(estado) ? new BigDecimal(monto) : BigDecimal.ZERO);
        poner(transaccion, "moneda", "USD");
        enumerado(m, transaccion, "estado", "EstadoPago", estado);
        poner(transaccion, "creadaEn", LocalDateTime.parse("2026-12-01T08:00"));
        poner(transaccion, "actualizadaEn", LocalDateTime.parse("2026-12-01T10:00"));
        poner(transaccion, "reserva", reserva);
        return transaccion;
    }

    private static EObject operacion(ModeloReservas m, EObject propiedad, EObject transaccion,
            String tipo, String estado, String clave) {
        EObject operacion = objeto(m, "OperacionPago");
        enumerado(m, operacion, "tipo", "TipoOperacionPago", tipo);
        enumerado(m, operacion, "estado", "EstadoOperacionPago", estado);
        poner(operacion, "claveIdempotencia", clave);
        poner(operacion, "payloadHash", "b".repeat(64));
        poner(operacion, "intentos", 0);
        poner(operacion, "creadaEn", LocalDateTime.parse("2026-12-01T10:00"));
        poner(operacion, "proximoIntentoEn", LocalDateTime.parse("2026-12-01T10:01"));
        poner(operacion, "propiedad", propiedad);
        if (transaccion != null) {
            poner(operacion, "transaccion", transaccion);
        }
        return operacion;
    }

    private static EObject evento(ModeloReservas m, EObject transaccion, String proveedorId,
            String estado, String fecha, boolean aplicado) {
        EObject evento = objeto(m, "EventoPago");
        poner(evento, "eventoProveedorId", proveedorId);
        poner(evento, "ocurridoEn", LocalDateTime.parse(fecha));
        poner(evento, "recibidoEn", LocalDateTime.parse(fecha).plusMinutes(1));
        enumerado(m, evento, "estadoComunicado", "EstadoPago", estado);
        poner(evento, "aplicado", aplicado);
        poner(evento, "transaccion", transaccion);
        return evento;
    }

    private static EObject notificacion(ModeloReservas m, EObject reserva, String clave) {
        EObject n = objeto(m, "Notificacion");
        poner(n, "claveDedupe", clave);
        poner(n, "plantilla", "CONFIRMACION_RESERVA");
        poner(n, "creadaEn", LocalDateTime.parse("2026-12-01T10:00"));
        poner(n, "disponibleEn", LocalDateTime.parse("2026-12-01T10:00"));
        poner(n, "intentos", 0);
        poner(n, "reserva", reserva);
        return n;
    }

    private static EObject objeto(ModeloReservas m, String clase) {
        EObject objeto = m.nuevo(clase);
        poner(objeto, "id", UUID.randomUUID());
        return m.agregar(objeto);
    }

    private static void enumerado(ModeloReservas m, EObject objeto, String atributo, String tipo, String valor) {
        poner(objeto, atributo, m.literal(tipo, valor));
    }

    private static void poner(EObject objeto, String atributo, Object valor) {
        V.poner(objeto, atributo, valor);
    }

    private static Reporte ejecutar(ModeloReservas m, String nombre) {
        Invariante invariante = CatalogoInvariantes.todos().stream()
                .filter(i -> i.nombre().equals(nombre))
                .findFirst()
                .orElseThrow();
        Reporte reporte = new Reporte();
        invariante.chequeo().accept(m, reporte);
        return reporte;
    }

    private static void assertPasa(ModeloReservas m, String nombre) {
        Reporte reporte = ejecutar(m, nombre);
        assertTrue(reporte.todas().isEmpty(), () -> nombre + " produjo: " + reporte.todas());
    }

    private static void assertViola(ModeloReservas m, String nombre) {
        Reporte reporte = ejecutar(m, nombre);
        assertFalse(reporte.todas().isEmpty(), () -> nombre + " debía producir una violación");
    }
}

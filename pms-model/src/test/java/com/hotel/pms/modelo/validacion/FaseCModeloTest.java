package com.hotel.pms.modelo.validacion;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import org.eclipse.emf.ecore.EObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.hotel.pms.modelo.ModeloReservas;

/**
 * Pruebas focalizadas de C-04. Cada aserción ejecuta únicamente la invariante
 * indicada para que las instancias mínimas no oculten ni introduzcan fallos.
 */
class FaseCModeloTest {

    @Test
    @DisplayName("RN-02 respeta fronteras exactas y exige evidencia completa")
    void fronterasYAutorizacionesRn02() {
        Escenario e = escenario();

        poner(e.estancia, "llegadaReal", LocalDateTime.parse("2026-01-10T15:00"));
        assertPasa(e.m, "earlyCheckInRequiereAutorizacion");
        poner(e.estancia, "llegadaReal", LocalDateTime.parse("2026-01-10T14:59"));
        assertViola(e.m, "earlyCheckInRequiereAutorizacion");
        poner(e.estancia, "autorizacionSupervisor", true);
        assertViola(e.m, "earlyCheckInRequiereAutorizacion");
        evidencia(e.estancia, "Supervisor", e.usuario);
        assertPasa(e.m, "earlyCheckInRequiereAutorizacion");

        poner(e.estancia, "salidaReal", LocalDateTime.parse("2026-01-11T12:00"));
        assertPasa(e.m, "lateCheckOutRequiereAutorizacion");
        poner(e.estancia, "salidaReal", LocalDateTime.parse("2026-01-11T12:01"));
        assertViola(e.m, "lateCheckOutRequiereAutorizacion");
        poner(e.estancia, "autorizacionSalidaTardia", true);
        assertViola(e.m, "lateCheckOutRequiereAutorizacion");
        evidencia(e.estancia, "SalidaTardia", e.usuario);
        assertPasa(e.m, "lateCheckOutRequiereAutorizacion");
    }

    @Test
    @DisplayName("RN-07 acepta habitaciones listas o una excepción completa")
    void habitacionLista() {
        Escenario e = escenario();
        for (String estado : List.of("LIMPIA", "INSPECCIONADA")) {
            enumerado(e.m, e.habitacion, "estadoLimpieza", "EstadoLimpieza", estado);
            assertPasa(e.m, "habitacionLista");
        }
        for (String estado : List.of("OCUPADA", "SUCIA")) {
            enumerado(e.m, e.habitacion, "estadoLimpieza", "EstadoLimpieza", estado);
            assertViola(e.m, "habitacionLista");
        }
        poner(e.estancia, "autorizacionHabitacion", true);
        assertViola(e.m, "habitacionLista");
        evidencia(e.estancia, "Habitacion", e.usuario);
        assertPasa(e.m, "habitacionLista");
    }

    @Test
    @DisplayName("La habitación de la estancia debe estar en una línea de su reserva")
    void habitacionCorrespondeReserva() {
        Escenario e = escenario();
        EObject otra = objeto(e.m, "Habitacion");
        EObject linea = objeto(e.m, "ReservaHabitacion");
        poner(linea, "reserva", e.reserva);
        poner(linea, "habitacion", otra);
        assertViola(e.m, "habitacionCorrespondeReserva");
        poner(linea, "habitacion", e.habitacion);
        assertPasa(e.m, "habitacionCorrespondeReserva");
    }

    @Test
    @DisplayName("Los estados de estancia activa y finalizada son coherentes")
    void estadoEstanciaCoherente() {
        Escenario e = escenario();
        estados(e, "EN_CASA", "OCUPADA", "ABIERTO", "0");
        assertPasa(e.m, "estadoEstanciaCoherente");
        for (String estadoHabitacion : List.of("LIMPIA", "INSPECCIONADA", "SUCIA")) {
            estados(e, "EN_CASA", estadoHabitacion, "ABIERTO", "0");
            assertViola(e.m, "estadoEstanciaCoherente");
        }
        estados(e, "CONFIRMADA", "OCUPADA", "ABIERTO", "0");
        assertViola(e.m, "estadoEstanciaCoherente");

        poner(e.estancia, "salidaReal", LocalDateTime.parse("2026-01-11T11:00"));
        for (String estadoHabitacion : List.of("LIMPIA", "INSPECCIONADA", "OCUPADA")) {
            estados(e, "FINALIZADA", estadoHabitacion, "CERRADO", "0");
            assertPasa(e.m, "estadoEstanciaCoherente");
        }
        estados(e, "FINALIZADA", "SUCIA", "SALDO_PENDIENTE", "25.00");
        assertPasa(e.m, "estadoEstanciaCoherente");
        poner(e.estancia, "salidaReal", LocalDateTime.parse("2026-01-09T11:00"));
        assertViola(e.m, "estadoEstanciaCoherente");
        poner(e.estancia, "salidaReal", LocalDateTime.parse("2026-01-11T11:00"));
        estados(e, "CONFIRMADA", "LIMPIA", "CERRADO", "0");
        assertViola(e.m, "estadoEstanciaCoherente");
        estados(e, "FINALIZADA", "LIMPIA", "ABIERTO", "0");
        assertViola(e.m, "estadoEstanciaCoherente");
        estados(e, "FINALIZADA", "LIMPIA", "CERRADO", "5.00");
        assertViola(e.m, "estadoEstanciaCoherente");
    }

    @Test
    @DisplayName("El saldo coincide exactamente con cargos menos pagos y nunca es negativo")
    void saldoFolioConsistente() {
        Escenario e = escenario();
        movimiento(e, "Cargo", "100.00", UUID.randomUUID());
        movimiento(e, "Pago", "40.00", UUID.randomUUID());
        poner(e.folio, "saldo", new BigDecimal("60.00"));
        assertPasa(e.m, "saldoFolioConsistente");
        poner(e.folio, "saldo", new BigDecimal("59.99"));
        assertViola(e.m, "saldoFolioConsistente");
        poner(e.folio, "saldo", new BigDecimal("-1.00"));
        assertViola(e.m, "saldoFolioConsistente");

        Escenario sobrepago = escenario();
        movimiento(sobrepago, "Cargo", "10.00", UUID.randomUUID());
        movimiento(sobrepago, "Pago", "11.00", UUID.randomUUID());
        poner(sobrepago.folio, "saldo", new BigDecimal("-1.00"));
        assertViola(sobrepago.m, "saldoFolioConsistente");
    }

    @Test
    @DisplayName("El estado del folio depende de salida y saldo")
    void estadoFolioConsistente() {
        Escenario e = escenario();
        estadoFolio(e, null, "0", "ABIERTO", true);
        estadoFolio(e, null, "0", "CERRADO", false);
        estadoFolio(e, "2026-01-11T12:00", "0", "CERRADO", true);
        estadoFolio(e, "2026-01-11T12:00", "10.00", "SALDO_PENDIENTE", true);
        estadoFolio(e, "2026-01-11T12:00", "10.00", "CERRADO", false);
        estadoFolio(e, "2026-01-11T12:00", "0", "SALDO_PENDIENTE", false);
    }

    @Test
    @DisplayName("Cargo y pago deben tener monto estrictamente positivo")
    void movimientosPositivos() {
        for (String clase : List.of("Cargo", "Pago")) {
            String invariante = clase.equals("Cargo") ? "cargoPositivo" : "pagoPositivo";
            for (String invalido : List.of("0", "-0.01", "-10")) {
                ModeloReservas m = ModeloReservas.vacio();
                EObject movimiento = objeto(m, clase);
                poner(movimiento, "monto", new BigDecimal(invalido));
                assertViola(m, invariante);
            }
            ModeloReservas m = ModeloReservas.vacio();
            EObject movimiento = objeto(m, clase);
            poner(movimiento, "monto", new BigDecimal("0.01"));
            assertPasa(m, invariante);
        }
    }

    @Test
    @DisplayName("Un pago exige bitácora completa y monto canónico de escala dos")
    void pagoAuditado() {
        ModeloReservas m = ModeloReservas.vacio();
        EObject pago = objeto(m, "Pago");
        poner(pago, "monto", new BigDecimal("12.30"));
        assertViola(m, "pagoAuditado");

        EObject bitacora = objeto(m, "Bitacora");
        poner(bitacora, "entidad", "pago");
        poner(bitacora, "entidadId", id(pago));
        poner(bitacora, "accion", "REGISTRAR");
        assertViola(m, "pagoAuditado");
        poner(bitacora, "campo", "monto");
        poner(bitacora, "valorAnterior", "");
        poner(bitacora, "valorNuevo", "12.3");
        assertViola(m, "pagoAuditado");
        poner(bitacora, "valorNuevo", "12.30");
        assertPasa(m, "pagoAuditado");
    }

    @Test
    @DisplayName("operacionId es único por tipo, no entre tipos")
    void operacionesIdUnicasPorTipo() {
        UUID compartido = UUID.randomUUID();
        Escenario valido = escenario();
        movimiento(valido, "Cargo", "10", compartido);
        movimiento(valido, "Pago", "10", compartido);
        assertPasa(valido.m, "operacionesIdUnicasPorTipo");

        for (String clase : List.of("Cargo", "Pago")) {
            Escenario duplicado = escenario();
            movimiento(duplicado, clase, "10", compartido);
            movimiento(duplicado, clase, "20", compartido);
            assertViola(duplicado.m, "operacionesIdUnicasPorTipo");
        }
    }

    private static Escenario escenario() {
        ModeloReservas m = ModeloReservas.vacio();
        EObject propiedad = objeto(m, "Propiedad");
        poner(propiedad, "horaCheckIn", LocalTime.of(15, 0));
        poner(propiedad, "horaCheckOut", LocalTime.of(12, 0));
        EObject reserva = objeto(m, "Reserva");
        EObject habitacion = objeto(m, "Habitacion");
        EObject estancia = objeto(m, "Estancia");
        EObject folio = objeto(m, "Folio");
        EObject usuario = objeto(m, "Usuario");
        poner(estancia, "llegadaReal", LocalDateTime.parse("2026-01-10T15:00"));
        poner(estancia, "propiedad", propiedad);
        poner(estancia, "reserva", reserva);
        poner(estancia, "habitacion", habitacion);
        poner(estancia, "folio", folio);
        estados(new Escenario(m, propiedad, reserva, habitacion, estancia, folio, usuario),
                "EN_CASA", "OCUPADA", "ABIERTO", "0");
        return new Escenario(m, propiedad, reserva, habitacion, estancia, folio, usuario);
    }

    private static EObject movimiento(Escenario e, String clase, String monto, UUID operacionId) {
        EObject movimiento = objeto(e.m, clase);
        poner(movimiento, "monto", new BigDecimal(monto));
        poner(movimiento, "operacionId", operacionId);
        poner(movimiento, "folio", e.folio);
        return movimiento;
    }

    private static void estados(Escenario e, String reserva, String habitacion, String folio, String saldo) {
        enumerado(e.m, e.reserva, "estado", "EstadoReserva", reserva);
        enumerado(e.m, e.habitacion, "estadoLimpieza", "EstadoLimpieza", habitacion);
        enumerado(e.m, e.folio, "estado", "EstadoFolio", folio);
        poner(e.folio, "saldo", new BigDecimal(saldo));
    }

    private static void estadoFolio(Escenario e, String salida, String saldo, String estado, boolean pasa) {
        poner(e.estancia, "salidaReal", salida == null ? null : LocalDateTime.parse(salida));
        poner(e.folio, "saldo", new BigDecimal(saldo));
        enumerado(e.m, e.folio, "estado", "EstadoFolio", estado);
        if (pasa) {
            assertPasa(e.m, "estadoFolioConsistente");
        } else {
            assertViola(e.m, "estadoFolioConsistente");
        }
    }

    private static void evidencia(EObject estancia, String sufijo, EObject usuario) {
        poner(estancia, "autorizacion" + sufijo, true);
        poner(estancia, "autorizacion" + sufijo + "Por", usuario);
        poner(estancia, "autorizacion" + sufijo + "En", LocalDateTime.parse("2026-01-10T14:50"));
        poner(estancia, "motivoAutorizacion" + sufijo, "Excepción aprobada");
    }

    private static EObject objeto(ModeloReservas m, String clase) {
        EObject objeto = m.nuevo(clase);
        poner(objeto, "id", UUID.randomUUID());
        return m.agregar(objeto);
    }

    private static UUID id(EObject objeto) {
        return (UUID) V.crudo(objeto, "id");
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
        assertTrue(reporte.todas().stream().allMatch(v -> v.invariante().equals(nombre)));
    }

    private record Escenario(ModeloReservas m, EObject propiedad, EObject reserva, EObject habitacion,
            EObject estancia, EObject folio, EObject usuario) {
    }
}

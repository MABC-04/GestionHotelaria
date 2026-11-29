package com.hotel.pms.modelo.validacion;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalDateTime;

import org.eclipse.emf.ecore.EObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.hotel.pms.modelo.ModeloReservas;
import com.hotel.pms.modelo.fixture.FixtureReservas;

class RetencionInventarioTest {

    @Test
    @DisplayName("DEC-04 fija el TTL en exactamente diez minutos")
    void ttlExacto() {
        ModeloReservas m = FixtureReservas.construir();
        EObject retencion = retencion(m);

        assertPasa(m, "ttlDiezMinutos");
        V.poner(retencion, "expiraEn", LocalDateTime.parse("2026-01-05T08:09:59"));
        assertViola(m, "ttlDiezMinutos");
        V.poner(retencion, "expiraEn", LocalDateTime.parse("2026-01-05T08:10:01"));
        assertViola(m, "ttlDiezMinutos");
    }

    @Test
    @DisplayName("El rango retenido es semiabierto y no puede ser vacío ni inverso")
    void fechasCoherentes() {
        ModeloReservas m = FixtureReservas.construir();
        EObject retencion = retencion(m);

        assertPasa(m, "fechasRetencionCoherentes");
        V.poner(retencion, "fechaSalida", LocalDate.parse("2026-01-20"));
        assertViola(m, "fechasRetencionCoherentes");
        V.poner(retencion, "fechaSalida", LocalDate.parse("2026-01-19"));
        assertViola(m, "fechasRetencionCoherentes");
    }

    @Test
    @DisplayName("Cada retención representa una habitación concreta del tipo declarado")
    void habitacionConcretaYTipoCoherente() {
        ModeloReservas m = FixtureReservas.construir();
        EObject retencion = retencion(m);

        assertPasa(m, "habitacionRetenidaCoherente");
        V.poner(retencion, "cantidad", 2);
        assertViola(m, "habitacionRetenidaCoherente");
        V.poner(retencion, "cantidad", 1);
        V.poner(retencion, "habitacion", m.de("Habitacion").get(2));
        assertViola(m, "habitacionRetenidaCoherente");
    }

    @Test
    @DisplayName("El consumo exige instante, reserva y línea de la misma habitación y rango")
    void consumoTrazable() {
        ModeloReservas m = FixtureReservas.construir();
        EObject retencion = retencion(m);

        assertPasa(m, "estadoRetencionCoherente");
        V.poner(retencion, "estado", m.literal("EstadoRetencion", "CONSUMIDA"));
        assertViola(m, "estadoRetencionCoherente");
        V.poner(retencion, "consumidaEn", LocalDateTime.parse("2026-01-05T08:05"));
        assertPasa(m, "estadoRetencionCoherente");
        V.poner(retencion, "consumidaEn", LocalDateTime.parse("2026-01-05T08:10"));
        assertViola(m, "estadoRetencionCoherente");
        V.poner(retencion, "consumidaEn", LocalDateTime.parse("2026-01-05T08:05"));
        V.poner(retencion, "fechaSalida", LocalDate.parse("2026-01-23"));
        assertViola(m, "estadoRetencionCoherente");
    }

    @Test
    @DisplayName("Los estados no consumidos no admiten una fecha de consumo")
    void estadosNoConsumidos() {
        for (String estado : new String[] {"ACTIVA", "EXPIRADA", "LIBERADA"}) {
            ModeloReservas m = FixtureReservas.construir();
            EObject retencion = retencion(m);
            V.poner(retencion, "estado", m.literal("EstadoRetencion", estado));
            assertPasa(m, "estadoRetencionCoherente");
            V.poner(retencion, "consumidaEn", LocalDateTime.parse("2026-01-05T08:05"));
            assertViola(m, "estadoRetencionCoherente");
        }
    }

    private static EObject retencion(ModeloReservas m) {
        return m.de("RetencionInventario").getFirst();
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
}

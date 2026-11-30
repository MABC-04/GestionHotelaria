package com.hotel.pms.modelo.validacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.hotel.pms.modelo.ModeloReservas;

class PrivacidadHuespedTest {

    @Test
    @DisplayName("Huesped declara preferencias como String opcional")
    void preferenciasEsStringOpcional() {
        ModeloReservas modelo = ModeloReservas.vacio();

        EStructuralFeature preferencias = modelo.clase("Huesped").getEStructuralFeature("preferencias");

        assertNotNull(preferencias);
        assertEquals("EString", preferencias.getEType().getName());
        assertEquals(0, preferencias.getLowerBound());
        assertEquals(1, preferencias.getUpperBound());
    }

    @Test
    @DisplayName("RN-15 exige borrar notas y preferencias al anonimizar")
    void derechoDeSupresionBorraNotasYPreferencias() {
        ModeloReservas modelo = ModeloReservas.vacio();
        EObject huesped = modelo.nuevo("Huesped");
        V.poner(huesped, "id", UUID.randomUUID());
        modelo.agregar(huesped);

        V.poner(huesped, "notas", "Nota interna");
        V.poner(huesped, "preferencias", "Almohada firme");
        assertPasa(modelo, "derechoDeSupresion");

        V.poner(huesped, "solicitudSupresion", true);
        assertViola(modelo, "derechoDeSupresion");

        V.poner(huesped, "datosAnonimizados", true);
        assertViola(modelo, "derechoDeSupresion");

        V.poner(huesped, "notas", null);
        assertViola(modelo, "derechoDeSupresion");

        V.poner(huesped, "preferencias", null);
        V.poner(huesped, "notas", "Nota interna");
        assertViola(modelo, "derechoDeSupresion");

        V.poner(huesped, "notas", null);
        assertPasa(modelo, "derechoDeSupresion");
    }

    private static Reporte ejecutar(ModeloReservas modelo, String nombre) {
        Invariante invariante = CatalogoInvariantes.todos().stream()
                .filter(i -> i.nombre().equals(nombre))
                .findFirst()
                .orElseThrow();
        Reporte reporte = new Reporte();
        invariante.chequeo().accept(modelo, reporte);
        return reporte;
    }

    private static void assertPasa(ModeloReservas modelo, String nombre) {
        Reporte reporte = ejecutar(modelo, nombre);
        assertTrue(reporte.todas().isEmpty(), () -> nombre + " produjo: " + reporte.todas());
    }

    private static void assertViola(ModeloReservas modelo, String nombre) {
        Reporte reporte = ejecutar(modelo, nombre);
        assertFalse(reporte.todas().isEmpty(), () -> nombre + " debía producir una violación");
        assertTrue(reporte.todas().stream().allMatch(v -> v.invariante().equals(nombre)));
    }
}

package com.hotel.pms.modelo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.emf.ecore.EClass;
import org.eclipse.emf.ecore.EClassifier;
import org.eclipse.emf.ecore.EDataType;
import org.eclipse.emf.ecore.EEnum;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Verifica la integridad estructural de {@code reservas.ecore}.
 *
 * <p>Un XMI de Ecore escrito a mano es propenso a erratas: referencias no
 * resueltas, opuestos asimétricos, tipos inexistentes. Esta batería actúa como
 * compilador del metamodelo.</p>
 */
class MetamodeloTest {

    @Test
    @DisplayName("El metamodelo declara 24 clases, 12 enumeraciones y 5 tipos de dato")
    void composicionDelMetamodelo() {
        EPackage paquete = ModeloReservas.vacio().paquete();

        long clases = paquete.getEClassifiers().stream().filter(c -> c instanceof EClass).count();
        long enums = paquete.getEClassifiers().stream().filter(c -> c instanceof EEnum).count();
        long tipos = paquete.getEClassifiers().stream()
                .filter(c -> c instanceof EDataType && !(c instanceof EEnum))
                .count();

        assertEquals(24, clases, "clases");
        assertEquals(12, enums, "enumeraciones");
        assertEquals(5, tipos, "tipos de dato");
        assertEquals("http://www.hotel.com/pms/reservas", paquete.getNsURI());
    }

    @Test
    @DisplayName("Ninguna referencia queda sin resolver (eType proxy)")
    void referenciasResueltas() {
        EPackage paquete = ModeloReservas.vacio().paquete();
        List<String> problemas = new ArrayList<>();

        for (EClassifier c : paquete.getEClassifiers()) {
            if (!(c instanceof EClass eClass)) {
                continue;
            }
            for (EStructuralFeature f : eClass.getEStructuralFeatures()) {
                assertNotNull(f.getEType(), () -> "Sin tipo: " + eClass.getName() + "." + f.getName());
                if (f.getEType().eIsProxy()) {
                    problemas.add(eClass.getName() + "." + f.getName());
                }
            }
        }

        assertTrue(problemas.isEmpty(), () -> "Referencias sin resolver: " + problemas);
    }

    @Test
    @DisplayName("Todo par de referencias opuestas declara el opuesto recíproco")
    void opuestosSimetricos() {
        EPackage paquete = ModeloReservas.vacio().paquete();
        List<String> problemas = new ArrayList<>();

        for (EClassifier c : paquete.getEClassifiers()) {
            if (!(c instanceof EClass eClass)) {
                continue;
            }
            for (EStructuralFeature f : eClass.getEStructuralFeatures()) {
                if (!(f instanceof EReference ref) || ref.getEOpposite() == null) {
                    continue;
                }
                if (ref.getEOpposite().getEOpposite() != ref) {
                    problemas.add(eClass.getName() + "." + f.getName());
                }
                assertSame(ref.getEType(), ref.getEOpposite().getEContainingClass(),
                        () -> "El opuesto de " + eClass.getName() + "." + f.getName() + " apunta a otra clase");
            }
        }

        assertTrue(problemas.isEmpty(), () -> "Opuestos asimétricos: " + problemas);
    }

    @Test
    @DisplayName("Las enumeraciones del §3.3 existen con sus literales")
    void enumeracionesDelPlan() {
        ModeloReservas m = ModeloReservas.vacio();

        assertEquals(7, m.enumeracion("EstadoReserva").getELiterals().size());
        assertEquals(6, m.enumeracion("EstadoLimpieza").getELiterals().size());
        assertEquals(3, m.enumeracion("PlanTarifario").getELiterals().size());
        assertEquals(7, m.enumeracion("TipoCanal").getELiterals().size());
        assertEquals(4, m.enumeracion("TipoGarantia").getELiterals().size());
        assertEquals(4, m.enumeracion("EstadoRetencion").getELiterals().size());
        assertEquals(4, m.enumeracion("MotivoBloqueo").getELiterals().size());
        assertEquals(3, m.enumeracion("EstadoFolio").getELiterals().size());
        assertEquals(4, m.enumeracion("MetodoPago").getELiterals().size());
        assertEquals(4, m.enumeracion("TipoDocumento").getELiterals().size());
        assertEquals(3, m.enumeracion("EstadoGrupo").getELiterals().size());
        assertEquals(19, m.enumeracion("Permiso").getELiterals().size());
        assertEquals("RESERVA_CONFIRMAR", m.literal("Permiso", "RESERVA_CONFIRMAR").getName());
        assertEquals("ESTANCIA_LEER", m.literal("Permiso", "ESTANCIA_LEER").getName());
        assertEquals("FOLIO_LEER", m.literal("Permiso", "FOLIO_LEER").getName());
        assertEquals("ESTANCIA_EXCEPCION_AUTORIZAR",
                m.literal("Permiso", "ESTANCIA_EXCEPCION_AUTORIZAR").getName());
    }

    @Test
    @DisplayName("Folio exige una estancia y Estancia conserva las tres evidencias de autorización")
    void estructuraDeEstanciaYFolio() {
        ModeloReservas m = ModeloReservas.vacio();

        assertEquals(1, m.clase("Folio").getEStructuralFeature("estancia").getLowerBound());
        comprobarGrupoEvidencia(m, "autorizacionSupervisor", "autorizacionSupervisorPor",
                "autorizacionSupervisorEn", "motivoAutorizacionSupervisor");
        comprobarGrupoEvidencia(m, "autorizacionHabitacion", "autorizacionHabitacionPor",
                "autorizacionHabitacionEn", "motivoAutorizacionHabitacion");
        comprobarGrupoEvidencia(m, "autorizacionSalidaTardia", "autorizacionSalidaTardiaPor",
                "autorizacionSalidaTardiaEn", "motivoAutorizacionSalidaTardia");
    }

    @Test
    @DisplayName("Cargo y Pago exigen operacionId de tipo UUID")
    void identificadoresDeOperacionObligatorios() {
        ModeloReservas m = ModeloReservas.vacio();
        for (String clase : List.of("Cargo", "Pago")) {
            EStructuralFeature operacionId = m.clase(clase).getEStructuralFeature("operacionId");
            assertNotNull(operacionId, clase + ".operacionId");
            assertEquals(1, operacionId.getLowerBound(), clase + ".operacionId lowerBound");
            assertEquals("UUID", operacionId.getEType().getName(), clase + ".operacionId tipo");
        }
    }

    @Test
    @DisplayName("La retención exige una habitación concreta y conserva tipo y reserva")
    void estructuraDeRetencionInventario() {
        ModeloReservas m = ModeloReservas.vacio();
        EReference habitacion = (EReference) m.clase("RetencionInventario").getEStructuralFeature("habitacion");

        assertNotNull(habitacion);
        assertEquals(1, habitacion.getLowerBound());
        assertEquals("Habitacion", habitacion.getEType().getName());
        assertEquals("retenciones", habitacion.getEOpposite().getName());
        assertNotNull(m.clase("RetencionInventario").getEStructuralFeature("tipoHabitacion"));
        assertNotNull(m.clase("RetencionInventario").getEStructuralFeature("reserva"));
        assertEquals(-1, m.clase("Reserva").getEStructuralFeature("retenciones").getUpperBound(),
                "Una reserva puede consumir una retención por cada habitación concreta");
    }

    private void comprobarGrupoEvidencia(ModeloReservas m, String bit, String actor, String fecha, String motivo) {
        for (String nombre : List.of(bit, actor, fecha, motivo)) {
            assertNotNull(m.clase("Estancia").getEStructuralFeature(nombre), "Estancia." + nombre);
        }
        assertEquals(1, m.clase("Estancia").getEStructuralFeature(bit).getLowerBound(), "Estancia." + bit);
    }
}

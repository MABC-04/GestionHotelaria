package com.hotel.pms.publico;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.time.LocalDate;
import java.util.Arrays;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import jakarta.validation.Validation;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.hotel.pms.publico.ContratoPublicoDto.CrearReserva;
import com.hotel.pms.publico.ContratoPublicoDto.EstadoReserva;
import com.hotel.pms.publico.ContratoPublicoDto.PreRegistro;

@DisplayName("S5.2: controladores públicos permitidos pero credencialados en servicio")
class ContratoControladoresPublicosTest {

    @Test
    @DisplayName("los recursos públicos permanecen exclusivamente bajo /api/publico")
    void rutasPublicasAisladas() {
        assertEquals("/api/publico", ruta(ReservaPublicaController.class));
        assertEquals("/api/publico/pre-registros",
                ruta(PreRegistroPublicoController.class));
        assertEquals("/api/publico/pagos",
                ruta(com.hotel.pms.pago.PagoPublicoController.class));
    }

    @Test
    @DisplayName("estado de reserva delega Authorization al servicio sin autenticar por código")
    void estadoExigeCredencialEnServicio() {
        ReservaPublicaService servicio = mock(ReservaPublicaService.class);
        EstadoReserva esperado = new EstadoReserva("PENDIENTE", null, "PENDIENTE");
        when(servicio.estadoReserva("Publico token")).thenReturn(esperado);

        EstadoReserva real = new ReservaPublicaController(servicio)
                .estado("Publico token");

        assertEquals(esperado, real);
        verify(servicio).estadoReserva("Publico token");
    }

    @Test
    @DisplayName("pre-registro propaga credencial e idempotencia al servicio")
    void preRegistroExigeCredencialEIdempotencia() {
        PreRegistroPublicoService servicio = mock(PreRegistroPublicoService.class);
        var solicitud = new ContratoPublicoDto.CompletarPreRegistro(
                java.time.LocalTime.of(16, 0), true, "2026-11");
        PreRegistro esperado = new PreRegistro(
                "COMPLETADO", java.time.LocalTime.of(16, 0), true, "2026-11");
        when(servicio.completar("Publico token", "operacion-1", solicitud))
                .thenReturn(esperado);

        PreRegistro real = new PreRegistroPublicoController(servicio)
                .completar("Publico token", "operacion-1", solicitud);

        assertEquals(esperado, real);
        verify(servicio).completar("Publico token", "operacion-1", solicitud);
    }

    @Test
    @DisplayName("el contrato público exige consentimiento de tratamiento desde el servidor")
    void consentimientoObligatorioEnContrato() {
        var validador = Validation.buildDefaultValidatorFactory().getValidator();
        var sinConsentimiento = new CrearReserva(
                "Ana Torres", "ana@example.com", null, 1, 0, false, true);
        var conConsentimiento = new CrearReserva(
                "Ana Torres", "ana@example.com", null, 1, 0, true, false);

        assertFalse(validador.validate(sinConsentimiento).isEmpty());
        assertTrue(validador.validate(conConsentimiento).isEmpty());
    }

    @Test
    @DisplayName("ningún endpoint público admite token como query parameter")
    void tokenNuncaEnUrl() {
        for (Class<?> controlador : new Class<?>[] {
                ReservaPublicaController.class,
                PreRegistroPublicoController.class,
                com.hotel.pms.pago.PagoPublicoController.class }) {
            for (Method metodo : controlador.getDeclaredMethods()) {
                Arrays.stream(metodo.getParameters()).forEach(parametro -> {
                    RequestParam consulta = parametro.getAnnotation(RequestParam.class);
                    if (consulta != null) {
                        String nombre = consulta.name().isBlank()
                                ? consulta.value() : consulta.name();
                        assertFalse(nombre.toLowerCase().contains("token"));
                        assertFalse(nombre.toLowerCase().contains("credencial"));
                    }
                    RequestHeader cabecera = parametro.getAnnotation(RequestHeader.class);
                    if (cabecera != null && parametro.getType().equals(String.class)) {
                        String nombre = cabecera.name().isBlank()
                                ? cabecera.value() : cabecera.name();
                        assertTrue(!nombre.isBlank());
                    }
                });
            }
        }
    }

    @Test
    @DisplayName("disponibilidad pública no recibe ni devuelve identificadores físicos")
    void disponibilidadNoExponeHabitacion() {
        var opcion = new ContratoPublicoDto.Opcion(
                "STD", "Estándar", "WEB", "FLEXIBLE",
                1, 0, 0, 0, 2,
                new java.math.BigDecimal("100.00"),
                new java.math.BigDecimal("12.00"),
                new java.math.BigDecimal("112.00"), "USD");
        var respuesta = new ContratoPublicoDto.Disponibilidad(
                LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 2),
                1, java.util.List.of(opcion));

        assertEquals(0, Arrays.stream(opcion.getClass().getRecordComponents())
                .filter(c -> c.getName().toLowerCase().contains("habitacion")
                        || c.getName().equalsIgnoreCase("id"))
                .count());
        assertEquals(2, respuesta.opciones().get(0).disponibles());
    }

    private static String ruta(Class<?> tipo) {
        return tipo.getAnnotation(RequestMapping.class).value()[0];
    }
}

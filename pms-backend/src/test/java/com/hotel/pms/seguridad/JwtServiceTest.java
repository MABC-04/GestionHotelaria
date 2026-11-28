package com.hotel.pms.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class JwtServiceTest {

    private static final String SECRETO = "clave-de-prueba-con-al-menos-32-caracteres-seguros";

    private final JwtService servicio = new JwtService(SECRETO);

    @Test
    @DisplayName("El token conserva id, usuario y permisos")
    void idaYVuelta() {
        UsuarioAutenticado usuario = new UsuarioAutenticado(
                UUID.randomUUID(), "gerente", List.of("RESERVA_CREAR", "DESCUENTO_APROBAR"));

        UsuarioAutenticado leido = servicio.validar(servicio.generar(usuario));

        assertEquals(usuario, leido);
    }

    @Test
    @DisplayName("Un token manipulado se rechaza")
    void tokenInvalido() {
        assertThrows(RuntimeException.class, () -> servicio.validar("token.no.valido"));
    }
}

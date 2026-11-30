package com.hotel.pms.calendario;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.hotel.pms.comun.AccesoDenegadoException;
import com.hotel.pms.comun.RangoInvalidoException;
import com.hotel.pms.seguridad.UsuarioAutenticado;

class CalendarioServiceTest {

    private static final LocalDate DESDE = LocalDate.of(2026, 11, 20);
    private static final UUID USUARIO =
            UUID.fromString("00000000-0000-0000-0000-000000000802");

    @Test
    @DisplayName("Valida permiso, días y estado antes de consultar PostgreSQL")
    void validacionesTempranas() {
        JdbcClient jdbc = Mockito.mock(JdbcClient.class);
        CalendarioService servicio = new CalendarioService(jdbc);
        UsuarioAutenticado sinPermiso =
                new UsuarioAutenticado(USUARIO, "consulta", List.of("RESERVA_VER"));
        UsuarioAutenticado autorizado =
                new UsuarioAutenticado(USUARIO, "recepcion", List.of("REPORTE_VER"));

        assertThrows(AccesoDenegadoException.class,
                () -> servicio.consultar(DESDE, 7, null, null, null, sinPermiso));
        assertThrows(AccesoDenegadoException.class,
                () -> servicio.consultar(DESDE, 7, null, null, null, null));
        assertThrows(RangoInvalidoException.class,
                () -> servicio.consultar(DESDE, 8, null, null, null, autorizado));
        assertThrows(RangoInvalidoException.class,
                () -> servicio.consultar(DESDE, 7, null, -1,
                        null, null, autorizado));
        assertThrows(RangoInvalidoException.class,
                () -> servicio.consultar(DESDE, 7, null, null, "CANCELADA", autorizado));

        verifyNoInteractions(jdbc);
    }
}

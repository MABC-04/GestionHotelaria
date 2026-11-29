package com.hotel.pms.retencion;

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
import com.hotel.pms.seguridad.UsuarioAutenticado;

class RetencionServiceTest {

    private static final UUID ID = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UsuarioAutenticado SIN_PERMISO =
            new UsuarioAutenticado(ID, "consulta", List.of("RESERVA_VER"));

    @Test
    @DisplayName("Crear, consultar y liberar exigen RESERVA_CREAR antes de tocar PostgreSQL")
    void exigePermisoEnTodosLosEndpoints() {
        JdbcClient jdbc = Mockito.mock(JdbcClient.class);
        RetencionService servicio = new RetencionService(jdbc);
        CrearRetencionRequest solicitud = new CrearRetencionRequest(
                UUID.randomUUID(), UUID.randomUUID(),
                LocalDate.of(2027, 1, 10), LocalDate.of(2027, 1, 12));

        assertThrows(AccesoDenegadoException.class,
                () -> servicio.crear(solicitud, SIN_PERMISO));
        assertThrows(AccesoDenegadoException.class,
                () -> servicio.obtener(ID, SIN_PERMISO));
        assertThrows(AccesoDenegadoException.class,
                () -> servicio.liberar(ID, SIN_PERMISO));
        assertThrows(AccesoDenegadoException.class,
                () -> servicio.obtener(ID, null));

        verifyNoInteractions(jdbc);
    }
}

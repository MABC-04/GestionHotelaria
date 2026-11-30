package com.hotel.pms.inventario;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;

import java.math.BigDecimal;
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

class InventarioServiceTest {

    private static final UsuarioAutenticado SIN_PERMISO = new UsuarioAutenticado(
            UUID.fromString("00000000-0000-0000-0000-000000000802"),
            "recepcion", List.of("REPORTE_VER"));

    @Test
    @DisplayName("Escrituras exigen TARIFA_MODIFICAR antes de tocar PostgreSQL")
    void permisoEscrituras() {
        JdbcClient jdbc = Mockito.mock(JdbcClient.class);
        InventarioService servicio = new InventarioService(jdbc);
        GuardarTarifaRequest solicitud = solicitud(
                LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 31), 1, 0);

        assertThrows(AccesoDenegadoException.class,
                () -> servicio.crear(solicitud, SIN_PERMISO));
        assertThrows(AccesoDenegadoException.class,
                () -> servicio.modificar(UUID.randomUUID(), solicitud, SIN_PERMISO));
        assertThrows(AccesoDenegadoException.class,
                () -> servicio.cambiarEstado(UUID.randomUUID(),
                        new CambiarEstadoTarifaRequest(true), SIN_PERMISO));
        assertThrows(AccesoDenegadoException.class,
                () -> servicio.crear(solicitud, null));
        verifyNoInteractions(jdbc);
    }

    @Test
    @DisplayName("Vigencia y estancia incoherentes fallan antes de consultar catálogos")
    void validaRangos() {
        JdbcClient jdbc = Mockito.mock(JdbcClient.class);
        InventarioService servicio = new InventarioService(jdbc);
        UsuarioAutenticado autorizado = new UsuarioAutenticado(
                SIN_PERMISO.id(), "gerente", List.of("TARIFA_MODIFICAR"));

        assertThrows(RangoInvalidoException.class, () -> servicio.crear(
                solicitud(LocalDate.of(2027, 2, 1), LocalDate.of(2027, 1, 31), 1, 0),
                autorizado));
        assertThrows(RangoInvalidoException.class, () -> servicio.crear(
                solicitud(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 31), 3, 2),
                autorizado));
        verifyNoInteractions(jdbc);
    }

    private static GuardarTarifaRequest solicitud(LocalDate inicio, LocalDate fin,
            int minima, int maxima) {
        return new GuardarTarifaRequest("PRUEBA", "Tarifa prueba", "DOBLE",
                "MODERADA", "DESAYUNO", inicio, fin, minima, maxima, 0,
                new BigDecimal("100.00"), new BigDecimal("16.00"));
    }
}

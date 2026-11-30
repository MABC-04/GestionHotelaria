package com.hotel.pms.disponibilidad;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;

import com.hotel.pms.comun.RelojConfig;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.hotel.pms.comun.RangoInvalidoException;
import com.hotel.pms.seguridad.JwtService;
import com.hotel.pms.seguridad.UsuarioDetailsService;

@WebMvcTest(DisponibilidadController.class)
@Import(RelojConfig.class)
@WithMockUser
class DisponibilidadControllerTest {

    private static final LocalDate DESDE = LocalDate.of(2026, 11, 20);
    private static final LocalDate HASTA = LocalDate.of(2026, 11, 23);

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private JwtService jwt;

    @MockitoBean
    private UsuarioDetailsService usuarios;

    @MockitoBean
    private DisponibilidadService servicio;

    @Test
    @DisplayName("GET /api/disponibilidad devuelve habitaciones con desglose y total")
    void disponibilidad() throws Exception {
        when(servicio.consultar(DESDE, HASTA, null)).thenReturn(new DisponibilidadDto(
                DESDE, HASTA, 3, "USD", List.of(new HabitacionDisponibleDto(
                        UUID.randomUUID(), "101", "DOBLE", "Habitación doble", "TAR-DOBLE-2026", 3,
                        List.of(new PrecioNocheDto(DESDE, new BigDecimal("100.00"),
                                new BigDecimal("16.00"), new BigDecimal("16.00"))),
                        new BigDecimal("300.00"), new BigDecimal("48.00"), new BigDecimal("348.00"),
                        false, List.of(), true, 1))));

        mvc.perform(get("/api/disponibilidad").param("desde", "2026-11-20").param("hasta", "2026-11-23"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.noches").value(3))
                .andExpect(jsonPath("$.moneda").value("USD"))
                .andExpect(jsonPath("$.habitaciones[0].numero").value("101"))
                .andExpect(jsonPath("$.habitaciones[0].preciosPorNoche[0].fecha").value("2026-11-20"))
                .andExpect(jsonPath("$.habitaciones[0].total").value(348.00))
                .andExpect(jsonPath("$.habitaciones[0].sinPrecio").value(false));
    }

    @Test
    @DisplayName("Un rango inválido responde 400 con código RANGO_INVALIDO")
    void rangoInvalido() throws Exception {
        when(servicio.consultar(HASTA, DESDE, null))
                .thenThrow(new RangoInvalidoException("La fecha de entrada debe ser anterior a la de salida"));

        mvc.perform(get("/api/disponibilidad").param("desde", "2026-11-23").param("hasta", "2026-11-20"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("RANGO_INVALIDO"));
    }
}

package com.hotel.pms.tablero;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;

import com.hotel.pms.comun.RelojConfig;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.hotel.pms.seguridad.JwtService;
import com.hotel.pms.seguridad.UsuarioDetailsService;

@WebMvcTest(TableroController.class)
@Import(RelojConfig.class)
@WithMockUser
class TableroControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private JwtService jwt;

    @MockitoBean
    private UsuarioDetailsService usuarios;

    @MockitoBean
    private TableroService servicio;

    @Test
    @DisplayName("GET /api/tablero devuelve ocupación, limpieza y movimientos del día")
    void tablero() throws Exception {
        when(servicio.resumen(null)).thenReturn(new TableroDto(
                LocalDate.of(2026, 11, 18), 4, 1, 3, new BigDecimal("25.0"),
                Map.of("LIMPIA", 3L, "INSPECCIONADA", 1L),
                List.of(new MovimientoDto("ABC12345", "Ana Torres", "101", "CONFIRMADA")),
                List.of()));

        mvc.perform(get("/api/tablero"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fecha").value("2026-11-18"))
                .andExpect(jsonPath("$.habitacionesTotales").value(4))
                .andExpect(jsonPath("$.ocupadas").value(1))
                .andExpect(jsonPath("$.porcentajeOcupacion").value(25.0))
                .andExpect(jsonPath("$.porEstadoLimpieza.LIMPIA").value(3))
                .andExpect(jsonPath("$.llegadas[0].huesped").value("Ana Torres"));
    }
}

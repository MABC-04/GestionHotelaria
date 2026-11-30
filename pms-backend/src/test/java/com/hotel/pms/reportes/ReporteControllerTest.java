package com.hotel.pms.reportes;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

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

/** Contrato HTTP del panel de indicadores (HU-30). */
@WebMvcTest(ReporteController.class)
@Import(RelojConfig.class)
@WithMockUser(authorities = "REPORTE_VER")
class ReporteControllerTest {

    private static final LocalDate DESDE = LocalDate.of(2026, 10, 1);
    private static final LocalDate HASTA = LocalDate.of(2026, 11, 1);

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private JwtService jwt;

    @MockitoBean
    private UsuarioDetailsService usuarios;

    @MockitoBean
    private ReporteService servicio;

    @Test
    @DisplayName("GET /api/reportes/indicadores devuelve ADR, RevPAR y origen por canal")
    void indicadores() throws Exception {
        when(servicio.indicadores(DESDE, HASTA)).thenReturn(new IndicadoresDto(
                DESDE, HASTA, "USD", 4, 4, new BigDecimal("3.3"), new BigDecimal("464.00"),
                new BigDecimal("116.00"), new BigDecimal("116.00"), 1,
                List.of(new OrigenDto("Directo", 2, new BigDecimal("232.00")))));

        mvc.perform(get("/api/reportes/indicadores")
                        .param("desde", "2026-10-01").param("hasta", "2026-11-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.moneda").value("USD"))
                .andExpect(jsonPath("$.nochesVendidas").value(4))
                .andExpect(jsonPath("$.adr").value(116.00))
                .andExpect(jsonPath("$.revpar").value(116.00))
                .andExpect(jsonPath("$.cancelaciones").value(1))
                .andExpect(jsonPath("$.porCanal[0].canal").value("Directo"));
    }

    @Test
    @DisplayName("Un rango inválido responde 400 RANGO_INVALIDO")
    void rangoInvalido() throws Exception {
        when(servicio.indicadores(any(), any()))
                .thenThrow(new RangoInvalidoException("La fecha de inicio debe ser anterior a la de fin"));

        mvc.perform(get("/api/reportes/indicadores")
                        .param("desde", "2026-11-01").param("hasta", "2026-10-01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("RANGO_INVALIDO"));
    }

}

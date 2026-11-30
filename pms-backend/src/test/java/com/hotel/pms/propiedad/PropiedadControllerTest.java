package com.hotel.pms.propiedad;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;

import com.hotel.pms.comun.RelojConfig;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.hotel.pms.seguridad.JwtService;
import com.hotel.pms.seguridad.UsuarioDetailsService;

/**
 * Contrato HTTP de {@code GET /api/propiedad}: nombres en español, horas
 * {@code HH:mm} y fechas ISO. El SQL se comprueba aparte en {@link PropiedadIT}.
 */
@WebMvcTest(PropiedadController.class)
@Import(RelojConfig.class)
@WithMockUser
class PropiedadControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private JwtService jwt;

    @MockitoBean
    private UsuarioDetailsService usuarios;

    @MockitoBean
    private JdbcClient jdbc;

    @Test
    @DisplayName("GET /api/propiedad devuelve la configuración con fechas ISO")
    void propiedadConFechasIso() throws Exception {
        responderCon(Optional.of(new PropiedadDto(
                "Hotel Andino", "USD", "America/Guayaquil",
                LocalTime.of(15, 0), LocalTime.of(12, 0), LocalTime.of(18, 0),
                LocalDate.of(2026, 1, 5))));

        mvc.perform(get("/api/propiedad"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value("Hotel Andino"))
                .andExpect(jsonPath("$.moneda").value("USD"))
                .andExpect(jsonPath("$.zonaHoraria").value("America/Guayaquil"))
                .andExpect(jsonPath("$.horaCheckIn").value("15:00"))
                .andExpect(jsonPath("$.horaCheckOut").value("12:00"))
                .andExpect(jsonPath("$.horaLimiteSinGarantia").value("18:00"))
                .andExpect(jsonPath("$.fechaOperativa").value("2026-01-05"));
    }

    @Test
    @DisplayName("Sin propiedad configurada responde 404 con código NO_ENCONTRADO")
    void propiedadInexistente() throws Exception {
        responderCon(Optional.empty());

        mvc.perform(get("/api/propiedad"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.codigo").value("NO_ENCONTRADO"))
                .andExpect(jsonPath("$.mensaje").value("No hay una propiedad configurada en el sistema"));
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private void responderCon(Optional<PropiedadDto> resultado) {
        JdbcClient.StatementSpec sentencia = mock(JdbcClient.StatementSpec.class);
        JdbcClient.MappedQuerySpec consulta = mock(JdbcClient.MappedQuerySpec.class);
        doReturn(sentencia).when(jdbc).sql(anyString());
        doReturn(consulta).when(sentencia).query(any(RowMapper.class));
        doReturn(resultado).when(consulta).optional();
    }
}

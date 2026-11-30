package com.hotel.pms.administracion;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.OffsetDateTime;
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

import com.hotel.pms.seguridad.JwtService;
import com.hotel.pms.seguridad.UsuarioDetailsService;

/** Contrato HTTP de la bitácora (HU-27). */
@WebMvcTest(BitacoraController.class)
@Import(RelojConfig.class)
@WithMockUser(authorities = "REPORTE_VER")
class BitacoraControllerTest {

    private static final UUID RESERVA = UUID.fromString("00000000-0000-0000-0000-000000000901");

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private JwtService jwt;

    @MockitoBean
    private UsuarioDetailsService usuarios;

    @MockitoBean
    private BitacoraService servicio;

    @Test
    @DisplayName("GET /api/bitacora pagina y filtra por entidad, actor y acción")
    void listar() throws Exception {
        BitacoraDto entrada = new BitacoraDto(UUID.randomUUID(), "reserva", RESERVA, "estado",
                "PENDIENTE", "EN_CASA", "CHECKIN",
                OffsetDateTime.parse("2026-12-01T15:30:00Z"), "gerente");
        when(servicio.listar(eq("reserva"), eq(RESERVA), any(LocalDate.class), any(LocalDate.class),
                eq("gerente"), eq("CHECKIN"), eq(1), eq(25)))
                .thenReturn(new PaginaBitacoraDto(List.of(entrada), 1, 25, 26, 2, false, true));

        mvc.perform(get("/api/bitacora")
                        .param("entidad", "reserva")
                        .param("entidadId", RESERVA.toString())
                        .param("desde", "2026-12-01")
                        .param("hasta", "2026-12-02")
                        .param("actor", "gerente")
                        .param("accion", "CHECKIN")
                        .param("pagina", "1")
                        .param("tamano", "25"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contenido[0].accion").value("CHECKIN"))
                .andExpect(jsonPath("$.contenido[0].usuario").value("gerente"))
                .andExpect(jsonPath("$.contenido[0].valorAnterior").value("PENDIENTE"))
                .andExpect(jsonPath("$.pagina").value(1))
                .andExpect(jsonPath("$.tamano").value(25))
                .andExpect(jsonPath("$.totalElementos").value(26))
                .andExpect(jsonPath("$.ultima").value(true));
    }

    @Test
    @DisplayName("Sin filtros devuelve una lista (posiblemente vacía)")
    void sinFiltros() throws Exception {
        when(servicio.listar(isNull(), isNull(), isNull(), isNull(), isNull(), isNull(), eq(0), eq(100)))
                .thenReturn(new PaginaBitacoraDto(List.of(), 0, 100, 0, 0, true, true));

        mvc.perform(get("/api/bitacora"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.contenido.length()").value(0))
                .andExpect(jsonPath("$.totalElementos").value(0));
    }

}

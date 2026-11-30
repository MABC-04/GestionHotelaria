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
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.hotel.pms.seguridad.JwtService;

/** Contrato HTTP de la bitácora (HU-27). */
@WebMvcTest(BitacoraController.class)
@WithMockUser
class BitacoraControllerTest {

    private static final UUID RESERVA = UUID.fromString("00000000-0000-0000-0000-000000000901");

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private JwtService jwt;

    @MockitoBean
    private UserDetailsService usuarios;

    @MockitoBean
    private BitacoraService servicio;

    @Test
    @DisplayName("GET /api/bitacora filtra por entidad y muestra el usuario")
    void listar() throws Exception {
        when(servicio.listar(eq("reserva"), eq(RESERVA), any(LocalDate.class), any(LocalDate.class), eq(50)))
                .thenReturn(List.of(new BitacoraDto(UUID.randomUUID(), "reserva", RESERVA, "estado",
                        "PENDIENTE", "EN_CASA", "CHECKIN",
                        OffsetDateTime.parse("2026-12-01T15:30:00Z"), "gerente")));

        mvc.perform(get("/api/bitacora")
                        .param("entidad", "reserva")
                        .param("entidadId", RESERVA.toString())
                        .param("desde", "2026-12-01")
                        .param("hasta", "2026-12-02")
                        .param("limite", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].accion").value("CHECKIN"))
                .andExpect(jsonPath("$[0].usuario").value("gerente"))
                .andExpect(jsonPath("$[0].valorAnterior").value("PENDIENTE"));
    }

    @Test
    @DisplayName("Sin filtros devuelve una lista (posiblemente vacía)")
    void sinFiltros() throws Exception {
        when(servicio.listar(isNull(), isNull(), isNull(), isNull(), isNull()))
                .thenReturn(List.of());

        mvc.perform(get("/api/bitacora"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }
}

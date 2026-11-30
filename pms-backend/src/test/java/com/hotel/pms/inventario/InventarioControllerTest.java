package com.hotel.pms.inventario;

import static org.mockito.ArgumentMatchers.any;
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
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.hotel.pms.seguridad.JwtService;
import com.hotel.pms.seguridad.UsuarioDetailsService;

@WebMvcTest(InventarioController.class)
@Import(RelojConfig.class)
@WithMockUser
class InventarioControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private JwtService jwt;

    @MockitoBean
    private UsuarioDetailsService usuarios;

    @MockitoBean
    private InventarioService servicio;

    @Test
    @DisplayName("GET /api/habitaciones devuelve el inventario con nombres en español")
    void habitaciones() throws Exception {
        when(servicio.habitaciones(null)).thenReturn(List.of(new HabitacionDto(
                UUID.randomUUID(), UUID.randomUUID(), "101", 1, "DOBLE", "Habitación doble",
                "LIMPIA", false)));

        mvc.perform(get("/api/habitaciones"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].numero").value("101"))
                .andExpect(jsonPath("$[0].tipoCodigo").value("DOBLE"))
                .andExpect(jsonPath("$[0].estadoLimpieza").value("LIMPIA"))
                .andExpect(jsonPath("$[0].fueraDeServicio").value(false));
    }

    @Test
    @DisplayName("GET /api/tarifas devuelve la política y la vigencia")
    void tarifas() throws Exception {
        when(servicio.tarifas(any(), any())).thenReturn(List.of(new TarifaDto(
                UUID.randomUUID(), "TAR-DOBLE-2026", "Doble 2026", "DOBLE", "SOLO_HABITACION",
                "MODERADA", 48, 1, BigDecimal.ZERO, true, 1, 0, 0,
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31))));

        mvc.perform(get("/api/tarifas").param("desde", "2026-11-20").param("hasta", "2026-11-23"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].plan").value("SOLO_HABITACION"))
                .andExpect(jsonPath("$[0].politicaCodigo").value("MODERADA"))
                .andExpect(jsonPath("$[0].estanciaMinima").value(1))
                .andExpect(jsonPath("$[0].vigenciaFin").value("2026-12-31"));
    }

    @Test
    @WithAnonymousUser
    @DisplayName("GET lista y detalle de tarifas exigen autenticación")
    void tarifasExigenAutenticacion() throws Exception {
        mvc.perform(get("/api/tarifas"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/tarifas/{id}", UUID.randomUUID()))
                .andExpect(status().isUnauthorized());
    }
}

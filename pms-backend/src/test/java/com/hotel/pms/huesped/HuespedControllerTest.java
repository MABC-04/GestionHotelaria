package com.hotel.pms.huesped;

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

import com.hotel.pms.comun.RecursoNoEncontradoException;
import com.hotel.pms.seguridad.JwtService;
import com.hotel.pms.seguridad.UsuarioDetailsService;

/** Contrato HTTP del perfil de huésped (HU-09). */
@WebMvcTest(HuespedController.class)
@Import(RelojConfig.class)
@WithMockUser(authorities = "ESTANCIA_LEER")
class HuespedControllerTest {

    private static final UUID RESERVA = UUID.fromString("00000000-0000-0000-0000-000000000901");

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private JwtService jwt;

    @MockitoBean
    private UsuarioDetailsService usuarios;

    @MockitoBean
    private HuespedService servicio;

    @Test
    @DisplayName("GET /api/reservas/{id}/perfil devuelve la vista mínima sin contacto ni documento")
    void perfil() throws Exception {
        when(servicio.perfil(RESERVA)).thenReturn(new HuespedPerfilDto(
                "Ana Torres", "Prefiere habitación tranquila", true, false, false,
                List.of(new EstanciaAnteriorDto("ABC12345", LocalDate.of(2026, 1, 10),
                        LocalDate.of(2026, 1, 13), "FINALIZADA", "101", new BigDecimal("348.00")))));

        mvc.perform(get("/api/reservas/{id}/perfil", RESERVA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value("Ana Torres"))
                .andExpect(jsonPath("$.notas").value("Prefiere habitación tranquila"))
                .andExpect(jsonPath("$.consentimientoDatos").value(true))
                .andExpect(jsonPath("$.correo").doesNotExist())
                .andExpect(jsonPath("$.telefono").doesNotExist())
                .andExpect(jsonPath("$.documento").doesNotExist())
                .andExpect(jsonPath("$.tipoDocumento").doesNotExist())
                .andExpect(jsonPath("$.estanciasAnteriores[0].numeroHabitacion").value("101"))
                .andExpect(jsonPath("$.estanciasAnteriores[0].total").value(348.00));
    }

    @Test
    @DisplayName("Sin reserva responde 404 con código NO_ENCONTRADO")
    void sinPerfil() throws Exception {
        when(servicio.perfil(RESERVA))
                .thenThrow(new RecursoNoEncontradoException("Reserva no encontrada"));

        mvc.perform(get("/api/reservas/{id}/perfil", RESERVA))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.codigo").value("NO_ENCONTRADO"));
    }
}

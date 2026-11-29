package com.hotel.pms.reserva;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.core.MethodParameter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import com.hotel.pms.comun.AccesoDenegadoException;
import com.hotel.pms.comun.ConflictoEstadoReservaException;
import com.hotel.pms.comun.GlobalExceptionHandler;
import com.hotel.pms.seguridad.UsuarioAutenticado;

class ReservaControllerTest {

    private static final UUID ID = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID USUARIO = UUID.fromString("00000000-0000-0000-0000-000000000801");
    private static final UsuarioAutenticado PRINCIPAL =
            new UsuarioAutenticado(USUARIO, "gerente", List.of("RESERVA_CONFIRMAR"));

    private ReservaService servicio;
    private MockMvc mvc;

    @BeforeEach
    void preparar() {
        servicio = Mockito.mock(ReservaService.class);
        mvc = MockMvcBuilders.standaloneSetup(new ReservaController(servicio))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new PrincipalReservaResolver())
                .build();
    }

    @Test
    @DisplayName("POST confirmar no requiere body y devuelve 200")
    void confirmarOk() throws Exception {
        when(servicio.confirmar(ID, PRINCIPAL)).thenReturn(detalle("CONFIRMADA"));

        mvc.perform(post("/api/reservas/{id}/confirmar", ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("CONFIRMADA"));

        verify(servicio).confirmar(ID, PRINCIPAL);
    }

    @Test
    @DisplayName("POST confirmar traduce la falta de RESERVA_CONFIRMAR a 403")
    void confirmarSinPermiso() throws Exception {
        when(servicio.confirmar(ID, PRINCIPAL))
                .thenThrow(new AccesoDenegadoException("Falta el permiso RESERVA_CONFIRMAR"));

        mvc.perform(post("/api/reservas/{id}/confirmar", ID))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("SIN_PERMISO"));
    }

    @Test
    @DisplayName("POST confirmar traduce garantía o estado inválido a 409")
    void confirmarConflicto() throws Exception {
        when(servicio.confirmar(ID, PRINCIPAL))
                .thenThrow(new ConflictoEstadoReservaException("La confirmación requiere una garantía autorizada"));

        mvc.perform(post("/api/reservas/{id}/confirmar", ID))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("CONFLICTO_ESTADO_RESERVA"));
    }

    private static ReservaDetalleDto detalle(String estado) {
        return new ReservaDetalleDto(ID, "ABC12345", LocalDate.of(2026, 6, 10),
                LocalDate.of(2026, 6, 12), estado, "Ana Torres", 2, 0,
                BigDecimal.ZERO, new BigDecimal("232.00"), "TARJETA", null,
                "MODERADA", BigDecimal.ZERO, null, List.of());
    }

    private static final class PrincipalReservaResolver implements HandlerMethodArgumentResolver {
        @Override
        public boolean supportsParameter(MethodParameter parametro) {
            return parametro.getParameterType().equals(UsuarioAutenticado.class);
        }

        @Override
        public Object resolveArgument(MethodParameter parametro, ModelAndViewContainer contenedor,
                NativeWebRequest peticion, org.springframework.web.bind.support.WebDataBinderFactory fabrica) {
            return PRINCIPAL;
        }
    }
}

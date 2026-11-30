package com.hotel.pms.calendario;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.core.MethodParameter;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.hotel.pms.comun.AccesoDenegadoException;
import com.hotel.pms.comun.GlobalExceptionHandler;
import com.hotel.pms.comun.RangoInvalidoException;
import com.hotel.pms.seguridad.UsuarioAutenticado;

class CalendarioControllerTest {

    private static final LocalDate DESDE = LocalDate.of(2026, 11, 20);
    private static final UUID HABITACION =
            UUID.fromString("00000000-0000-0000-0000-000000000201");
    private static final UUID RESERVA =
            UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UsuarioAutenticado PRINCIPAL = new UsuarioAutenticado(
            UUID.fromString("00000000-0000-0000-0000-000000000802"),
            "recepcion", List.of("REPORTE_VER"));

    private CalendarioService servicio;
    private MockMvc mvc;

    @BeforeEach
    void preparar() {
        servicio = Mockito.mock(CalendarioService.class);
        var objectMapper = new ObjectMapper()
                .findAndRegisterModules()
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        mvc = MockMvcBuilders.standaloneSetup(new CalendarioController(servicio))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new PrincipalResolver())
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .build();
    }

    @Test
    @DisplayName("Expone rango [), estado y retenciones sin datos personales del huésped")
    void contratoSinDatosHuesped() throws Exception {
        CalendarioDto respuesta = new CalendarioDto(DESDE, DESDE.plusDays(7),
                LocalDate.of(2026, 11, 19), "America/Guayaquil",
                List.of(new FilaCalendarioDto(HABITACION, "101", 1, "DOBLE",
                        List.of(new OcupacionCalendarioDto(RESERVA, "ABC12345",
                                "CONFIRMADA", DESDE, DESDE.plusDays(2))),
                        List.of(new RetencionCalendarioDto(UUID.randomUUID(),
                                DESDE.plusDays(3), DESDE.plusDays(4),
                                OffsetDateTime.parse("2026-11-29T10:10:00Z"))))));
        when(servicio.consultar(DESDE, 7, null, null, null, PRINCIPAL))
                .thenReturn(respuesta);

        mvc.perform(get("/api/calendario")
                        .param("desde", DESDE.toString())
                        .param("dias", "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.desde").value("2026-11-20"))
                .andExpect(jsonPath("$.hasta").value("2026-11-27"))
                .andExpect(jsonPath("$.fechaOperativa").value("2026-11-19"))
                .andExpect(jsonPath("$.zonaHoraria").value("America/Guayaquil"))
                .andExpect(jsonPath("$.habitaciones[0].ocupaciones[0].estado")
                        .value("CONFIRMADA"))
                .andExpect(jsonPath("$.habitaciones[0].ocupaciones[0].salida")
                        .value("2026-11-22"))
                .andExpect(jsonPath("$.habitaciones[0].ocupaciones[0].huesped")
                        .doesNotExist())
                .andExpect(jsonPath("$.habitaciones[0].ocupaciones[0].titular")
                        .doesNotExist())
                .andExpect(jsonPath("$.habitaciones[0].retenciones[0].id").exists())
                .andExpect(jsonPath("$..nombre").doesNotExist())
                .andExpect(jsonPath("$..correo").doesNotExist())
                .andExpect(jsonPath("$..documento").doesNotExist());
    }

    @Test
    @DisplayName("Acepta 7, 14 y 30 días y entrega todos los filtros al servicio")
    void diasYFiltros() throws Exception {
        for (int dias : List.of(7, 14, 30)) {
            when(servicio.consultar(DESDE, dias, "suite", 2, HABITACION.toString(),
                    "confirmada", PRINCIPAL))
                    .thenReturn(new CalendarioDto(DESDE, DESDE.plusDays(dias),
                            DESDE, "America/Guayaquil", List.of()));

            mvc.perform(get("/api/calendario")
                            .param("desde", DESDE.toString())
                            .param("dias", Integer.toString(dias))
                            .param("tipo", "suite")
                            .param("piso", "2")
                            .param("habitacion", HABITACION.toString())
                            .param("estado", "confirmada"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.hasta").value(DESDE.plusDays(dias).toString()));

            verify(servicio).consultar(DESDE, dias, "suite", 2,
                    HABITACION.toString(), "confirmada", PRINCIPAL);
        }
    }

    @Test
    @DisplayName("Días no admitidos y falta de REPORTE_VER conservan 400 y 403")
    void erroresContrato() throws Exception {
        when(servicio.consultar(eq(DESDE), eq(8), eq(null), eq(null), eq(null),
                eq(PRINCIPAL))).thenThrow(new RangoInvalidoException(
                        "Los días deben ser exactamente 7, 14 o 30"));
        mvc.perform(get("/api/calendario")
                        .param("desde", DESDE.toString()).param("dias", "8"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("RANGO_INVALIDO"));

        when(servicio.consultar(eq(DESDE), eq(7), eq(null), eq(null), eq(null),
                eq(PRINCIPAL))).thenThrow(new AccesoDenegadoException(
                        "Falta el permiso REPORTE_VER"));
        mvc.perform(get("/api/calendario").param("desde", DESDE.toString()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("SIN_PERMISO"));

        when(servicio.consultar(DESDE, 7, null, -1, null, null, PRINCIPAL))
                .thenThrow(new RangoInvalidoException("El piso no puede ser negativo"));
        mvc.perform(get("/api/calendario")
                        .param("desde", DESDE.toString()).param("piso", "-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("RANGO_INVALIDO"));
    }

    private static final class PrincipalResolver implements HandlerMethodArgumentResolver {
        @Override
        public boolean supportsParameter(MethodParameter parametro) {
            return parametro.getParameterType().equals(UsuarioAutenticado.class);
        }

        @Override
        public Object resolveArgument(MethodParameter parametro,
                ModelAndViewContainer contenedor, NativeWebRequest peticion,
                org.springframework.web.bind.support.WebDataBinderFactory fabrica) {
            return PRINCIPAL;
        }
    }
}

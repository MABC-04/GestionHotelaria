package com.hotel.pms.inventario;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.core.MethodParameter;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import com.hotel.pms.comun.AccesoDenegadoException;
import com.hotel.pms.comun.GlobalExceptionHandler;
import com.hotel.pms.seguridad.UsuarioAutenticado;

class TarifaControllerTest {

    private static final UUID ID =
            UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UsuarioAutenticado PRINCIPAL = new UsuarioAutenticado(
            UUID.fromString("00000000-0000-0000-0000-000000000801"),
            "gerente", List.of("TARIFA_MODIFICAR"));

    private InventarioService servicio;
    private MockMvc mvc;

    @BeforeEach
    void preparar() {
        servicio = Mockito.mock(InventarioService.class);
        LocalValidatorFactoryBean validador = new LocalValidatorFactoryBean();
        validador.afterPropertiesSet();
        mvc = MockMvcBuilders.standaloneSetup(new InventarioController(servicio))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new PrincipalResolver())
                .setValidator(validador)
                .build();
    }

    @Test
    @DisplayName("POST crea, PATCH modifica y PATCH estado activa o desactiva")
    void endpointsEscritura() throws Exception {
        when(servicio.crear(any(GuardarTarifaRequest.class), eq(PRINCIPAL)))
                .thenReturn(dto(true));
        when(servicio.modificar(eq(ID), any(GuardarTarifaRequest.class), eq(PRINCIPAL)))
                .thenReturn(dto(true));
        when(servicio.cambiarEstado(eq(ID), any(CambiarEstadoTarifaRequest.class),
                eq(PRINCIPAL))).thenReturn(dto(false));

        mvc.perform(post("/api/tarifas")
                        .contentType(MediaType.APPLICATION_JSON).content(solicitud()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(ID.toString()))
                .andExpect(jsonPath("$.montoPorNoche").value(125.50))
                .andExpect(jsonPath("$.activa").value(true));
        mvc.perform(patch("/api/tarifas/{id}", ID)
                        .contentType(MediaType.APPLICATION_JSON).content(solicitud()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.codigo").value("D0-2-PRUEBA"));
        mvc.perform(patch("/api/tarifas/{id}/estado", ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"activa\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activa").value(false));

        verify(servicio).crear(any(GuardarTarifaRequest.class), eq(PRINCIPAL));
        verify(servicio).modificar(eq(ID), any(GuardarTarifaRequest.class), eq(PRINCIPAL));
        verify(servicio).cambiarEstado(eq(ID), any(CambiarEstadoTarifaRequest.class),
                eq(PRINCIPAL));
    }

    @Test
    @DisplayName("Importe no positivo y campos incompletos se rechazan antes del servicio")
    void validacionContrato() throws Exception {
        mvc.perform(post("/api/tarifas")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(solicitud().replace("125.50", "0")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("VALIDACION"))
                .andExpect(jsonPath("$.campos.montoPorNoche").exists());
        mvc.perform(patch("/api/tarifas/{id}", ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(solicitud().replace("\"2027-01-31\"", "null")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.campos.vigenciaFin").exists());
    }

    @Test
    @DisplayName("Falta de TARIFA_MODIFICAR conserva 403 en todas las escrituras")
    void permisoEscrituras() throws Exception {
        when(servicio.crear(any(), eq(PRINCIPAL)))
                .thenThrow(new AccesoDenegadoException("Falta el permiso TARIFA_MODIFICAR"));
        when(servicio.modificar(eq(ID), any(), eq(PRINCIPAL)))
                .thenThrow(new AccesoDenegadoException("Falta el permiso TARIFA_MODIFICAR"));
        when(servicio.cambiarEstado(eq(ID), any(), eq(PRINCIPAL)))
                .thenThrow(new AccesoDenegadoException("Falta el permiso TARIFA_MODIFICAR"));

        mvc.perform(post("/api/tarifas")
                        .contentType(MediaType.APPLICATION_JSON).content(solicitud()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("SIN_PERMISO"));
        mvc.perform(patch("/api/tarifas/{id}", ID)
                        .contentType(MediaType.APPLICATION_JSON).content(solicitud()))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/api/tarifas/{id}/estado", ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"activa\":true}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Solape activo se traduce a 409 específico de tarifa")
    void conflictoSolapamiento() throws Exception {
        SQLException sql = new SQLException(
                "violates exclusion constraint \"tarifa_activa_sin_solape\"", "23P01");
        when(servicio.crear(any(), eq(PRINCIPAL)))
                .thenThrow(new DataIntegrityViolationException("solape", sql));

        mvc.perform(post("/api/tarifas")
                        .contentType(MediaType.APPLICATION_JSON).content(solicitud()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("CONFLICTO_TARIFA_SOLAPADA"));
    }

    private static String solicitud() {
        return """
                {
                  "codigo":"D0-2-PRUEBA",
                  "nombre":"Tarifa de prueba",
                  "tipoCodigo":"DOBLE",
                  "politicaCodigo":"MODERADA",
                  "plan":"DESAYUNO",
                  "vigenciaInicio":"2027-01-01",
                  "vigenciaFin":"2027-01-31",
                  "estanciaMinima":1,
                  "estanciaMaxima":0,
                  "cierreLlegadaDias":0,
                  "montoPorNoche":125.50,
                  "impuestoPorcentaje":16
                }
                """;
    }

    private static TarifaDto dto(boolean activa) {
        return new TarifaDto(ID, "D0-2-PRUEBA", "Tarifa de prueba", "DOBLE",
                "DESAYUNO", "MODERADA", 48, 1, BigDecimal.ZERO, true,
                1, 0, 0, LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 31),
                activa, new BigDecimal("125.50"), new BigDecimal("16.00"));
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

package com.hotel.pms.retencion;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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

class RetencionControllerTest {

    private static final UUID ID = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID HABITACION = UUID.fromString("00000000-0000-0000-0000-000000000201");
    private static final UUID OPERACION = UUID.fromString("20000000-0000-0000-0000-000000000001");
    private static final UsuarioAutenticado PRINCIPAL = new UsuarioAutenticado(
            UUID.fromString("00000000-0000-0000-0000-000000000802"),
            "recepcion", List.of("RESERVA_CREAR"));

    private RetencionService servicio;
    private MockMvc mvc;

    @BeforeEach
    void preparar() {
        servicio = Mockito.mock(RetencionService.class);
        LocalValidatorFactoryBean validador = new LocalValidatorFactoryBean();
        validador.afterPropertiesSet();
        mvc = MockMvcBuilders.standaloneSetup(new RetencionController(servicio))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new PrincipalResolver())
                .setValidator(validador)
                .build();
    }

    @Test
    @DisplayName("POST crea una retención nueva con 201, Location y DTO completo")
    void crearNueva() throws Exception {
        RetencionDto dto = dto("ACTIVA", null, 599);
        when(servicio.crear(any(CrearRetencionRequest.class), eq(PRINCIPAL)))
                .thenReturn(new ResultadoCrearRetencion(dto, true));

        mvc.perform(post("/api/retenciones")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(solicitud()))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/retenciones/" + ID))
                .andExpect(jsonPath("$.id").value(ID.toString()))
                .andExpect(jsonPath("$.habitacionId").value(HABITACION.toString()))
                .andExpect(jsonPath("$.estado").value("ACTIVA"))
                .andExpect(jsonPath("$.segundosRestantes").value(599));

        verify(servicio).crear(any(CrearRetencionRequest.class), eq(PRINCIPAL));
    }

    @Test
    @DisplayName("Repetir la misma operación idempotente devuelve 200")
    void crearExistente() throws Exception {
        when(servicio.crear(any(CrearRetencionRequest.class), eq(PRINCIPAL)))
                .thenReturn(new ResultadoCrearRetencion(dto("ACTIVA", null, 590), false));

        mvc.perform(post("/api/retenciones")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(solicitud()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(ID.toString()));
    }

    @Test
    @DisplayName("GET y liberar devuelven el estado y la vinculación del DTO")
    void obtenerYLiberar() throws Exception {
        when(servicio.obtener(ID, PRINCIPAL)).thenReturn(dto("ACTIVA", null, 580));
        when(servicio.liberar(ID, PRINCIPAL)).thenReturn(dto("LIBERADA", null, 0));

        mvc.perform(get("/api/retenciones/{id}", ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("ACTIVA"));
        mvc.perform(post("/api/retenciones/{id}/liberar", ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("LIBERADA"));

        verify(servicio).obtener(ID, PRINCIPAL);
        verify(servicio).liberar(ID, PRINCIPAL);
    }

    @Test
    @DisplayName("El contrato rechaza un rango inválido con el error global de validación")
    void validaSolicitud() throws Exception {
        mvc.perform(post("/api/retenciones")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "operacionId":"20000000-0000-0000-0000-000000000001",
                                  "habitacionId":"00000000-0000-0000-0000-000000000201",
                                  "fechaEntrada":"2027-01-12",
                                  "fechaSalida":"2027-01-10"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("VALIDACION"))
                .andExpect(jsonPath("$.mensaje")
                        .value("La solicitud contiene datos inválidos."))
                .andExpect(jsonPath("$.campos.rangoValido")
                        .value("La fecha de entrada debe ser anterior a la de salida"));
    }

    @Test
    @DisplayName("La falta de RESERVA_CREAR se traduce a 403")
    void permisoCrear() throws Exception {
        when(servicio.crear(any(CrearRetencionRequest.class), eq(PRINCIPAL)))
                .thenThrow(new AccesoDenegadoException("Falta el permiso RESERVA_CREAR"));

        mvc.perform(post("/api/retenciones")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(solicitud()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("SIN_PERMISO"));
    }

    private static String solicitud() {
        return """
                {"operacionId":"%s","habitacionId":"%s",
                 "fechaEntrada":"2027-01-10","fechaSalida":"2027-01-12"}
                """.formatted(OPERACION, HABITACION);
    }

    private static RetencionDto dto(String estado, UUID reserva, long segundos) {
        return new RetencionDto(ID, HABITACION, LocalDate.of(2027, 1, 10),
                LocalDate.of(2027, 1, 12), estado,
                OffsetDateTime.parse("2026-11-29T10:00:00Z"),
                OffsetDateTime.parse("2026-11-29T10:10:00Z"), reserva, segundos);
    }

    private static final class PrincipalResolver implements HandlerMethodArgumentResolver {
        @Override
        public boolean supportsParameter(MethodParameter parametro) {
            return parametro.getParameterType().equals(UsuarioAutenticado.class);
        }

        @Override
        public Object resolveArgument(MethodParameter parametro, ModelAndViewContainer contenedor,
                NativeWebRequest peticion,
                org.springframework.web.bind.support.WebDataBinderFactory fabrica) {
            return PRINCIPAL;
        }
    }
}

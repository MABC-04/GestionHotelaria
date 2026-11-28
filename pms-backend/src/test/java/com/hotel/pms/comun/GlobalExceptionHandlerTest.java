package com.hotel.pms.comun;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.SQLException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

/** Prueba propia del manejador global de errores, exigida por la Fase 0. */
class GlobalExceptionHandlerTest {

    private MockMvc mvc;

    @BeforeEach
    void preparar() {
        LocalValidatorFactoryBean validador = new LocalValidatorFactoryBean();
        validador.afterPropertiesSet();
        mvc = MockMvcBuilders.standaloneSetup(new ControladorPrueba())
                .setControllerAdvice(new GlobalExceptionHandler())
                .setValidator(validador)
                .build();
    }

    @Test
    @DisplayName("SQLState 23P01 se traduce a 409 con un mensaje utilizable")
    void solapamiento() throws Exception {
        mvc.perform(get("/prueba/solapamiento"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("CONFLICTO_SOLAPAMIENTO"))
                .andExpect(jsonPath("$.mensaje").value("Esa habitación ya está vendida en esas fechas."));
    }

    @Test
    @DisplayName("La validación se traduce a 400 con el detalle por campo")
    void validacion() throws Exception {
        mvc.perform(post("/prueba/validar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("VALIDACION"))
                .andExpect(jsonPath("$.campos.nombre").exists());
    }

    @Test
    @DisplayName("Un recurso ausente se traduce a 404")
    void noEncontrado() throws Exception {
        mvc.perform(get("/prueba/inexistente"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.codigo").value("NO_ENCONTRADO"));
    }

    @RestController
    static class ControladorPrueba {

        @GetMapping("/prueba/solapamiento")
        void solapamiento() {
            throw new DataIntegrityViolationException("conflicto", new SQLException("conflicto", "23P01"));
        }

        @PostMapping("/prueba/validar")
        void validar(@Valid @RequestBody SolicitudPrueba solicitud) {
        }

        @GetMapping("/prueba/inexistente")
        void inexistente() {
            throw new RecursoNoEncontradoException("No existe");
        }
    }

    record SolicitudPrueba(@NotBlank String nombre) {
    }
}

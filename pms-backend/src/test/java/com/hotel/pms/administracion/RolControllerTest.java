package com.hotel.pms.administracion;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;

import com.hotel.pms.comun.RelojConfig;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.hotel.pms.comun.ReglaNegocioException;
import com.hotel.pms.seguridad.JwtService;
import com.hotel.pms.seguridad.Permisos;
import com.hotel.pms.seguridad.UsuarioAutenticado;
import com.hotel.pms.seguridad.UsuarioDetailsService;

/** Contrato HTTP de roles, usuarios y permisos (HU-26). */
@WebMvcTest({RolController.class, PermisosController.class})
@Import(RelojConfig.class)
@WithMockUser(authorities = "USUARIO_ADMINISTRAR")
class RolControllerTest {

    private static final UUID ROL = UUID.fromString("00000000-0000-0000-0000-000000000701");

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private JwtService jwt;

    @MockitoBean
    private UsuarioDetailsService usuarios;

    @MockitoBean
    private RolService servicio;

    @Test
    @DisplayName("GET /api/roles y /api/permisos exponen el catálogo")
    void catalogo() throws Exception {
        when(servicio.roles()).thenReturn(List.of(new RolDto(ROL, "GERENTE", Permisos.VALIDOS)));

        mvc.perform(get("/api/roles"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].nombre").value("GERENTE"))
                .andExpect(jsonPath("$[0].permisos.length()").value(Permisos.VALIDOS.size()));
        mvc.perform(get("/api/permisos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(Permisos.VALIDOS.size()));
    }

    @Test
    @DisplayName("GET /api/usuarios muestra el rol y sus permisos")
    void usuarios() throws Exception {
        when(servicio.usuarios()).thenReturn(List.of(new UsuarioDto(
                UUID.randomUUID(), "gerente", "gerente@hotel.com", true, ROL, "GERENTE", Permisos.VALIDOS)));

        mvc.perform(get("/api/usuarios"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].nombreUsuario").value("gerente"))
                .andExpect(jsonPath("$[0].rolNombre").value("GERENTE"));
    }

    @Test
    @DisplayName("PUT /api/roles/{id}/permisos devuelve el rol actualizado")
    void cambiarPermisos() throws Exception {
        when(servicio.cambiarPermisos(eq(ROL), anySolicitud(), nullable(UsuarioAutenticado.class)))
                .thenReturn(new RolDto(ROL, "GERENTE", List.of("RESERVA_CREAR")));

        mvc.perform(put("/api/roles/{id}/permisos", ROL).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"permisos":["RESERVA_CREAR"]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.permisos[0]").value("RESERVA_CREAR"));
    }

    @Test
    @DisplayName("Un permiso desconocido responde 400 REGLA_VIOLADA")
    void permisoInvalido() throws Exception {
        when(servicio.cambiarPermisos(eq(ROL), anySolicitud(), nullable(UsuarioAutenticado.class)))
                .thenThrow(new ReglaNegocioException("Permiso desconocido"));

        mvc.perform(put("/api/roles/{id}/permisos", ROL).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"permisos":["NO_EXISTE"]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("REGLA_VIOLADA"));
    }

    private static CambiarPermisosRequest anySolicitud() {
        return org.mockito.ArgumentMatchers.any(CambiarPermisosRequest.class);
    }
}

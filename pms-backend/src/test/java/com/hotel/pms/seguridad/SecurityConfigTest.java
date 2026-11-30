package com.hotel.pms.seguridad;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.hotel.pms.comun.RelojConfig;

@WebMvcTest(controllers = SecurityConfigTest.ControladorRutas.class,
        properties = "pms.jwt.secreto=clave-de-prueba-con-al-menos-32-caracteres-seguros")
@Import({ SecurityConfig.class, JwtAuthenticationFilter.class, JwtService.class,
        RelojConfig.class, SecurityConfigTest.ControladorRutas.class })
@DisplayName("Autorización HTTP real de S4.1")
class SecurityConfigTest {

    private static final UUID ID = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");

    @Autowired
    MockMvc mvc;

    @Autowired
    JwtService jwt;

    @MockitoBean
    UsuarioDetailsService usuarios;

    @BeforeEach
    void identidadPorDefecto() {
        when(usuarios.cargarAutenticado(ID, "operador"))
                .thenReturn(new UsuarioAutenticado(ID, "operador", List.of()));
    }

    @Test
    @DisplayName("Solo POST login es público y GET sesión exige autenticación")
    void loginPublicoSesionProtegida() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/auth/login")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/sesion")).andExpect(status().isUnauthorized());

        permitir("RESERVA_CREAR");
        mvc.perform(get("/api/auth/sesion").header("Authorization", bearer()))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Inventario operativo exige JWT y el espacio público permanece anónimo")
    void rutasOperativasProtegidasYPublicasAnonimas() throws Exception {
        mvc.perform(get("/api/habitaciones")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/disponibilidad")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/tablero")).andExpect(status().isUnauthorized());

        mvc.perform(get("/api/publico/disponibilidad"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/publico/sesiones")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
    }

    @ParameterizedTest(name = "{0} requiere {1}")
    @MethodSource("rutasRestringidas")
    @DisplayName("Perfil, auditoría, reportes y administración distinguen 401, 403 y 200")
    void matrizAutorizacion(String ruta, String permiso) throws Exception {
        mvc.perform(get(ruta)).andExpect(status().isUnauthorized());

        permitir("PERMISO_INCORRECTO");
        mvc.perform(get(ruta).header("Authorization", bearer()))
                .andExpect(status().isForbidden());

        permitir(permiso);
        mvc.perform(get(ruta).header("Authorization", bearer()))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Un token emitido conserva acceso hotelero solo mientras el permiso siga vigente")
    void revocacionDeOperacionConTokenPrevio() throws Exception {
        String tokenEmitido = bearer();
        permitir("ESTANCIA_LEER");
        mvc.perform(get("/api/reservas/1/perfil").header("Authorization", tokenEmitido))
                .andExpect(status().isOk());

        permitir("REPORTE_VER");
        mvc.perform(get("/api/reservas/1/perfil").header("Authorization", tokenEmitido))
                .andExpect(status().isForbidden());
    }

    private static Stream<Object[]> rutasRestringidas() {
        return Stream.of(
                new Object[] { "/api/reservas/1/perfil", "ESTANCIA_LEER" },
                new Object[] { "/api/bitacora", "REPORTE_VER" },
                new Object[] { "/api/reportes/ocupacion", "REPORTE_VER" },
                new Object[] { "/api/roles", "USUARIO_ADMINISTRAR" },
                new Object[] { "/api/usuarios", "USUARIO_ADMINISTRAR" },
                new Object[] { "/api/permisos", "USUARIO_ADMINISTRAR" });
    }

    private void permitir(String... permisos) {
        when(usuarios.cargarAutenticado(ID, "operador"))
                .thenReturn(new UsuarioAutenticado(ID, "operador", List.of(permisos)));
    }

    private String bearer() {
        return "Bearer " + jwt.generar(new UsuarioAutenticado(ID, "operador", List.of("IGNORADO")));
    }

    @RestController
    @RequestMapping("/api")
    public static class ControladorRutas {
        @PostMapping("/auth/login")
        public void login() {
        }

        @GetMapping({ "/auth/sesion", "/reservas/{id}/perfil", "/bitacora", "/reportes/ocupacion",
                "/roles", "/usuarios", "/permisos", "/habitaciones", "/disponibilidad",
                "/tablero", "/publico/disponibilidad" })
        public void getProtegido() {
        }

        @PostMapping("/publico/sesiones")
        public void sesionPublica() {
        }
    }
}

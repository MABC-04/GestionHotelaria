package com.hotel.pms.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import jakarta.servlet.FilterChain;

@DisplayName("Filtro JWT con identidad y permisos vigentes")
class JwtAuthenticationFilterTest {

    private static final String SECRETO = "clave-de-prueba-con-al-menos-32-caracteres-seguros";
    private final JwtService jwt = new JwtService(SECRETO);
    private final UsuarioDetailsService usuarios = mock(UsuarioDetailsService.class);
    private final JwtAuthenticationFilter filtro = new JwtAuthenticationFilter(jwt, usuarios);
    private final UUID id = UUID.randomUUID();
    private final String token = jwt.generar(new UsuarioAutenticado(id, "recepcion", List.of("PERMISO_ANTIGUO")));

    @AfterEach
    void limpiarContexto() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Un mismo token usa en cada petición los permisos actuales de base de datos")
    void recargaPermisosActuales() throws Exception {
        AtomicReference<List<String>> actuales = new AtomicReference<>(List.of("ESTANCIA_LEER"));
        doAnswer(invocacion -> new UsuarioAutenticado(id, "recepcion", actuales.get()))
                .when(usuarios).cargarAutenticado(id, "recepcion");

        filtrar(token);
        assertEquals(List.of("ESTANCIA_LEER"), autoridades());

        SecurityContextHolder.clearContext();
        actuales.set(List.of("REPORTE_VER"));
        filtrar(token);
        assertEquals(List.of("REPORTE_VER"), autoridades());
    }

    @Test
    @DisplayName("La revocación, desactivación o eliminación impide autenticar inmediatamente")
    void revocacionInmediata() throws Exception {
        when(usuarios.cargarAutenticado(id, "recepcion"))
                .thenThrow(new UsernameNotFoundException("Sesión no válida"));

        filtrar(token);

        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    @DisplayName("Una discordancia entre id y sujeto no autentica")
    void identidadDiscordante() throws Exception {
        when(usuarios.cargarAutenticado(id, "recepcion"))
                .thenThrow(new UsernameNotFoundException("Sesión no válida"));

        filtrar(token);

        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    private void filtrar(String valorToken) throws Exception {
        MockHttpServletRequest peticion = new MockHttpServletRequest();
        peticion.addHeader("Authorization", "Bearer " + valorToken);
        filtro.doFilter(peticion, new MockHttpServletResponse(), mock(FilterChain.class));
    }

    private List<String> autoridades() {
        return SecurityContextHolder.getContext().getAuthentication().getAuthorities().stream()
                .map(Object::toString)
                .toList();
    }
}

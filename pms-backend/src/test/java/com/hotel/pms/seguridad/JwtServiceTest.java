package com.hotel.pms.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

class JwtServiceTest {

    private static final String SECRETO = "clave-de-prueba-con-al-menos-32-caracteres-seguros";

    private final JwtService servicio = new JwtService(SECRETO);

    @Test
    @DisplayName("El token conserva solo id y sujeto; los permisos se recargan externamente")
    void idaYVuelta() {
        UsuarioAutenticado usuario = new UsuarioAutenticado(
                UUID.randomUUID(), "gerente", List.of("RESERVA_CREAR", "DESCUENTO_APROBAR"));

        String token = servicio.generar(usuario);
        JwtService.IdentidadToken leido = servicio.validar(token);

        assertEquals(usuario.id(), leido.id());
        assertEquals(usuario.nombreUsuario(), leido.nombreUsuario());
        assertTrue(Jwts.parser().verifyWith(clave()).build().parseSignedClaims(token)
                .getPayload().keySet().stream().noneMatch("permisos"::equals));
    }

    @Test
    @DisplayName("Un token manipulado se rechaza")
    void tokenInvalido() {
        assertThrows(RuntimeException.class, () -> servicio.validar("token.no.valido"));
    }

    @Test
    @DisplayName("Un token firmado con otra clave se rechaza")
    void firmaInvalida() {
        String token = token(Instant.now().plusSeconds(60), otraClave());

        assertThrows(RuntimeException.class, () -> servicio.validar(token));
    }

    @Test
    @DisplayName("Un token expirado se rechaza")
    void expirado() {
        String token = token(Instant.now().minusSeconds(1), clave());

        assertThrows(RuntimeException.class, () -> servicio.validar(token));
    }

    private String token(Instant expiracion, SecretKey clave) {
        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject("gerente")
                .issuedAt(Date.from(Instant.now().minusSeconds(120)))
                .expiration(Date.from(expiracion))
                .signWith(clave)
                .compact();
    }

    private SecretKey clave() {
        return Keys.hmacShaKeyFor(SECRETO.getBytes(StandardCharsets.UTF_8));
    }

    private SecretKey otraClave() {
        return Keys.hmacShaKeyFor(
                "otra-clave-de-prueba-con-al-menos-32-caracteres".getBytes(StandardCharsets.UTF_8));
    }
}

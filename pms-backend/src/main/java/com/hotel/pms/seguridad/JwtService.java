package com.hotel.pms.seguridad;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

import javax.crypto.SecretKey;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jws;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

/** Emisión y validación de tokens JWT (HS256). */
@Service
public class JwtService {

    private static final long VIGENCIA_MS = 8L * 60 * 60 * 1000;

    private final SecretKey clave;

    public JwtService(@Value("${pms.jwt.secreto}") String secreto) {
        this.clave = Keys.hmacShaKeyFor(secreto.getBytes(StandardCharsets.UTF_8));
    }

    public String generar(UsuarioAutenticado usuario) {
        Instant ahora = Instant.now();
        return Jwts.builder()
                .subject(usuario.nombreUsuario())
                .id(usuario.id().toString())
                .issuedAt(Date.from(ahora))
                .expiration(Date.from(ahora.plusMillis(VIGENCIA_MS)))
                .signWith(clave)
                .compact();
    }

    public IdentidadToken validar(String token) {
        Jws<Claims> jws = Jwts.parser().verifyWith(clave).build().parseSignedClaims(token);
        Claims datos = jws.getPayload();
        if (datos.getId() == null || datos.getSubject() == null || datos.getSubject().isBlank()) {
            throw new IllegalArgumentException("Token sin identidad");
        }
        return new IdentidadToken(UUID.fromString(datos.getId()), datos.getSubject());
    }

    /** La firma solo transporta identidad; los permisos nunca se toman del JWT. */
    public record IdentidadToken(UUID id, String nombreUsuario) {
    }
}

package com.hotel.pms.publico;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hotel.pms.comun.CredencialPublicaException;

@Service
public class CredencialesPublicasService {
    private static final SecureRandom ALEATORIO = new SecureRandom();
    private final JdbcClient jdbc;

    public CredencialesPublicasService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public CredencialEmitida emitir(UUID propiedad, UUID reserva, UUID retencion,
            String proposito, List<String> alcance, OffsetDateTime expira) {
        byte[] bytes = new byte[32];
        ALEATORIO.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO credencial_publica(
                    id, propiedad_id, reserva_id, retencion_id, proposito,
                    token_hash, alcance, expira_en)
                VALUES (:id, :propiedad, :reserva, :retencion, :proposito,
                        :hash, :alcance, :expira)
                """)
                .param("id", id).param("propiedad", propiedad)
                .param("reserva", reserva).param("retencion", retencion)
                .param("proposito", proposito).param("hash", hash(token))
                .param("alcance", alcance.toArray(String[]::new))
                .param("expira", expira).update();
        return new CredencialEmitida(id, token);
    }

    @Transactional
    public Credencial validar(String autorizacion, String proposito, String alcance) {
        String token = extraer(autorizacion);
        Credencial credencial = jdbc.sql("""
                SELECT id, propiedad_id, reserva_id, retencion_id, proposito,
                       alcance, expira_en
                  FROM credencial_publica
                 WHERE token_hash = :hash
                   AND revocada_en IS NULL
                   AND expira_en > CURRENT_TIMESTAMP
                 FOR UPDATE
                """)
                .param("hash", hash(token))
                .query((rs, fila) -> new Credencial(
                        rs.getObject("id", UUID.class),
                        rs.getObject("propiedad_id", UUID.class),
                        rs.getObject("reserva_id", UUID.class),
                        rs.getObject("retencion_id", UUID.class),
                        rs.getString("proposito"),
                        List.of((String[]) rs.getArray("alcance").getArray()),
                        rs.getObject("expira_en", OffsetDateTime.class)))
                .optional().orElseThrow(() ->
                        new CredencialPublicaException("Credencial pública inválida"));
        if (!credencial.proposito().equals(proposito)
                || !credencial.alcance().contains(alcance)) {
            throw new CredencialPublicaException("Propósito o alcance inválido");
        }
        return credencial;
    }

    @Transactional
    public void registrarUso(UUID id) {
        jdbc.sql("""
                UPDATE credencial_publica
                   SET cantidad_usos = cantidad_usos + 1, uso_en = CURRENT_TIMESTAMP
                 WHERE id = :id
                """).param("id", id).update();
    }

    public static String extraer(String autorizacion) {
        if (autorizacion == null || !autorizacion.startsWith("Publico ")
                || autorizacion.length() <= 8) {
            throw new CredencialPublicaException("Falta la credencial pública");
        }
        return autorizacion.substring(8);
    }

    public static String hash(String valor) {
        try {
            return java.util.HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256")
                            .digest(valor.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    public record CredencialEmitida(UUID id, String token) {
    }

    public record Credencial(UUID id, UUID propiedadId, UUID reservaId,
            UUID retencionId, String proposito, List<String> alcance,
            OffsetDateTime expiraEn) {
    }
}

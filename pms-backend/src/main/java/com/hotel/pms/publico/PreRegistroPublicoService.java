package com.hotel.pms.publico;

import static com.hotel.pms.publico.ContratoPublicoDto.*;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hotel.pms.comun.ConflictoOperacionException;
import com.hotel.pms.publico.CredencialesPublicasService.Credencial;

@Service
public class PreRegistroPublicoService {
    private final JdbcClient jdbc;
    private final CredencialesPublicasService credenciales;

    public PreRegistroPublicoService(
            JdbcClient jdbc, CredencialesPublicasService credenciales) {
        this.jdbc = jdbc;
        this.credenciales = credenciales;
    }

    @Transactional
    public PreRegistro consultar(String autorizacion) {
        Credencial credencial = credenciales.validar(
                autorizacion, "PRE_REGISTRO", "PRE_REGISTRO:LEER");
        return obtener(credencial.id());
    }

    @Transactional
    public PreRegistro completar(String autorizacion, String idempotencia,
            CompletarPreRegistro solicitud) {
        if (idempotencia == null || idempotencia.isBlank() || idempotencia.length() > 160) {
            throw new ConflictoOperacionException("Idempotency-Key es obligatorio");
        }
        if (!Boolean.TRUE.equals(solicitud.aceptaCondiciones())) {
            throw new ConflictoOperacionException(
                    "Debe aceptar las condiciones para completar el pre-registro");
        }
        Credencial credencial = credenciales.validar(
                autorizacion, "PRE_REGISTRO", "PRE_REGISTRO:ESCRIBIR");
        UUID preRegistro = jdbc.sql("""
                SELECT id FROM pre_registro WHERE credencial_publica_id = :credencial
                """).param("credencial", credencial.id()).query(UUID.class)
                .optional().orElseThrow(() ->
                        new ConflictoOperacionException("Pre-registro no habilitado"));
        String hash = CredencialesPublicasService.hash(
                idempotencia + "|" + solicitud.llegadaEstimada() + "|"
                        + solicitud.versionTerminos());
        jdbc.sql("""
                SELECT id FROM completar_pre_registro(
                    :id, :hash, :version, :llegada, :conservar)
                """).param("id", preRegistro).param("hash", hash)
                .param("version", solicitud.versionTerminos().trim())
                .param("llegada", solicitud.llegadaEstimada())
                .param("conservar", OffsetDateTime.now(ZoneOffset.UTC).plusDays(30))
                .query(UUID.class).single();
        return obtener(credencial.id());
    }

    private PreRegistro obtener(UUID credencial) {
        return jdbc.sql("""
                SELECT estado, llegada_estimada, acepta_condiciones, version_terminos
                  FROM pre_registro WHERE credencial_publica_id = :credencial
                """).param("credencial", credencial)
                .query((rs, fila) -> new PreRegistro(rs.getString("estado"),
                        rs.getObject("llegada_estimada", java.time.LocalTime.class),
                        rs.getBoolean("acepta_condiciones"),
                        rs.getString("version_terminos")))
                .optional().orElseThrow(() ->
                        new ConflictoOperacionException("Pre-registro no habilitado"));
    }
}

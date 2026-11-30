package com.hotel.pms.notificacion;

import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.hotel.pms.publico.CredencialesPublicasService;
import com.hotel.pms.publico.CredencialesPublicasService.CredencialEmitida;

@Component
public class NotificacionesSmtpJob {
    private final JdbcClient jdbc;
    private final CanalCorreo correo;
    private final CredencialesPublicasService credenciales;
    private final TransactionTemplate transaccion;
    private final String urlPreRegistro;

    public NotificacionesSmtpJob(JdbcClient jdbc, CanalCorreo correo,
            CredencialesPublicasService credenciales,
            PlatformTransactionManager gestor,
            @Value("${PMS_PRE_REGISTRO_URL:https://example.invalid/pre-registro}")
            String urlPreRegistro) {
        this.jdbc = jdbc;
        this.correo = correo;
        this.credenciales = credenciales;
        this.transaccion = new TransactionTemplate(gestor);
        this.urlPreRegistro = urlPreRegistro;
    }

    @Scheduled(fixedDelayString = "${PMS_SMTP_INTERVALO_MS:60000}")
    public void enviarPendientes() {
        for (int i = 0; i < 20; i++) {
            Envio envio = transaccion.execute(estado -> reclamar());
            if (envio == null) {
                return;
            }
            try {
                correo.enviar(envio.destinatario(), asunto(envio.tipo()), cuerpo(envio));
                transaccion.executeWithoutResult(estado -> enviado(envio.id()));
            } catch (RuntimeException ex) {
                transaccion.executeWithoutResult(estado -> fallido(envio));
            }
        }
    }

    private Envio reclamar() {
        jdbc.sql("""
                UPDATE notificacion_smtp_outbox SET estado = 'PENDIENTE',
                       ultimo_error = NULL
                 WHERE estado = 'FALLIDA' AND proximo_intento_en <= CURRENT_TIMESTAMP
                """).update();
        Base base = jdbc.sql("""
                WITH candidata AS (
                    SELECT id FROM notificacion_smtp_outbox
                     WHERE estado = 'PENDIENTE'
                       AND programada_en <= CURRENT_TIMESTAMP
                       AND proximo_intento_en <= CURRENT_TIMESTAMP
                     ORDER BY programada_en, id LIMIT 1
                     FOR UPDATE SKIP LOCKED
                )
                UPDATE notificacion_smtp_outbox n
                   SET estado = 'EN_PROCESO', intentos = intentos + 1
                  FROM candidata c, reserva r, huesped h
                 WHERE n.id = c.id AND r.id = n.reserva_id AND h.id = r.titular_id
                RETURNING n.id, n.reserva_id, n.tipo, h.correo, r.propiedad_id,
                          r.fecha_salida,
                          (SELECT zona_horaria FROM propiedad
                            WHERE id = r.propiedad_id) AS zona_horaria
                """).query((rs, fila) -> new Base(rs.getObject("id", UUID.class),
                        rs.getObject("reserva_id", UUID.class), rs.getString("tipo"),
                        rs.getString("correo"), rs.getObject("propiedad_id", UUID.class),
                        rs.getObject("fecha_salida", java.time.LocalDate.class),
                        rs.getString("zona_horaria")))
                .optional().orElse(null);
        if (base == null) {
            return null;
        }
        String token = null;
        UUID credencial = null;
        UUID preRegistro = null;
        if ("ENLACE_PRE_REGISTRO".equals(base.tipo())
                && !jdbc.sql("SELECT EXISTS(SELECT 1 FROM pre_registro WHERE reserva_id = :id)")
                        .param("id", base.reservaId()).query(Boolean.class).single()) {
            CredencialEmitida emitida = credenciales.emitir(base.propiedadId(),
                    base.reservaId(), null, "PRE_REGISTRO",
                    List.of("PRE_REGISTRO:LEER", "PRE_REGISTRO:ESCRIBIR"),
                    base.salida().plusDays(1).atStartOfDay()
                            .atZone(java.time.ZoneId.of(base.zonaHoraria()))
                            .toOffsetDateTime());
            preRegistro = UUID.randomUUID();
            jdbc.sql("""
                    INSERT INTO pre_registro(id, reserva_id, credencial_publica_id)
                    VALUES (:id, :reserva, :credencial)
                    """).param("id", preRegistro).param("reserva", base.reservaId())
                    .param("credencial", emitida.id()).update();
            token = emitida.token();
            credencial = emitida.id();
        }
        return new Envio(base.id(), base.tipo(), base.correo(), token,
                credencial, preRegistro);
    }

    private String cuerpo(Envio envio) {
        return switch (envio.tipo()) {
            case "CONFIRMACION" -> "Su reserva ha sido confirmada.";
            case "ENLACE_PRE_REGISTRO" -> envio.token() == null
                    ? "El pre-registro ya fue habilitado."
                    : "Complete su pre-registro en " + urlPreRegistro + "#" + envio.token();
            case "INSTRUCCIONES" ->
                    "Conserve sus credenciales y preséntese con identificación.";
            case "RECORDATORIO_72H" ->
                    "Recordatorio: su llegada es en aproximadamente 72 horas.";
            case "RECORDATORIO_24H" ->
                    "Recordatorio: su llegada es en aproximadamente 24 horas.";
            default -> "Información de su reserva.";
        };
    }

    private static String asunto(String tipo) {
        return switch (tipo) {
            case "CONFIRMACION" -> "Confirmación de reserva";
            case "ENLACE_PRE_REGISTRO" -> "Pre-registro";
            case "INSTRUCCIONES" -> "Instrucciones de llegada";
            default -> "Recordatorio de reserva";
        };
    }

    private void enviado(UUID id) {
        jdbc.sql("""
                UPDATE notificacion_smtp_outbox SET estado = 'ENVIADA',
                       enviada_en = CURRENT_TIMESTAMP, ultimo_error = NULL
                 WHERE id = :id AND estado = 'EN_PROCESO'
                """).param("id", id).update();
    }

    private void fallido(Envio envio) {
        if (envio.preRegistro() != null) {
            jdbc.sql("DELETE FROM pre_registro WHERE id = :id")
                    .param("id", envio.preRegistro()).update();
            jdbc.sql("""
                    UPDATE credencial_publica SET revocada_en = CURRENT_TIMESTAMP
                     WHERE id = :id AND revocada_en IS NULL
                    """).param("id", envio.credencial()).update();
        }
        jdbc.sql("""
                UPDATE notificacion_smtp_outbox SET estado = 'FALLIDA',
                       proximo_intento_en = CURRENT_TIMESTAMP
                           + least(intentos, 30) * interval '1 minute',
                       ultimo_error = 'fallo temporal de entrega SMTP'
                 WHERE id = :id AND estado = 'EN_PROCESO'
                """).param("id", envio.id()).update();
    }

    private record Base(UUID id, UUID reservaId, String tipo,
            String correo, UUID propiedadId, java.time.LocalDate salida,
            String zonaHoraria) {
    }
    private record Envio(UUID id, String tipo, String destinatario,
            String token, UUID credencial, UUID preRegistro) {
    }
}

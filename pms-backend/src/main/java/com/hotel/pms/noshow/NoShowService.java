package com.hotel.pms.noshow;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hotel.pms.comun.AccesoDenegadoException;
import com.hotel.pms.comun.ReglaNegocioException;
import com.hotel.pms.publico.CredencialesPublicasService;
import com.hotel.pms.seguridad.UsuarioAutenticado;

@Service
public class NoShowService {
    private static final UUID SISTEMA =
            UUID.fromString("00000000-0000-0000-0000-000000000803");
    private final JdbcClient jdbc;

    public NoShowService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public ResultadoNoShow registrarManual(
            UUID reservaId, String idempotencia, UsuarioAutenticado usuario) {
        if (usuario == null || !usuario.permisos().contains("RESERVA_MODIFICAR")) {
            throw new AccesoDenegadoException("Falta el permiso RESERVA_MODIFICAR");
        }
        return registrar(reservaId, idempotencia, "MANUAL", usuario.id());
    }

    @Transactional
    public int registrarAutomaticos() {
        List<Candidata> candidatas = jdbc.sql("""
                SELECT r.id, p.fecha_operativa
                  FROM reserva r
                  JOIN propiedad p ON p.id = r.propiedad_id
                 WHERE r.estado = 'CONFIRMADA'
                   AND r.fecha_entrada <= p.fecha_operativa
                   AND NOT EXISTS (SELECT 1 FROM estancia e WHERE e.reserva_id = r.id)
                   AND CURRENT_TIMESTAMP >=
                       ((r.fecha_entrada + coalesce(
                           r.hora_limite_llegada, p.hora_limite_llegada))
                        AT TIME ZONE p.zona_horaria)
                 ORDER BY r.fecha_entrada, r.id
                 LIMIT 100
                 FOR UPDATE OF r SKIP LOCKED
                """).query((rs, fila) -> new Candidata(
                        rs.getObject("id", UUID.class),
                        rs.getObject("fecha_operativa", LocalDate.class))).list();
        int procesadas = 0;
        for (Candidata candidata : candidatas) {
            registrar(candidata.id(), "automatico:" + candidata.id() + ":"
                    + candidata.fechaOperativa(), "AUTOMATICO", SISTEMA);
            procesadas++;
        }
        return procesadas;
    }

    private ResultadoNoShow registrar(UUID reservaId, String idempotencia,
            String modalidad, UUID actor) {
        if (idempotencia == null || idempotencia.isBlank() || idempotencia.length() > 160) {
            throw new ReglaNegocioException("Idempotency-Key es obligatorio");
        }
        UUID operacion = UUID.nameUUIDFromBytes(
                (modalidad + ":" + actor + ":" + idempotencia)
                        .getBytes(StandardCharsets.UTF_8));
        String hash = CredencialesPublicasService.hash(
                reservaId + "|" + modalidad + "|" + actor);
        ResultadoNoShow resultado = jdbc.sql("""
                SELECT reserva_id, modalidad, fecha_operativa_no_show,
                       cargo_segun_politica, cargo_neto, registrado_en
                  FROM registrar_no_show(
                      :id, :reserva, :operacion, :hash, :modalidad, :actor)
                """).param("id", UUID.nameUUIDFromBytes(
                        ("no-show:" + operacion).getBytes(StandardCharsets.UTF_8)))
                .param("reserva", reservaId).param("operacion", operacion)
                .param("hash", hash).param("modalidad", modalidad).param("actor", actor)
                .query((rs, fila) -> new ResultadoNoShow(
                        rs.getObject("reserva_id", UUID.class), "NO_SHOW",
                        rs.getString("modalidad"),
                        rs.getObject("fecha_operativa_no_show", LocalDate.class),
                        rs.getBigDecimal("cargo_segun_politica"),
                        rs.getBigDecimal("cargo_neto"),
                        rs.getObject("registrado_en", OffsetDateTime.class))).single();
        jdbc.sql("""
                INSERT INTO bitacora(
                    id, usuario_id, entidad, entidad_id, campo,
                    valor_anterior, valor_nuevo, accion)
                VALUES (:id, :actor, 'reserva', :reserva, 'estado',
                        'CONFIRMADA', 'NO_SHOW', 'NO_SHOW')
                ON CONFLICT (id) DO NOTHING
                """).param("id", UUID.nameUUIDFromBytes(
                        ("bitacora:no-show:" + operacion).getBytes(StandardCharsets.UTF_8)))
                .param("actor", actor).param("reserva", reservaId).update();
        return resultado;
    }

    public record ResultadoNoShow(UUID reservaId, String estado, String modalidad,
            LocalDate fechaOperativa, BigDecimal cargoSegunPolitica,
            BigDecimal cargoPendiente, OffsetDateTime registradoEn) {
    }

    private record Candidata(UUID id, LocalDate fechaOperativa) {
    }
}

package com.hotel.pms.huesped;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hotel.pms.comun.RecursoNoEncontradoException;
import com.hotel.pms.comun.AccesoDenegadoException;
import com.hotel.pms.seguridad.UsuarioAutenticado;

/** Perfil e historial del huésped titular de una reserva (HU-09, RN-15). */
@Service
public class HuespedService {

    private final JdbcClient jdbc;

    public HuespedService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public HuespedPerfilDto perfil(UUID reservaId) {
        UUID huespedId = jdbc.sql("SELECT titular_id FROM reserva WHERE id = :id")
                .param("id", reservaId)
                .query((rs, fila) -> rs.getObject("titular_id", UUID.class))
                .optional()
                .orElseThrow(() -> new RecursoNoEncontradoException("Reserva no encontrada: " + reservaId));

        HuespedPerfilDto perfil = jdbc.sql("""
                SELECT nombre, notas, preferencias, consentimiento_datos,
                       solicitud_supresion, datos_anonimizados
                   FROM huesped WHERE id = :id
                """)
                .param("id", huespedId)
                .query((rs, fila) -> new HuespedPerfilDto(
                        rs.getString("nombre"),
                        rs.getString("notas"),
                        rs.getString("preferencias"),
                        rs.getBoolean("consentimiento_datos"),
                        rs.getBoolean("solicitud_supresion"),
                        rs.getBoolean("datos_anonimizados"),
                        List.of()))
                .optional()
                .orElseThrow(() -> new RecursoNoEncontradoException("Huésped no encontrado: " + huespedId));

        List<EstanciaAnteriorDto> historial = jdbc.sql("""
                SELECT r.codigo_confirmacion, e.llegada_real, e.salida_real, r.estado,
                       hab.numero, r.total
                  FROM estancia e
                  JOIN reserva r ON r.id = e.reserva_id
                  JOIN habitacion hab ON hab.id = e.habitacion_id
                 WHERE r.titular_id = :huesped
                   AND r.id <> :reserva
                   AND e.salida_real IS NOT NULL
                   AND e.salida_real <= now()
                 ORDER BY e.salida_real DESC, e.id DESC
                """)
                .param("huesped", huespedId)
                .param("reserva", reservaId)
                .query((rs, fila) -> new EstanciaAnteriorDto(
                        rs.getString("codigo_confirmacion"),
                        rs.getObject("llegada_real", OffsetDateTime.class),
                        rs.getObject("salida_real", OffsetDateTime.class),
                        rs.getString("estado"),
                        rs.getString("numero"),
                        rs.getBigDecimal("total")))
                .list();
        return new HuespedPerfilDto(
                perfil.nombre(), perfil.notas(), perfil.preferencias(), perfil.consentimientoDatos(),
                perfil.solicitudSupresion(), perfil.datosAnonimizados(),
                historial);
    }

    @Transactional
    public HuespedPerfilDto actualizar(UUID reservaId, ActualizarPerfilHuespedRequest solicitud,
            UsuarioAutenticado usuario) {
        exigirModificacion(usuario);
        PerfilActual actual = jdbc.sql("""
                SELECT h.id, h.notas, h.preferencias
                  FROM reserva r
                  JOIN huesped h ON h.id = r.titular_id
                 WHERE r.id = :reserva
                 FOR UPDATE OF h
                """)
                .param("reserva", reservaId)
                .query((rs, fila) -> new PerfilActual(
                        rs.getObject("id", UUID.class),
                        rs.getString("notas"),
                        rs.getString("preferencias")))
                .optional()
                .orElseThrow(() -> new RecursoNoEncontradoException("Reserva no encontrada: " + reservaId));

        String notas = normalizar(solicitud.notas());
        String preferencias = normalizar(solicitud.preferencias());
        boolean cambioNotas = !Objects.equals(actual.notas(), notas);
        boolean cambioPreferencias = !Objects.equals(actual.preferencias(), preferencias);
        if (!cambioNotas && !cambioPreferencias) {
            return perfil(reservaId);
        }

        jdbc.sql("""
                UPDATE huesped
                   SET notas = :notas, preferencias = :preferencias
                 WHERE id = :id
                """)
                .param("notas", notas)
                .param("preferencias", preferencias)
                .param("id", actual.id())
                .update();
        if (cambioNotas) {
            auditar(actual.id(), usuario.id(), "notas");
        }
        if (cambioPreferencias) {
            auditar(actual.id(), usuario.id(), "preferencias");
        }
        return perfil(reservaId);
    }

    private void auditar(UUID huespedId, UUID actorId, String campo) {
        jdbc.sql("""
                INSERT INTO bitacora
                    (id, usuario_id, entidad, entidad_id, campo,
                     valor_anterior, valor_nuevo, accion)
                VALUES (:id, :actor, 'huesped', :huesped, :campo,
                        '[VALOR ANTERIOR]', '[VALOR ACTUALIZADO]', 'MODIFICAR')
                """)
                .param("id", UUID.randomUUID())
                .param("actor", actorId)
                .param("huesped", huespedId)
                .param("campo", campo)
                .update();
    }

    private static String normalizar(String valor) {
        if (valor == null) {
            return null;
        }
        String limpio = valor.trim();
        return limpio.isEmpty() ? null : limpio;
    }

    private static void exigirModificacion(UsuarioAutenticado usuario) {
        if (usuario == null || !usuario.permisos().contains("RESERVA_MODIFICAR")) {
            throw new AccesoDenegadoException("Falta el permiso RESERVA_MODIFICAR");
        }
    }

    private record PerfilActual(UUID id, String notas, String preferencias) {
    }
}

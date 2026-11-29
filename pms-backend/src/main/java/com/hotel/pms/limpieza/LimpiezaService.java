package com.hotel.pms.limpieza;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hotel.pms.comun.AccesoDenegadoException;
import com.hotel.pms.comun.ConflictoOperacionException;
import com.hotel.pms.comun.RecursoNoEncontradoException;
import com.hotel.pms.seguridad.UsuarioAutenticado;

@Service
public class LimpiezaService {

    private static final Map<EstadoLimpieza, EstadoLimpieza> SIGUIENTE = Map.of(
            EstadoLimpieza.SUCIA, EstadoLimpieza.EN_LIMPIEZA,
            EstadoLimpieza.EN_LIMPIEZA, EstadoLimpieza.LIMPIA,
            EstadoLimpieza.LIMPIA, EstadoLimpieza.INSPECCIONADA);

    private static final String SQL_TAREA = """
            SELECT h.id, h.numero, h.piso, h.estado_limpieza,
                   min(r.fecha_entrada) FILTER (
                       WHERE r.estado = 'CONFIRMADA'
                         AND r.fecha_entrada >= p.fecha_operativa
                   ) AS proxima_llegada
              FROM habitacion h
              JOIN propiedad p ON p.id = h.propiedad_id
              LEFT JOIN reserva_habitacion rh ON rh.habitacion_id = h.id
              LEFT JOIN reserva r ON r.id = rh.reserva_id
             WHERE h.id = :id
             GROUP BY h.id, h.numero, h.piso, h.estado_limpieza
            """;

    private final JdbcClient jdbc;
    private final Clock reloj;

    public LimpiezaService(JdbcClient jdbc, Clock reloj) {
        this.jdbc = jdbc;
        this.reloj = reloj;
    }

    public List<TareaLimpiezaDto> listar(UsuarioAutenticado usuario) {
        exigir(usuario);
        return jdbc.sql("""
                SELECT h.id, h.numero, h.piso, h.estado_limpieza,
                       min(r.fecha_entrada) FILTER (
                           WHERE r.estado = 'CONFIRMADA'
                             AND r.fecha_entrada >= p.fecha_operativa
                       ) AS proxima_llegada
                  FROM habitacion h
                  JOIN propiedad p ON p.id = h.propiedad_id
                  LEFT JOIN reserva_habitacion rh ON rh.habitacion_id = h.id
                  LEFT JOIN reserva r ON r.id = rh.reserva_id
                 WHERE h.estado_limpieza IN ('SUCIA', 'EN_LIMPIEZA', 'LIMPIA')
                   AND h.propiedad_id = (SELECT id FROM propiedad LIMIT 1)
                 GROUP BY h.id, h.numero, h.piso, h.estado_limpieza
                 ORDER BY proxima_llegada NULLS LAST, h.numero
                """)
                .query(this::mapear)
                .list();
    }

    @Transactional
    public TareaLimpiezaDto cambiarEstado(
            UUID id, CambiarEstadoLimpiezaRequest solicitud, UsuarioAutenticado usuario) {
        exigir(usuario);
        EstadoLimpieza actual = jdbc.sql("""
                SELECT estado_limpieza FROM habitacion WHERE id = :id FOR UPDATE
                """)
                .param("id", id)
                .query(String.class)
                .optional()
                .map(EstadoLimpieza::valueOf)
                .orElseThrow(() -> new RecursoNoEncontradoException(
                        "Habitación no encontrada: " + id));
        EstadoLimpieza esperado = SIGUIENTE.get(actual);
        if (esperado == null || esperado != solicitud.estado()) {
            throw new ConflictoOperacionException(
                    "Transición de limpieza no permitida: " + actual + " → " + solicitud.estado());
        }
        jdbc.sql("""
                UPDATE habitacion
                   SET estado_limpieza = :estado, fuera_de_servicio = false
                 WHERE id = :id
                """)
                .param("estado", solicitud.estado().name())
                .param("id", id)
                .update();
        OffsetDateTime ahora = reloj.instant().atOffset(ZoneOffset.UTC);
        jdbc.sql("""
                INSERT INTO bitacora (id, usuario_id, entidad, entidad_id, campo,
                                      valor_anterior, valor_nuevo, accion, fecha)
                VALUES (:bitacora, :usuario, 'habitacion', :habitacion, 'estado_limpieza',
                        :anterior, :nuevo, 'CAMBIAR_ESTADO', :fecha)
                """)
                .param("bitacora", UUID.randomUUID())
                .param("usuario", usuario.id())
                .param("habitacion", id)
                .param("anterior", actual.name())
                .param("nuevo", solicitud.estado().name())
                .param("fecha", ahora)
                .update();
        return jdbc.sql(SQL_TAREA)
                .param("id", id)
                .query(this::mapear)
                .single();
    }

    private TareaLimpiezaDto mapear(java.sql.ResultSet rs, int fila)
            throws java.sql.SQLException {
        return new TareaLimpiezaDto(
                rs.getObject("id", UUID.class),
                rs.getString("numero"),
                rs.getInt("piso"),
                EstadoLimpieza.valueOf(rs.getString("estado_limpieza")),
                rs.getObject("proxima_llegada", LocalDate.class));
    }

    private static void exigir(UsuarioAutenticado usuario) {
        if (usuario == null || !usuario.permisos().contains("HABITACION_ESTADO_CAMBIAR")) {
            throw new AccesoDenegadoException("Falta el permiso HABITACION_ESTADO_CAMBIAR");
        }
    }
}

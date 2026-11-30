package com.hotel.pms.calendario;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hotel.pms.comun.AccesoDenegadoException;
import com.hotel.pms.comun.RangoInvalidoException;
import com.hotel.pms.seguridad.UsuarioAutenticado;

/** Consulta de ocupación sin información personal de huéspedes. */
@Service
public class CalendarioService {

    private static final Set<Integer> DIAS_PERMITIDOS = Set.of(7, 14, 30);
    private static final Set<String> ESTADOS_VISIBLES =
            Set.of("PENDIENTE", "CONFIRMADA", "EN_CASA");

    private final JdbcClient jdbc;

    public CalendarioService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public CalendarioDto consultar(LocalDate desde, int dias, String tipo,
            String habitacion, String estado, UsuarioAutenticado usuario) {
        return consultar(desde, dias, tipo, null, habitacion, estado, usuario);
    }

    @Transactional(readOnly = true)
    public CalendarioDto consultar(LocalDate desde, int dias, String tipo, Integer piso,
            String habitacion, String estado, UsuarioAutenticado usuario) {
        exigirPermiso(usuario);
        if (!DIAS_PERMITIDOS.contains(dias)) {
            throw new RangoInvalidoException("Los días deben ser exactamente 7, 14 o 30");
        }
        if (piso != null && piso < 0) {
            throw new RangoInvalidoException("El piso no puede ser negativo");
        }
        String estadoNormalizado = normalizar(estado);
        if (estadoNormalizado != null && !ESTADOS_VISIBLES.contains(estadoNormalizado)) {
            throw new RangoInvalidoException(
                    "El estado debe ser PENDIENTE, CONFIRMADA o EN_CASA");
        }
        Propiedad propiedad = jdbc.sql("""
                SELECT fecha_operativa, zona_horaria
                  FROM propiedad
                 ORDER BY id
                 LIMIT 1
                """)
                .query((rs, fila) -> new Propiedad(
                        rs.getObject("fecha_operativa", LocalDate.class),
                        rs.getString("zona_horaria")))
                .single();
        LocalDate inicio = desde == null ? propiedad.fechaOperativa() : desde;
        LocalDate fin = inicio.plusDays(dias);

        var filas = new LinkedHashMap<UUID, FilaMutable>();
        jdbc.sql("""
                SELECT h.id, h.numero, h.piso, th.codigo AS tipo
                  FROM habitacion h
                  JOIN tipo_habitacion th ON th.id = h.tipo_habitacion_id
                 WHERE (CAST(:tipo AS text) IS NULL
                        OR upper(th.codigo) = upper(CAST(:tipo AS text)))
                   AND (CAST(:piso AS integer) IS NULL
                        OR h.piso = CAST(:piso AS integer))
                   AND (CAST(:habitacion AS text) IS NULL
                        OR h.id::text = CAST(:habitacion AS text)
                        OR h.numero = CAST(:habitacion AS text))
                 ORDER BY h.numero
                """)
                .param("tipo", textoONulo(tipo))
                .param("piso", piso)
                .param("habitacion", textoONulo(habitacion))
                .query((rs, numeroFila) -> new FilaMutable(
                        rs.getObject("id", UUID.class), rs.getString("numero"),
                        rs.getInt("piso"), rs.getString("tipo")))
                .list()
                .forEach(fila -> filas.put(fila.id, fila));

        if (!filas.isEmpty()) {
            jdbc.sql("""
                    SELECT DISTINCT rh.habitacion_id, r.id AS reserva_id,
                           r.codigo_confirmacion, r.estado,
                           rh.fecha_entrada, rh.fecha_salida
                      FROM reserva_habitacion rh
                      JOIN reserva r ON r.id = rh.reserva_id
                     WHERE rh.habitacion_id IS NOT NULL
                       AND r.estado IN ('PENDIENTE','CONFIRMADA','EN_CASA')
                       AND (CAST(:estado AS text) IS NULL
                            OR r.estado = CAST(:estado AS text))
                       AND daterange(rh.fecha_entrada, rh.fecha_salida, '[)')
                           && daterange(CAST(:desde AS date), CAST(:hasta AS date), '[)')
                     ORDER BY rh.habitacion_id, rh.fecha_entrada, r.id
                    """)
                    .param("estado", estadoNormalizado)
                    .param("desde", inicio)
                    .param("hasta", fin)
                    .query(this::mapearOcupacion)
                    .list()
                    .forEach(fila -> {
                        FilaMutable destino = filas.get(fila.habitacionId());
                        if (destino != null) {
                            destino.ocupaciones.add(fila.ocupacion());
                        }
                    });

            if (estadoNormalizado == null) {
                jdbc.sql("""
                        SELECT ri.habitacion_id, ri.id, ri.fecha_entrada,
                               ri.fecha_salida, ri.expira_en
                          FROM retencion_inventario ri
                         WHERE ri.estado = 'ACTIVA'
                           AND ri.expira_en > CURRENT_TIMESTAMP
                           AND daterange(ri.fecha_entrada, ri.fecha_salida, '[)')
                               && daterange(CAST(:desde AS date), CAST(:hasta AS date), '[)')
                           AND NOT EXISTS (
                               SELECT 1
                                 FROM reserva r
                                 JOIN reserva_habitacion rh ON rh.reserva_id = r.id
                                WHERE r.id = ri.reserva_id
                                  AND r.estado = 'PENDIENTE'
                                  AND rh.habitacion_id = ri.habitacion_id
                                  AND daterange(rh.fecha_entrada, rh.fecha_salida, '[)')
                                      && daterange(CAST(:desde AS date), CAST(:hasta AS date), '[)')
                           )
                         ORDER BY ri.habitacion_id, ri.fecha_entrada, ri.id
                        """)
                        .param("desde", inicio)
                        .param("hasta", fin)
                        .query(this::mapearRetencion)
                        .list()
                        .forEach(fila -> {
                            FilaMutable destino = filas.get(fila.habitacionId());
                            if (destino != null) {
                                destino.retenciones.add(fila.retencion());
                            }
                        });
            }
        }

        List<FilaCalendarioDto> respuesta = filas.values().stream()
                .map(FilaMutable::dto)
                .toList();
        return new CalendarioDto(inicio, fin, propiedad.fechaOperativa(),
                propiedad.zonaHoraria(), respuesta);
    }

    private OcupacionFila mapearOcupacion(ResultSet rs, int fila) throws SQLException {
        return new OcupacionFila(rs.getObject("habitacion_id", UUID.class),
                new OcupacionCalendarioDto(
                        rs.getObject("reserva_id", UUID.class),
                        rs.getString("codigo_confirmacion"), rs.getString("estado"),
                        rs.getObject("fecha_entrada", LocalDate.class),
                        rs.getObject("fecha_salida", LocalDate.class)));
    }

    private RetencionFila mapearRetencion(ResultSet rs, int fila) throws SQLException {
        return new RetencionFila(rs.getObject("habitacion_id", UUID.class),
                new RetencionCalendarioDto(
                        rs.getObject("id", UUID.class),
                        rs.getObject("fecha_entrada", LocalDate.class),
                        rs.getObject("fecha_salida", LocalDate.class),
                        rs.getObject("expira_en", OffsetDateTime.class)));
    }

    private static void exigirPermiso(UsuarioAutenticado usuario) {
        if (usuario == null || !usuario.permisos().contains("REPORTE_VER")) {
            throw new AccesoDenegadoException("Falta el permiso REPORTE_VER");
        }
    }

    private static String normalizar(String valor) {
        String texto = textoONulo(valor);
        return texto == null ? null : texto.toUpperCase(Locale.ROOT);
    }

    private static String textoONulo(String valor) {
        return valor == null || valor.isBlank() ? null : valor.trim();
    }

    private record Propiedad(LocalDate fechaOperativa, String zonaHoraria) {
    }

    private record OcupacionFila(UUID habitacionId, OcupacionCalendarioDto ocupacion) {
    }

    private record RetencionFila(UUID habitacionId, RetencionCalendarioDto retencion) {
    }

    private static final class FilaMutable {
        private final UUID id;
        private final String numero;
        private final Integer piso;
        private final String tipo;
        private final List<OcupacionCalendarioDto> ocupaciones = new ArrayList<>();
        private final List<RetencionCalendarioDto> retenciones = new ArrayList<>();

        private FilaMutable(UUID id, String numero, Integer piso, String tipo) {
            this.id = id;
            this.numero = numero;
            this.piso = piso;
            this.tipo = tipo;
        }

        private FilaCalendarioDto dto() {
            return new FilaCalendarioDto(id, numero, piso, tipo,
                    List.copyOf(ocupaciones), List.copyOf(retenciones));
        }
    }
}

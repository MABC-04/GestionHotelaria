package com.hotel.pms.administracion;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Consulta de la bitácora append-only (HU-27, RN-12). */
@Service
public class BitacoraService {

    private static final String SQL = """
            SELECT b.id, b.entidad, b.entidad_id, b.campo, b.valor_anterior, b.valor_nuevo,
                   b.accion, b.fecha, u.nombre_usuario AS usuario
              FROM bitacora b
              JOIN usuario u ON u.id = b.usuario_id
             WHERE (CAST(:entidad AS text) IS NULL OR b.entidad = CAST(:entidad AS text))
               AND (CAST(:entidadId AS uuid) IS NULL OR b.entidad_id = CAST(:entidadId AS uuid))
               AND (CAST(:desde AS date) IS NULL OR b.fecha >= CAST(:desde AS date))
               AND (CAST(:hasta AS date) IS NULL OR b.fecha < CAST(:hasta AS date))
             ORDER BY b.fecha DESC, b.id DESC
             LIMIT :limite
            """;

    private final JdbcClient jdbc;

    public BitacoraService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<BitacoraDto> listar(String entidad, UUID entidadId, LocalDate desde, LocalDate hasta,
            Integer limite) {
        int filas = limite == null ? 100 : Math.max(1, Math.min(limite, 500));
        return jdbc.sql(SQL)
                .param("entidad", entidad)
                .param("entidadId", entidadId)
                .param("desde", desde)
                .param("hasta", hasta)
                .param("limite", filas)
                .query((rs, fila) -> new BitacoraDto(
                        rs.getObject("id", UUID.class),
                        rs.getString("entidad"),
                        rs.getObject("entidad_id", UUID.class),
                        rs.getString("campo"),
                        rs.getString("valor_anterior"),
                        rs.getString("valor_nuevo"),
                        rs.getString("accion"),
                        rs.getObject("fecha", OffsetDateTime.class),
                        rs.getString("usuario")))
                .list();
    }
}

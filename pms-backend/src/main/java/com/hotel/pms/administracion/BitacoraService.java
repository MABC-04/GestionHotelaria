package com.hotel.pms.administracion;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.text.Normalizer;
import java.util.Locale;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hotel.pms.comun.RangoInvalidoException;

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
               AND (CAST(:actor AS text) IS NULL OR lower(u.nombre_usuario) = lower(CAST(:actor AS text)))
               AND (CAST(:accion AS text) IS NULL OR b.accion = CAST(:accion AS text))
             ORDER BY b.fecha DESC, b.id DESC
             LIMIT :tamano OFFSET :desplazamiento
            """;

    private static final String SQL_TOTAL = """
            SELECT count(*)
              FROM bitacora b
              JOIN usuario u ON u.id = b.usuario_id
             WHERE (CAST(:entidad AS text) IS NULL OR b.entidad = CAST(:entidad AS text))
               AND (CAST(:entidadId AS uuid) IS NULL OR b.entidad_id = CAST(:entidadId AS uuid))
               AND (CAST(:desde AS date) IS NULL OR b.fecha >= CAST(:desde AS date))
               AND (CAST(:hasta AS date) IS NULL OR b.fecha < CAST(:hasta AS date))
               AND (CAST(:actor AS text) IS NULL OR lower(u.nombre_usuario) = lower(CAST(:actor AS text)))
               AND (CAST(:accion AS text) IS NULL OR b.accion = CAST(:accion AS text))
            """;

    private final JdbcClient jdbc;

    public BitacoraService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<BitacoraDto> listar(String entidad, UUID entidadId, LocalDate desde, LocalDate hasta,
            Integer limite) {
        int filas = limite == null ? 100 : Math.max(1, Math.min(limite, 500));
        return listar(entidad, entidadId, desde, hasta, null, null, 0, filas).contenido();
    }

    @Transactional(readOnly = true)
    public PaginaBitacoraDto listar(String entidad, UUID entidadId, LocalDate desde, LocalDate hasta,
            String actor, String accion, int pagina, int tamano) {
        if (pagina < 0) {
            throw new RangoInvalidoException("La página no puede ser negativa");
        }
        if (tamano < 1 || tamano > 500) {
            throw new RangoInvalidoException("El tamaño debe estar entre 1 y 500");
        }
        if (desde != null && hasta != null && !desde.isBefore(hasta)) {
            throw new RangoInvalidoException("La fecha de inicio debe ser anterior a la de fin");
        }
        String actorFiltrado = textoOpcional(actor);
        String accionFiltrada = textoOpcional(accion);
        long total = consultaBase(SQL_TOTAL, entidad, entidadId, desde, hasta, actorFiltrado, accionFiltrada)
                .query(Long.class).single();
        List<BitacoraDto> contenido = consultaBase(
                SQL, entidad, entidadId, desde, hasta, actorFiltrado, accionFiltrada)
                .param("tamano", tamano)
                .param("desplazamiento", Math.multiplyExact((long) pagina, tamano))
                .query((rs, fila) -> {
                    String campo = rs.getString("campo");
                    boolean sensible = esCampoSensible(campo);
                    return new BitacoraDto(
                            rs.getObject("id", UUID.class),
                            rs.getString("entidad"),
                            rs.getObject("entidad_id", UUID.class),
                            campo,
                            sensible ? "[REDACTADO]" : rs.getString("valor_anterior"),
                            sensible ? "[REDACTADO]" : rs.getString("valor_nuevo"),
                            rs.getString("accion"),
                            rs.getObject("fecha", OffsetDateTime.class),
                            rs.getString("usuario"));
                })
                .list();
        int totalPaginas = total == 0 ? 0 : (int) Math.ceil((double) total / tamano);
        return new PaginaBitacoraDto(contenido, pagina, tamano, total, totalPaginas,
                pagina == 0, pagina >= Math.max(0, totalPaginas - 1));
    }

    private JdbcClient.StatementSpec consultaBase(String sql, String entidad, UUID entidadId,
            LocalDate desde, LocalDate hasta, String actor, String accion) {
        return jdbc.sql(sql)
                .param("entidad", entidad)
                .param("entidadId", entidadId)
                .param("desde", desde)
                .param("hasta", hasta)
                .param("actor", actor)
                .param("accion", accion);
    }

    private static String textoOpcional(String valor) {
        return valor == null || valor.isBlank() ? null : valor.trim();
    }

    private static boolean esCampoSensible(String campo) {
        if (campo == null) {
            return true;
        }
        String normalizado = Normalizer.normalize(campo, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT);
        return normalizado.contains("clave")
                || normalizado.contains("password")
                || normalizado.contains("contrasena")
                || normalizado.contains("token")
                || normalizado.contains("secreto")
                || normalizado.contains("correo")
                || normalizado.contains("telefono")
                || normalizado.contains("documento")
                || normalizado.contains("nombre")
                || normalizado.contains("apellido")
                || normalizado.contains("direccion")
                || normalizado.contains("contacto")
                || normalizado.contains("huesped")
                || normalizado.contains("titular")
                || normalizado.contains("identidad")
                || normalizado.contains("nacimiento")
                || normalizado.contains("nacionalidad")
                || normalizado.contains("personal")
                || normalizado.contains("notas")
                || normalizado.contains("preferencias")
                || normalizado.equals("datos");
    }
}

package com.hotel.pms.retencion;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hotel.pms.comun.AccesoDenegadoException;
import com.hotel.pms.comun.ConflictoOperacionException;
import com.hotel.pms.comun.RecursoNoEncontradoException;
import com.hotel.pms.seguridad.UsuarioAutenticado;

/**
 * Fachada de las funciones autoritativas de V7. El vencimiento y el TTL se
 * calculan siempre con el reloj de PostgreSQL.
 */
@Service
public class RetencionService {

    private static final int LOTE_EXPIRACION = 100;
    private static final String PREFIJO_TOKEN = "retencion:v1:";

    private static final String SQL_DTO = """
            SELECT ri.id, ri.habitacion_id, ri.fecha_entrada, ri.fecha_salida,
                   estado_efectivo_retencion(ri.id) AS estado,
                   ri.creada_en, ri.expira_en, ri.reserva_id,
                   GREATEST(0, EXTRACT(EPOCH FROM
                       (ri.expira_en - CURRENT_TIMESTAMP))::bigint) AS segundos_restantes
              FROM retencion_inventario ri
             WHERE ri.id = :id
               AND ri.token_sesion LIKE :propietario
            """;

    private final JdbcClient jdbc;

    public RetencionService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public ResultadoCrearRetencion crear(CrearRetencionRequest solicitud, UsuarioAutenticado usuario) {
        exigirCrear(usuario);
        String token = token(usuario.id(), solicitud.operacionId());
        UUID id = idCanonico(token);
        boolean existente = jdbc.sql("""
                SELECT EXISTS (
                    SELECT 1 FROM retencion_inventario WHERE token_sesion = :token
                )
                """)
                .param("token", token)
                .query(Boolean.class)
                .single();

        UUID tipo = jdbc.sql("SELECT tipo_habitacion_id FROM habitacion WHERE id = :id")
                .param("id", solicitud.habitacionId())
                .query(UUID.class)
                .optional()
                .orElseThrow(() -> new RecursoNoEncontradoException("Habitación no encontrada"));

        jdbc.sql("""
                SELECT id FROM crear_retencion(
                    :id, :habitacion, :tipo, NULL, :entrada, :salida, :token)
                """)
                .param("id", id)
                .param("habitacion", solicitud.habitacionId())
                .param("tipo", tipo)
                .param("entrada", solicitud.fechaEntrada())
                .param("salida", solicitud.fechaSalida())
                .param("token", token)
                .query(UUID.class)
                .single();
        return new ResultadoCrearRetencion(obtenerPropia(id, usuario.id()), !existente);
    }

    public RetencionDto obtener(UUID id, UsuarioAutenticado usuario) {
        exigirCrear(usuario);
        return obtenerPropia(id, usuario.id());
    }

    @Transactional
    public RetencionDto liberar(UUID id, UsuarioAutenticado usuario) {
        exigirCrear(usuario);
        RetencionDto propia = obtenerPropia(id, usuario.id());
        jdbc.sql("SELECT id FROM liberar_retencion(:id, :reserva)")
                .param("id", id)
                .param("reserva", propia.reservaId())
                .query(UUID.class)
                .single();
        return obtenerPropia(id, usuario.id());
    }

    /**
     * Solo lo invoca el ciclo de alta de reserva, nunca un controlador.
     */
    @Transactional
    public void vincularParaReserva(UUID retencionId, UUID reservaId, UUID habitacionId,
            UUID tipoHabitacionId, LocalDate entrada, LocalDate salida, UsuarioAutenticado usuario) {
        RetencionCiclo retencion = retencionCicloPropia(retencionId, usuario.id());
        if (!retencion.habitacionId().equals(habitacionId)
                || !retencion.tipoHabitacionId().equals(tipoHabitacionId)
                || !retencion.entrada().equals(entrada)
                || !retencion.salida().equals(salida)) {
            throw new ConflictoOperacionException(
                    "La retención no corresponde a la habitación y rango de la reserva");
        }
        jdbc.sql("SELECT id FROM vincular_retencion(:id, :reserva)")
                .param("id", retencionId)
                .param("reserva", reservaId)
                .query(UUID.class)
                .single();
    }

    /**
     * Consumo deliberadamente sin endpoint público.
     */
    @Transactional
    public void consumirParaReserva(UUID retencionId, UUID reservaId) {
        jdbc.sql("SELECT id FROM consumir_retencion(:id, :reserva)")
                .param("id", retencionId)
                .param("reserva", reservaId)
                .query(UUID.class)
                .single();
    }

    @Transactional
    public int expirarVencidas() {
        return jdbc.sql("SELECT expirar_retenciones(:limite)")
                .param("limite", LOTE_EXPIRACION)
                .query(Integer.class)
                .single();
    }

    private RetencionDto obtenerPropia(UUID id, UUID usuarioId) {
        return jdbc.sql(SQL_DTO)
                .param("id", id)
                .param("propietario", patronPropietario(usuarioId))
                .query((rs, fila) -> new RetencionDto(
                        rs.getObject("id", UUID.class),
                        rs.getObject("habitacion_id", UUID.class),
                        rs.getObject("fecha_entrada", LocalDate.class),
                        rs.getObject("fecha_salida", LocalDate.class),
                        rs.getString("estado"),
                        rs.getObject("creada_en", OffsetDateTime.class),
                        rs.getObject("expira_en", OffsetDateTime.class),
                        rs.getObject("reserva_id", UUID.class),
                        rs.getLong("segundos_restantes")))
                .optional()
                .orElseThrow(() -> new RecursoNoEncontradoException("Retención no encontrada"));
    }

    private RetencionCiclo retencionCicloPropia(UUID id, UUID usuarioId) {
        return jdbc.sql("""
                SELECT habitacion_id, tipo_habitacion_id, fecha_entrada, fecha_salida
                  FROM retencion_inventario
                 WHERE id = :id AND token_sesion LIKE :propietario
                """)
                .param("id", id)
                .param("propietario", patronPropietario(usuarioId))
                .query((rs, fila) -> new RetencionCiclo(
                        rs.getObject("habitacion_id", UUID.class),
                        rs.getObject("tipo_habitacion_id", UUID.class),
                        rs.getObject("fecha_entrada", LocalDate.class),
                        rs.getObject("fecha_salida", LocalDate.class)))
                .optional()
                .orElseThrow(() -> new RecursoNoEncontradoException("Retención no encontrada"));
    }

    private static String token(UUID usuario, UUID operacion) {
        return PREFIJO_TOKEN + usuario + ":" + operacion;
    }

    private static String patronPropietario(UUID usuario) {
        return PREFIJO_TOKEN + usuario + ":%";
    }

    private static UUID idCanonico(String token) {
        return UUID.nameUUIDFromBytes(token.getBytes(StandardCharsets.UTF_8));
    }

    private static void exigirCrear(UsuarioAutenticado usuario) {
        if (usuario == null || !usuario.permisos().contains("RESERVA_CREAR")) {
            throw new AccesoDenegadoException("Falta el permiso RESERVA_CREAR");
        }
    }

    private record RetencionCiclo(
            UUID habitacionId, UUID tipoHabitacionId, LocalDate entrada, LocalDate salida) {
    }
}

package com.hotel.pms.inventario;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hotel.pms.comun.AccesoDenegadoException;
import com.hotel.pms.comun.RangoInvalidoException;
import com.hotel.pms.comun.RecursoNoEncontradoException;
import com.hotel.pms.seguridad.UsuarioAutenticado;

/** Consultas de solo lectura sobre habitaciones y tarifas. */
@Service
public class InventarioService {

    private static final String SQL_HABITACIONES = """
            SELECT h.id, h.tipo_habitacion_id, h.numero, h.piso,
                   t.codigo AS tipo_codigo, t.nombre AS tipo_nombre,
                   h.estado_limpieza, h.fuera_de_servicio
              FROM habitacion h
              JOIN tipo_habitacion t ON t.id = h.tipo_habitacion_id
             WHERE (CAST(:tipo AS text) IS NULL OR upper(t.codigo) = upper(CAST(:tipo AS text)))
             ORDER BY h.numero
            """;

    private static final String SQL_TARIFAS = """
            SELECT t.id, t.codigo, t.nombre, th.codigo AS tipo_codigo, t.plan,
                   p.codigo AS politica_codigo, p.horas_limite, p.cargo_noches,
                   p.cargo_porcentaje, p.reembolsable, t.estancia_minima,
                    t.estancia_maxima, t.cierre_llegada_dias, t.cierre_salida_dias,
                    t.vigencia_inicio, t.vigencia_fin, t.activa,
                    min(pn.monto) AS monto_por_noche,
                    min(pn.impuesto_porcentaje) AS impuesto_porcentaje
               FROM tarifa t
               JOIN tipo_habitacion th ON th.id = t.tipo_habitacion_id
               JOIN politica_cancelacion p ON p.id = t.politica_cancelacion_id
               LEFT JOIN precio_noche pn ON pn.tarifa_id = t.id
              WHERE (CAST(:desde AS date) IS NULL OR t.vigencia_fin >= CAST(:desde AS date))
                AND (CAST(:hasta AS date) IS NULL OR t.vigencia_inicio <= CAST(:hasta AS date))
              GROUP BY t.id, th.codigo, p.id
              ORDER BY t.codigo
             """;

    private static final String SQL_TARIFA_POR_ID = """
            SELECT t.id, t.codigo, t.nombre, th.codigo AS tipo_codigo, t.plan,
                   p.codigo AS politica_codigo, p.horas_limite, p.cargo_noches,
                   p.cargo_porcentaje, p.reembolsable, t.estancia_minima,
                    t.estancia_maxima, t.cierre_llegada_dias, t.cierre_salida_dias,
                   t.vigencia_inicio, t.vigencia_fin, t.activa,
                   min(pn.monto) AS monto_por_noche,
                   min(pn.impuesto_porcentaje) AS impuesto_porcentaje
              FROM tarifa t
              JOIN tipo_habitacion th ON th.id = t.tipo_habitacion_id
              JOIN politica_cancelacion p ON p.id = t.politica_cancelacion_id
              LEFT JOIN precio_noche pn ON pn.tarifa_id = t.id
             WHERE t.id = :id
             GROUP BY t.id, th.codigo, p.id
            """;

    private final JdbcClient jdbc;

    public InventarioService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<HabitacionDto> habitaciones(String tipo) {
        return jdbc.sql(SQL_HABITACIONES)
                .param("tipo", tipo)
                .query((rs, fila) -> new HabitacionDto(
                        rs.getObject("id", UUID.class),
                        rs.getObject("tipo_habitacion_id", UUID.class),
                        rs.getString("numero"),
                        rs.getInt("piso"),
                        rs.getString("tipo_codigo"),
                        rs.getString("tipo_nombre"),
                        rs.getString("estado_limpieza"),
                        rs.getBoolean("fuera_de_servicio")))
                .list();
    }

    public List<TarifaDto> tarifas(LocalDate desde, LocalDate hasta) {
        if (desde != null && hasta != null && !desde.isBefore(hasta)) {
            throw new RangoInvalidoException("La fecha de inicio debe ser anterior a la de fin");
        }
        return jdbc.sql(SQL_TARIFAS)
                .param("desde", desde)
                .param("hasta", hasta)
                .query(this::mapearTarifa)
                .list();
    }

    public TarifaDto tarifa(UUID id) {
        return buscarTarifa(id);
    }

    @Transactional
    public TarifaDto crear(GuardarTarifaRequest solicitud, UsuarioAutenticado usuario) {
        exigirModificar(usuario);
        validar(solicitud);
        UUID tipoId = tipoId(solicitud.tipoCodigo());
        UUID politicaId = politicaId(solicitud.politicaCodigo());
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO tarifa (
                    id, tipo_habitacion_id, politica_cancelacion_id, codigo,
                    nombre, plan, vigencia_inicio, vigencia_fin,
                    estancia_minima, estancia_maxima, cierre_llegada_dias,
                    cierre_salida_dias, activa
                ) VALUES (
                    :id, :tipo, :politica, :codigo, :nombre, :plan,
                    :inicio, :fin, :minima, :maxima, :cierre, :cierreSalida, true
                )
                """)
                .param("id", id)
                .param("tipo", tipoId)
                .param("politica", politicaId)
                .param("codigo", solicitud.codigo().trim())
                .param("nombre", solicitud.nombre().trim())
                .param("plan", solicitud.plan())
                .param("inicio", solicitud.vigenciaInicio())
                .param("fin", solicitud.vigenciaFin())
                .param("minima", solicitud.estanciaMinima())
                .param("maxima", solicitud.estanciaMaxima())
                .param("cierre", solicitud.cierreLlegadaDias())
                .param("cierreSalida", cierreSalida(solicitud))
                .update();
        reemplazarNoches(id, solicitud);
        auditar(id, usuario.id(), "CREAR", null, resumenSolicitud(solicitud, true));
        return buscarTarifa(id);
    }

    @Transactional
    public TarifaDto modificar(UUID id, GuardarTarifaRequest solicitud,
            UsuarioAutenticado usuario) {
        exigirModificar(usuario);
        validar(solicitud);
        TarifaDto anterior = bloquear(id);
        UUID tipoId = tipoId(solicitud.tipoCodigo());
        UUID politicaId = politicaId(solicitud.politicaCodigo());
        if (mismosDatos(anterior, solicitud)) {
            return anterior;
        }
        /*
         * Las noches se eliminan antes de cambiar la vigencia para no dejar,
         * ni siquiera dentro de la transacción, una fecha fuera del nuevo rango.
         */
        jdbc.sql("DELETE FROM precio_noche WHERE tarifa_id = :id")
                .param("id", id)
                .update();
        jdbc.sql("""
                UPDATE tarifa
                   SET tipo_habitacion_id = :tipo,
                       politica_cancelacion_id = :politica,
                       codigo = :codigo, nombre = :nombre, plan = :plan,
                       vigencia_inicio = :inicio, vigencia_fin = :fin,
                       estancia_minima = :minima, estancia_maxima = :maxima,
                        cierre_llegada_dias = :cierre,
                        cierre_salida_dias = :cierreSalida
                 WHERE id = :id
                """)
                .param("tipo", tipoId)
                .param("politica", politicaId)
                .param("codigo", solicitud.codigo().trim())
                .param("nombre", solicitud.nombre().trim())
                .param("plan", solicitud.plan())
                .param("inicio", solicitud.vigenciaInicio())
                .param("fin", solicitud.vigenciaFin())
                .param("minima", solicitud.estanciaMinima())
                .param("maxima", solicitud.estanciaMaxima())
                .param("cierre", solicitud.cierreLlegadaDias())
                .param("cierreSalida", cierreSalida(solicitud))
                .param("id", id)
                .update();
        reemplazarNoches(id, solicitud);
        auditar(id, usuario.id(), "MODIFICAR", resumen(anterior),
                resumenSolicitud(solicitud, anterior.activa()));
        return buscarTarifa(id);
    }

    @Transactional
    public TarifaDto cambiarEstado(UUID id, CambiarEstadoTarifaRequest solicitud,
            UsuarioAutenticado usuario) {
        exigirModificar(usuario);
        TarifaDto anterior = bloquear(id);
        boolean activa = solicitud.activa();
        if (anterior.activa() == activa) {
            return anterior;
        }
        jdbc.sql("UPDATE tarifa SET activa = :activa WHERE id = :id")
                .param("activa", activa)
                .param("id", id)
                .update();
        auditar(id, usuario.id(), activa ? "ACTIVAR" : "DESACTIVAR",
                Boolean.toString(anterior.activa()), Boolean.toString(activa));
        return buscarTarifa(id);
    }

    private TarifaDto bloquear(UUID id) {
        boolean existe = jdbc.sql("SELECT true FROM tarifa WHERE id = :id FOR UPDATE")
                .param("id", id)
                .query(Boolean.class)
                .optional()
                .orElse(false);
        if (!existe) {
            throw new RecursoNoEncontradoException("Tarifa no encontrada: " + id);
        }
        return buscarTarifa(id);
    }

    private TarifaDto buscarTarifa(UUID id) {
        return jdbc.sql(SQL_TARIFA_POR_ID)
                .param("id", id)
                .query(this::mapearTarifa)
                .optional()
                .orElseThrow(() -> new RecursoNoEncontradoException(
                        "Tarifa no encontrada: " + id));
    }

    private TarifaDto mapearTarifa(java.sql.ResultSet rs, int fila)
            throws java.sql.SQLException {
        return new TarifaDto(
                rs.getObject("id", UUID.class),
                rs.getString("codigo"),
                rs.getString("nombre"),
                rs.getString("tipo_codigo"),
                rs.getString("plan"),
                rs.getString("politica_codigo"),
                rs.getInt("horas_limite"),
                rs.getInt("cargo_noches"),
                rs.getBigDecimal("cargo_porcentaje"),
                rs.getBoolean("reembolsable"),
                rs.getInt("estancia_minima"),
                rs.getInt("estancia_maxima"),
                rs.getInt("cierre_llegada_dias"),
                rs.getObject("vigencia_inicio", LocalDate.class),
                rs.getObject("vigencia_fin", LocalDate.class),
                rs.getBoolean("activa"),
                rs.getBigDecimal("monto_por_noche"),
                rs.getBigDecimal("impuesto_porcentaje"),
                rs.getInt("cierre_salida_dias"));
    }

    private UUID tipoId(String codigo) {
        return jdbc.sql("""
                SELECT id FROM tipo_habitacion WHERE upper(codigo) = upper(:codigo)
                """)
                .param("codigo", codigo.trim())
                .query(UUID.class)
                .optional()
                .orElseThrow(() -> new RecursoNoEncontradoException(
                        "Tipo de habitación no encontrado: " + codigo));
    }

    private UUID politicaId(String codigo) {
        return jdbc.sql("""
                SELECT id FROM politica_cancelacion WHERE upper(codigo) = upper(:codigo)
                """)
                .param("codigo", codigo.trim())
                .query(UUID.class)
                .optional()
                .orElseThrow(() -> new RecursoNoEncontradoException(
                        "Política de cancelación no encontrada: " + codigo));
    }

    private void reemplazarNoches(UUID tarifaId, GuardarTarifaRequest solicitud) {
        jdbc.sql("""
                INSERT INTO precio_noche (
                    id, tarifa_id, fecha, monto, impuesto_porcentaje
                )
                SELECT md5(:tarifa_texto || ':' || fecha::text)::uuid,
                       :tarifa, fecha::date, :monto, :impuesto
                  FROM generate_series(
                      CAST(:inicio AS date), CAST(:fin AS date), interval '1 day'
                  ) AS fecha
                """)
                .param("tarifa_texto", tarifaId.toString())
                .param("tarifa", tarifaId)
                .param("monto", solicitud.montoPorNoche())
                .param("impuesto", solicitud.impuestoPorcentaje())
                .param("inicio", solicitud.vigenciaInicio())
                .param("fin", solicitud.vigenciaFin())
                .update();
    }

    private void auditar(UUID tarifaId, UUID usuarioId, String accion,
            String anterior, String nuevo) {
        jdbc.sql("""
                INSERT INTO bitacora (
                    id, usuario_id, entidad, entidad_id, campo,
                    valor_anterior, valor_nuevo, accion
                ) VALUES (
                    :id, :usuario, 'tarifa', :tarifa, 'tarifa',
                    :anterior, :nuevo, :accion
                )
                """)
                .param("id", UUID.randomUUID())
                .param("usuario", usuarioId)
                .param("tarifa", tarifaId)
                .param("anterior", anterior)
                .param("nuevo", nuevo)
                .param("accion", accion)
                .update();
    }

    private static void validar(GuardarTarifaRequest solicitud) {
        if (solicitud.vigenciaInicio().isAfter(solicitud.vigenciaFin())) {
            throw new RangoInvalidoException(
                    "La vigencia de la tarifa debe tener inicio anterior o igual al fin");
        }
        if (solicitud.estanciaMaxima() != 0
                && solicitud.estanciaMaxima() < solicitud.estanciaMinima()) {
            throw new RangoInvalidoException(
                    "La estancia máxima debe ser cero o mayor o igual a la mínima");
        }
    }

    private static boolean mismosDatos(TarifaDto actual, GuardarTarifaRequest nuevo) {
        return actual.codigo().equals(nuevo.codigo().trim())
                && actual.nombre().equals(nuevo.nombre().trim())
                && actual.tipoCodigo().equalsIgnoreCase(nuevo.tipoCodigo().trim())
                && actual.politicaCodigo().equalsIgnoreCase(nuevo.politicaCodigo().trim())
                && actual.plan().equals(nuevo.plan())
                && actual.vigenciaInicio().equals(nuevo.vigenciaInicio())
                && actual.vigenciaFin().equals(nuevo.vigenciaFin())
                && Objects.equals(actual.estanciaMinima(), nuevo.estanciaMinima())
                && Objects.equals(actual.estanciaMaxima(), nuevo.estanciaMaxima())
                && Objects.equals(actual.cierreLlegadaDias(), nuevo.cierreLlegadaDias())
                && Objects.equals(actual.cierreSalidaDias(), cierreSalida(nuevo))
                && iguales(actual.montoPorNoche(), nuevo.montoPorNoche())
                && iguales(actual.impuestoPorcentaje(), nuevo.impuestoPorcentaje());
    }

    private static boolean iguales(BigDecimal izquierda, BigDecimal derecha) {
        return izquierda != null && derecha != null && izquierda.compareTo(derecha) == 0;
    }

    private static String resumen(TarifaDto tarifa) {
        return tarifa.codigo() + "|" + tarifa.nombre() + "|" + tarifa.tipoCodigo()
                + "|" + tarifa.politicaCodigo() + "|" + tarifa.plan() + "|"
                + tarifa.vigenciaInicio() + "|" + tarifa.vigenciaFin() + "|"
                + tarifa.estanciaMinima() + "|" + tarifa.estanciaMaxima() + "|"
                + tarifa.cierreLlegadaDias() + "|" + tarifa.montoPorNoche() + "|"
                + tarifa.impuestoPorcentaje() + "|" + tarifa.cierreSalidaDias()
                + "|" + tarifa.activa();
    }

    private static String resumenSolicitud(GuardarTarifaRequest tarifa, boolean activa) {
        return tarifa.codigo().trim() + "|" + tarifa.nombre().trim() + "|"
                + tarifa.tipoCodigo().trim() + "|" + tarifa.politicaCodigo().trim()
                + "|" + tarifa.plan() + "|" + tarifa.vigenciaInicio() + "|"
                + tarifa.vigenciaFin() + "|" + tarifa.estanciaMinima() + "|"
                + tarifa.estanciaMaxima() + "|" + tarifa.cierreLlegadaDias() + "|"
                + tarifa.montoPorNoche() + "|" + tarifa.impuestoPorcentaje() + "|"
                + cierreSalida(tarifa) + "|"
                + activa;
    }

    private static int cierreSalida(GuardarTarifaRequest tarifa) {
        return tarifa.cierreSalidaDias() == null ? 0 : tarifa.cierreSalidaDias();
    }

    private static void exigirModificar(UsuarioAutenticado usuario) {
        if (usuario == null || !usuario.permisos().contains("TARIFA_MODIFICAR")) {
            throw new AccesoDenegadoException("Falta el permiso TARIFA_MODIFICAR");
        }
    }
}

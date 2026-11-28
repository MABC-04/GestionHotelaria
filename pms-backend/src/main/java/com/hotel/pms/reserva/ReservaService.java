package com.hotel.pms.reserva;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hotel.pms.comun.AccesoDenegadoException;
import com.hotel.pms.comun.ConflictoReservaException;
import com.hotel.pms.comun.RecursoNoEncontradoException;
import com.hotel.pms.comun.ReglaNegocioException;
import com.hotel.pms.inventario.HabitacionDto;
import com.hotel.pms.inventario.InventarioService;
import com.hotel.pms.seguridad.UsuarioAutenticado;

/**
 * Alta, modificación y cancelación de reservas.
 *
 * <p>PostgreSQL decide la carrera RN-01 mediante la restricción de exclusión;
 * el servicio solo traduce el fallo a 409. Todo el ciclo (reserva, líneas,
 * garantía, aprobación y bitácora) ocurre en una sola transacción.</p>
 */
@Service
public class ReservaService {

    private static final BigDecimal CIEN = new BigDecimal("100");
    private static final BigDecimal TOPE_DESCUENTO = new BigDecimal("10");
    private static final UUID CANAL_DIRECTO = UUID.fromString("00000000-0000-0000-0000-000000000501");

    private static final String SQL_PROPIEDAD = """
            SELECT id, hora_limite_sin_garantia FROM propiedad LIMIT 1
            """;

    private static final String SQL_TARIFA_VIGENTE = """
            SELECT id, politica_cancelacion_id, codigo
              FROM tarifa
             WHERE tipo_habitacion_id = :tipo
               AND activa
               AND vigencia_inicio <= :desde
               AND vigencia_fin >= :fin
             ORDER BY codigo
             LIMIT 1
            """;

    private static final String SQL_PRECIO = """
            SELECT monto, impuesto_porcentaje
              FROM precio_noche
             WHERE tarifa_id = :tarifa AND fecha = :fecha
            """;

    private static final String SQL_POLITICA = """
            SELECT codigo, horas_limite, cargo_noches, cargo_porcentaje
              FROM politica_cancelacion
             WHERE id = :id
            """;

    private static final String SQL_INSERT_RESERVA = """
            INSERT INTO reserva (id, propiedad_id, titular_id, canal_id, politica_cancelacion_id,
                                 codigo_confirmacion, fecha_entrada, fecha_salida, adultos, ninos,
                                 estado, descuento_porcentaje, total, hora_limite_llegada,
                                 modificada_por)
            VALUES (:id, :propiedad, :titular, :canal, :politica, :codigo,
                    :entrada, :salida, :adultos, :ninos, 'PENDIENTE', :descuento, :total,
                    :horaLimite, :usuario)
            ON CONFLICT (codigo_confirmacion) DO NOTHING
            """;

    private static final String SQL_LISTA = """
            SELECT r.id, r.codigo_confirmacion, r.fecha_entrada, r.fecha_salida, r.estado,
                   r.total, h.nombre AS titular, hab.numero AS habitacion
              FROM reserva r
              JOIN huesped h ON h.id = r.titular_id
              LEFT JOIN reserva_habitacion rh ON rh.reserva_id = r.id AND rh.habitacion_id IS NOT NULL
              LEFT JOIN habitacion hab ON hab.id = rh.habitacion_id
             WHERE (CAST(:desde AS date) IS NULL OR r.fecha_salida > CAST(:desde AS date))
               AND (CAST(:hasta AS date) IS NULL OR r.fecha_entrada < CAST(:hasta AS date))
               AND (CAST(:estado AS text) IS NULL OR r.estado = CAST(:estado AS text))
             ORDER BY r.fecha_entrada DESC
            """;

    private static final String SQL_DETALLE = """
            SELECT r.id, r.codigo_confirmacion, r.fecha_entrada, r.fecha_salida, r.estado,
                   r.total, h.nombre AS titular, r.adultos, r.ninos, r.descuento_porcentaje,
                   r.hora_limite_llegada, p.codigo AS politica, r.cargo_cancelacion,
                   r.motivo_cancelacion, g.tipo AS garantia
              FROM reserva r
              JOIN huesped h ON h.id = r.titular_id
              JOIN politica_cancelacion p ON p.id = r.politica_cancelacion_id
              LEFT JOIN garantia g ON g.reserva_id = r.id
             WHERE r.id = :id
            """;

    private static final String SQL_LINEAS = """
            SELECT rh.habitacion_id, hab.numero, t.codigo AS tarifa, rh.fecha_entrada,
                   rh.fecha_salida, rh.noches, rh.precio_total
              FROM reserva_habitacion rh
              JOIN habitacion hab ON hab.id = rh.habitacion_id
              JOIN tarifa t ON t.id = rh.tarifa_id
             WHERE rh.reserva_id = :id
            """;

    private final JdbcClient jdbc;
    private final InventarioService inventario;

    public ReservaService(JdbcClient jdbc, InventarioService inventario) {
        this.jdbc = jdbc;
        this.inventario = inventario;
    }

    @Transactional
    public UUID crear(CrearReservaRequest solicitud, UsuarioAutenticado usuario) {
        exigir("RESERVA_CREAR", usuario);
        HabitacionDto habitacion = habitacion(solicitud.habitacionId());
        Cotizacion cotizacion = cotizar(
                habitacion, solicitud.fechaEntrada(), solicitud.fechaSalida());

        BigDecimal descuento = solicitud.descuentoPorcentaje() == null
                ? BigDecimal.ZERO : solicitud.descuentoPorcentaje();
        if (descuento.compareTo(TOPE_DESCUENTO) > 0) {
            validarAprobacion(solicitud, descuento, usuario);
        }

        BigDecimal total = cotizacion.total()
                .multiply(BigDecimal.ONE.subtract(descuento.divide(CIEN, 4, RoundingMode.HALF_UP)))
                .setScale(2, RoundingMode.HALF_UP);
        TarifaInfo tarifa = cotizacion.tarifa();
        PropiedadInfo propiedad = propiedad();
        UUID id = UUID.randomUUID();
        String codigo = insertarReserva(
                id, solicitud, usuario, tarifa, propiedad, descuento, total);
        insertarLinea(id, habitacion, tarifa, solicitud, cotizacion.total());
        insertarGarantia(id, solicitud.tipoGarantia(), propiedad);
        if (descuento.compareTo(TOPE_DESCUENTO) > 0) {
            insertarAprobacion(id, solicitud.aprobacion(), descuento);
        }
        bitacora(id, usuario.id(), "CREAR", null, codigo, "codigo_confirmacion");
        return id;
    }

    @Transactional
    public ReservaDetalleDto modificar(UUID id, ModificarReservaRequest solicitud, UsuarioAutenticado usuario) {
        exigir("RESERVA_MODIFICAR", usuario);
        ReservaRow actual = reserva(id);
        if (!List.of("PENDIENTE", "CONFIRMADA").contains(actual.estado())) {
            throw new ReglaNegocioException("Solo se pueden modificar reservas pendientes o confirmadas");
        }
        HabitacionDto habitacion = habitacion(solicitud.habitacionId());
        Cotizacion cotizacion = cotizar(
                habitacion, solicitud.fechaEntrada(), solicitud.fechaSalida());
        TarifaInfo tarifa = cotizacion.tarifa();
        BigDecimal total = cotizacion.total()
                .multiply(BigDecimal.ONE.subtract(
                        actual.descuento().divide(CIEN, 4, RoundingMode.HALF_UP)))
                .setScale(2, RoundingMode.HALF_UP);

        jdbc.sql("""
                UPDATE reserva
                   SET fecha_entrada = :entrada, fecha_salida = :salida, total = :total,
                       modificada_en = now(), modificada_por = :usuario
                 WHERE id = :id
                """)
                .param("entrada", solicitud.fechaEntrada())
                .param("salida", solicitud.fechaSalida())
                .param("total", total)
                .param("usuario", usuario.id())
                .param("id", id)
                .update();

        jdbc.sql("""
                UPDATE reserva_habitacion
                   SET habitacion_id = :habitacion, tipo_habitacion_id = :tipo, tarifa_id = :tarifa,
                       fecha_entrada = :entrada, fecha_salida = :salida, precio_total = :precio
                 WHERE reserva_id = :id
                """)
                .param("habitacion", habitacion.id())
                .param("tipo", habitacion.tipoId())
                .param("tarifa", tarifa.id())
                .param("entrada", solicitud.fechaEntrada())
                .param("salida", solicitud.fechaSalida())
                .param("precio", cotizacion.total())
                .param("id", id)
                .update();

        bitacora(id, usuario.id(), "MODIFICAR", actual.total().toString(), total.toString(), "total");
        return obtener(id);
    }

    @Transactional
    public CancelacionRespuestaDto cancelar(UUID id, CancelarReservaRequest solicitud, UsuarioAutenticado usuario) {
        exigir("RESERVA_CANCELAR", usuario);
        ReservaRow reserva = reserva(id);
        if ("CANCELADA".equals(reserva.estado())) {
            throw new ReglaNegocioException("La reserva ya está cancelada");
        }
        PoliticaInfo politica = politica(reserva.politicaId());
        long noches = java.time.temporal.ChronoUnit.DAYS.between(reserva.entrada(), reserva.salida());
        long horasAntelacion = Duration.between(
                OffsetDateTime.now(), reserva.entrada().atTime(LocalTime.NOON)
                        .atZone(ZoneId.of("America/Guayaquil")).toOffsetDateTime()).toHours();
        BigDecimal cargo = BigDecimal.ZERO;
        if (horasAntelacion < politica.horasLimite()) {
            if (politica.cargoPorcentaje().compareTo(BigDecimal.ZERO) > 0) {
                cargo = reserva.total().multiply(politica.cargoPorcentaje())
                        .divide(CIEN, 2, RoundingMode.HALF_UP);
            } else if (politica.cargoNoches() > 0 && noches > 0) {
                cargo = reserva.total().divide(BigDecimal.valueOf(noches), 2, RoundingMode.HALF_UP)
                        .multiply(BigDecimal.valueOf(Math.min(politica.cargoNoches(), noches)))
                        .setScale(2, RoundingMode.HALF_UP);
            }
        }

        jdbc.sql("""
                UPDATE reserva
                   SET estado = 'CANCELADA', fecha_cancelacion = now(), motivo_cancelacion = :motivo,
                       cargo_cancelacion = :cargo, modificada_en = now(), modificada_por = :usuario
                 WHERE id = :id
                """)
                .param("motivo", solicitud.motivo())
                .param("cargo", cargo)
                .param("usuario", usuario.id())
                .param("id", id)
                .update();

        bitacora(id, usuario.id(), "CANCELAR", reserva.estado(), "CANCELADA", "estado");
        return new CancelacionRespuestaDto(id, "CANCELADA", cargo);
    }

    public List<ReservaResumenDto> listar(LocalDate desde, LocalDate hasta, String estado) {
        return jdbc.sql(SQL_LISTA)
                .param("desde", desde)
                .param("hasta", hasta)
                .param("estado", estado)
                .query((rs, fila) -> new ReservaResumenDto(
                        rs.getObject("id", UUID.class),
                        rs.getString("codigo_confirmacion"),
                        rs.getObject("fecha_entrada", LocalDate.class),
                        rs.getObject("fecha_salida", LocalDate.class),
                        rs.getString("estado"),
                        rs.getString("titular"),
                        rs.getString("habitacion"),
                        rs.getBigDecimal("total")))
                .list();
    }

    public ReservaDetalleDto obtener(UUID id) {
        ReservaRow reserva = reserva(id);
        List<LineaReservaDto> lineas = jdbc.sql(SQL_LINEAS)
                .param("id", id)
                .query((rs, fila) -> new LineaReservaDto(
                        rs.getObject("habitacion_id", UUID.class),
                        rs.getString("numero"),
                        rs.getString("tarifa"),
                        rs.getObject("fecha_entrada", LocalDate.class),
                        rs.getObject("fecha_salida", LocalDate.class),
                        rs.getInt("noches"),
                        rs.getBigDecimal("precio_total")))
                .list();
        return jdbc.sql(SQL_DETALLE)
                .param("id", id)
                .query((rs, fila) -> new ReservaDetalleDto(
                        rs.getObject("id", UUID.class),
                        rs.getString("codigo_confirmacion"),
                        rs.getObject("fecha_entrada", LocalDate.class),
                        rs.getObject("fecha_salida", LocalDate.class),
                        rs.getString("estado"),
                        rs.getString("titular"),
                        rs.getInt("adultos"),
                        rs.getInt("ninos"),
                        rs.getBigDecimal("descuento_porcentaje"),
                        rs.getBigDecimal("total"),
                        rs.getString("garantia"),
                        rs.getObject("hora_limite_llegada", LocalTime.class),
                        rs.getString("politica"),
                        rs.getBigDecimal("cargo_cancelacion"),
                        rs.getString("motivo_cancelacion"),
                        lineas))
                .optional()
                .orElseThrow(() -> new RecursoNoEncontradoException("Reserva no encontrada: " + id));
    }

    // ---------------------------------------------------------------- ayudas

    private void exigir(String permiso, UsuarioAutenticado usuario) {
        if (!usuario.permisos().contains(permiso)) {
            throw new AccesoDenegadoException("Falta el permiso " + permiso);
        }
    }

    private HabitacionDto habitacion(UUID id) {
        return inventario.habitaciones(null).stream()
                .filter(h -> h.id().equals(id))
                .findFirst()
                .orElseThrow(() -> new ReglaNegocioException("Habitación desconocida: " + id));
    }

    /**
     * Cotiza directamente desde `precio_noche`, sin mirar disponibilidad: la
     * única autoridad sobre el solapamiento es la restricción de PostgreSQL.
     */
    private Cotizacion cotizar(HabitacionDto habitacion, LocalDate desde, LocalDate hasta) {
        if (desde == null || hasta == null || !desde.isBefore(hasta)) {
            throw new ReglaNegocioException("La fecha de entrada debe ser anterior a la de salida");
        }
        LocalDate fin = hasta.minusDays(1);
        TarifaInfo elegida = jdbc.sql(SQL_TARIFA_VIGENTE)
                .param("tipo", habitacion.tipoId())
                .param("desde", desde)
                .param("fin", fin)
                .query((rs, fila) -> new TarifaInfo(
                        rs.getObject("id", UUID.class),
                        rs.getObject("politica_cancelacion_id", UUID.class),
                        rs.getString("codigo")))
                .optional()
                .orElseThrow(() -> new ReglaNegocioException(
                        "No hay tarifa vigente para la habitación solicitada"));

        BigDecimal total = BigDecimal.ZERO;
        for (LocalDate noche = desde; noche.isBefore(hasta); noche = noche.plusDays(1)) {
            LocalDate fechaNoche = noche;
            var precio = jdbc.sql(SQL_PRECIO)
                    .param("tarifa", elegida.id())
                    .param("fecha", noche)
                    .query((rs, fila) -> new Precio(
                            rs.getBigDecimal("monto"), rs.getBigDecimal("impuesto_porcentaje")))
                    .optional()
                    .orElseThrow(() -> new ReglaNegocioException(
                            "Falta precio_noche para " + fechaNoche + " (RN-04)"));
            total = total.add(precio.monto())
                    .add(precio.monto().multiply(precio.porcentaje())
                            .divide(CIEN, 2, RoundingMode.HALF_UP));
        }
        return new Cotizacion(total.setScale(2, RoundingMode.HALF_UP), elegida);
    }

    private void validarAprobacion(CrearReservaRequest solicitud, BigDecimal descuento, UsuarioAutenticado usuario) {
        exigir("DESCUENTO_APROBAR", usuario);
        CrearReservaRequest.AprobacionDescuento aprobacion = solicitud.aprobacion();
        if (aprobacion == null || !usuario.id().equals(aprobacion.aprobadoPor())) {
            throw new ReglaNegocioException("El descuento superior al 10 % exige aprobación del usuario autenticado");
        }
        if (aprobacion.porcentajeAprobado() == null
                || aprobacion.porcentajeAprobado().compareTo(descuento) < 0) {
            throw new ReglaNegocioException("El porcentaje aprobado debe cubrir el descuento solicitado");
        }
    }

    private String insertarReserva(UUID id, CrearReservaRequest solicitud, UsuarioAutenticado usuario,
            TarifaInfo tarifa, PropiedadInfo propiedad, BigDecimal descuento, BigDecimal total) {
        for (int intento = 0; intento < 10; intento++) {
            String codigo = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
            LocalTime horaLimite = "SIN_GARANTIA".equals(solicitud.tipoGarantia())
                    ? propiedad.horaLimite() : null;
            int filas = jdbc.sql(SQL_INSERT_RESERVA)
                    .param("id", id)
                    .param("propiedad", propiedad.id())
                    .param("titular", solicitud.titularId())
                    .param("canal", solicitud.canalId() == null ? CANAL_DIRECTO : solicitud.canalId())
                    .param("politica", tarifa.politicaId())
                    .param("codigo", codigo)
                    .param("entrada", solicitud.fechaEntrada())
                    .param("salida", solicitud.fechaSalida())
                    .param("adultos", solicitud.adultos())
                    .param("ninos", solicitud.ninos())
                    .param("descuento", descuento)
                    .param("total", total)
                    .param("horaLimite", horaLimite)
                    .param("usuario", usuario.id())
                    .update();
            if (filas == 1) {
                return codigo;
            }
        }
        throw new ReglaNegocioException("No se pudo generar un código de confirmación único");
    }

    private void insertarLinea(UUID reserva, HabitacionDto habitacion, TarifaInfo tarifa,
            CrearReservaRequest solicitud, BigDecimal precio) {
        jdbc.sql("""
                INSERT INTO reserva_habitacion (id, reserva_id, habitacion_id, tipo_habitacion_id,
                                                tarifa_id, fecha_entrada, fecha_salida, precio_total)
                VALUES (:id, :reserva, :habitacion, :tipo, :tarifa, :entrada, :salida, :precio)
                """)
                .param("id", UUID.randomUUID())
                .param("reserva", reserva)
                .param("habitacion", habitacion.id())
                .param("tipo", habitacion.tipoId())
                .param("tarifa", tarifa.id())
                .param("entrada", solicitud.fechaEntrada())
                .param("salida", solicitud.fechaSalida())
                .param("precio", precio)
                .update();
    }

    private void insertarGarantia(UUID reserva, String tipo, PropiedadInfo propiedad) {
        boolean sinGarantia = "SIN_GARANTIA".equals(tipo);
        jdbc.sql("""
                INSERT INTO garantia (id, reserva_id, tipo, monto, autorizada_en, hora_limite_liberacion)
                VALUES (:id, :reserva, :tipo, 0, :autorizada, :liberacion)
                """)
                .param("id", UUID.randomUUID())
                .param("reserva", reserva)
                .param("tipo", tipo)
                .param("autorizada", sinGarantia ? null : OffsetDateTime.now())
                .param("liberacion", sinGarantia ? OffsetDateTime.now().plusHours(1) : null)
                .update();
    }

    private void insertarAprobacion(UUID reserva, CrearReservaRequest.AprobacionDescuento aprobacion,
            BigDecimal descuento) {
        jdbc.sql("""
                INSERT INTO aprobacion_descuento (id, reserva_id, aprobado_por, porcentaje_aprobado, justificacion)
                VALUES (:id, :reserva, :aprobado, :porcentaje, :justificacion)
                """)
                .param("id", UUID.randomUUID())
                .param("reserva", reserva)
                .param("aprobado", aprobacion.aprobadoPor())
                .param("porcentaje", aprobacion.porcentajeAprobado())
                .param("justificacion", aprobacion.justificacion())
                .update();
    }

    private void bitacora(UUID reserva, UUID usuario, String accion,
            String anterior, String nuevo, String campo) {
        jdbc.sql("""
                INSERT INTO bitacora (id, usuario_id, entidad, entidad_id, campo, valor_anterior, valor_nuevo, accion)
                VALUES (:id, :usuario, 'reserva', :entidad, :campo, :anterior, :nuevo, :accion)
                """)
                .param("id", UUID.randomUUID())
                .param("usuario", usuario)
                .param("entidad", reserva)
                .param("campo", campo)
                .param("anterior", anterior)
                .param("nuevo", nuevo)
                .param("accion", accion)
                .update();
    }

    private PropiedadInfo propiedad() {
        return jdbc.sql(SQL_PROPIEDAD)
                .query((rs, fila) -> new PropiedadInfo(
                        rs.getObject("id", UUID.class),
                        rs.getObject("hora_limite_sin_garantia", LocalTime.class)))
                .single();
    }

    private PoliticaInfo politica(UUID id) {
        return jdbc.sql(SQL_POLITICA)
                .param("id", id)
                .query((rs, fila) -> new PoliticaInfo(
                        rs.getString("codigo"),
                        rs.getInt("horas_limite"),
                        rs.getInt("cargo_noches"),
                        rs.getBigDecimal("cargo_porcentaje")))
                .single();
    }

    private ReservaRow reserva(UUID id) {
        return jdbc.sql("""
                SELECT id, estado, fecha_entrada, fecha_salida, total, descuento_porcentaje,
                       politica_cancelacion_id
                  FROM reserva WHERE id = :id
                """)
                .param("id", id)
                .query((rs, fila) -> new ReservaRow(
                        rs.getObject("id", UUID.class),
                        rs.getString("estado"),
                        rs.getObject("fecha_entrada", LocalDate.class),
                        rs.getObject("fecha_salida", LocalDate.class),
                        rs.getBigDecimal("total"),
                        rs.getBigDecimal("descuento_porcentaje"),
                        rs.getObject("politica_cancelacion_id", UUID.class)))
                .optional()
                .orElseThrow(() -> new RecursoNoEncontradoException("Reserva no encontrada: " + id));
    }

    private record Cotizacion(BigDecimal total, TarifaInfo tarifa) {
    }

    private record Precio(BigDecimal monto, BigDecimal porcentaje) {
    }

    private record PropiedadInfo(UUID id, LocalTime horaLimite) {
    }

    private record TarifaInfo(UUID id, UUID politicaId, String codigo) {
    }

    private record PoliticaInfo(String codigo, int horasLimite, int cargoNoches, BigDecimal cargoPorcentaje) {
    }

    private record ReservaRow(UUID id, String estado, LocalDate entrada, LocalDate salida,
            BigDecimal total, BigDecimal descuento, UUID politicaId) {
    }
}

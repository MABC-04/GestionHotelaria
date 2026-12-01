package com.hotel.pms.publico;

import static com.hotel.pms.publico.ContratoPublicoDto.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hotel.pms.comun.ConflictoOperacionException;
import com.hotel.pms.comun.ReglaNegocioException;
import com.hotel.pms.comun.ResultadoIdempotenteNoRevelableException;
import com.hotel.pms.publico.CredencialesPublicasService.Credencial;
import com.hotel.pms.publico.CredencialesPublicasService.CredencialEmitida;

@Service
public class ReservaPublicaService {
    private static final UUID SISTEMA =
            UUID.fromString("00000000-0000-0000-0000-000000000803");
    private static final BigDecimal CIEN = new BigDecimal("100");

    private final JdbcClient jdbc;
    private final CredencialesPublicasService credenciales;

    public ReservaPublicaService(JdbcClient jdbc, CredencialesPublicasService credenciales) {
        this.jdbc = jdbc;
        this.credenciales = credenciales;
    }

    public Disponibilidad disponibilidad(SolicitudBusqueda solicitud) {
        validarRango(solicitud.fechaEntrada(), solicitud.fechaSalida());
        int noches = Math.toIntExact(ChronoUnit.DAYS.between(
                solicitud.fechaEntrada(), solicitud.fechaSalida()));
        List<Opcion> opciones = jdbc.sql("""
                SELECT th.codigo AS tipo_codigo, th.nombre AS tipo_nombre,
                       t.codigo AS tarifa_codigo, pc.codigo AS politica_codigo,
                       t.estancia_minima, t.estancia_maxima,
                       t.cierre_llegada_dias, t.cierre_salida_dias,
                       p.moneda,
                       count(DISTINCT h.id) AS disponibles,
                       sum(pn.monto) / count(DISTINCT h.id) AS subtotal,
                       sum(round(pn.monto * pn.impuesto_porcentaje / 100, 2))
                           / count(DISTINCT h.id) AS impuestos
                  FROM propiedad p
                  JOIN tipo_habitacion th ON th.propiedad_id = p.id AND th.activo
                  JOIN tarifa t ON t.tipo_habitacion_id = th.id AND t.activa
                  JOIN politica_cancelacion pc ON pc.id = t.politica_cancelacion_id
                  JOIN habitacion h ON h.tipo_habitacion_id = th.id
                                    AND NOT h.fuera_de_servicio
                  JOIN precio_noche pn ON pn.tarifa_id = t.id
                                      AND pn.fecha >= :entrada
                                      AND pn.fecha < :salida
                 WHERE (CAST(:tipo AS text) IS NULL
                        OR upper(th.codigo) = upper(CAST(:tipo AS text)))
                   AND th.capacidad_adultos >= :adultos
                   AND th.capacidad_ninos >= :ninos
                   AND t.vigencia_inicio <= :entrada
                   AND t.vigencia_fin >= (:salida - 1)
                   AND (:salida - :entrada) >= t.estancia_minima
                   AND (t.estancia_maxima = 0
                        OR (:salida - :entrada) <= t.estancia_maxima)
                   AND (:entrada - p.fecha_operativa) >= t.cierre_llegada_dias
                   AND (:salida - p.fecha_operativa) >= t.cierre_salida_dias
                   AND NOT EXISTS (
                       SELECT 1 FROM reserva_habitacion rh
                        WHERE rh.habitacion_id = h.id AND rh.estado_activo
                          AND daterange(rh.fecha_entrada, rh.fecha_salida, '[)')
                              && daterange(:entrada, :salida, '[)')
                   )
                   AND NOT EXISTS (
                       SELECT 1 FROM retencion_inventario ri
                        WHERE ri.habitacion_id = h.id AND ri.estado = 'ACTIVA'
                          AND ri.expira_en > CURRENT_TIMESTAMP
                          AND daterange(ri.fecha_entrada, ri.fecha_salida, '[)')
                              && daterange(:entrada, :salida, '[)')
                   )
                 GROUP BY th.id, t.id, pc.id, p.moneda
                HAVING count(DISTINCT pn.fecha) = :noches
                 ORDER BY th.codigo, t.codigo
                """)
                .param("entrada", solicitud.fechaEntrada())
                .param("salida", solicitud.fechaSalida())
                .param("tipo", normalizar(solicitud.tipoCodigo()))
                .param("adultos", solicitud.adultos())
                .param("ninos", solicitud.ninos())
                .param("noches", noches)
                .query((rs, fila) -> {
                    BigDecimal subtotal = rs.getBigDecimal("subtotal").setScale(2, RoundingMode.HALF_UP);
                    BigDecimal impuestos = rs.getBigDecimal("impuestos").setScale(2, RoundingMode.HALF_UP);
                    return new Opcion(rs.getString("tipo_codigo"), rs.getString("tipo_nombre"),
                            rs.getString("tarifa_codigo"), rs.getString("politica_codigo"),
                            rs.getInt("estancia_minima"), rs.getInt("estancia_maxima"),
                            rs.getInt("cierre_llegada_dias"), rs.getInt("cierre_salida_dias"),
                            rs.getInt("disponibles"), subtotal, impuestos,
                            subtotal.add(impuestos), rs.getString("moneda"));
                }).list();
        return new Disponibilidad(solicitud.fechaEntrada(), solicitud.fechaSalida(), noches, opciones);
    }

    /**
     * V10 exige que SESION_RESERVA nazca ligada a una retención. Por ello la
     * sesión asigna y retiene atómicamente; POST /retenciones es la confirmación
     * idempotente del recurso actual y nunca recibe un UUID físico.
     */
    @Transactional
    public SesionCreada crearSesion(SolicitudBusqueda solicitud) {
        Disponibilidad disponible = disponibilidad(solicitud);
        if (disponible.opciones().isEmpty()) {
            throw new ConflictoOperacionException("No hay disponibilidad para la solicitud");
        }
        Opcion opcion = disponible.opciones().get(0);
        Asignacion asignacion = jdbc.sql("""
                SELECT h.id AS habitacion_id, th.id AS tipo_id, p.id AS propiedad_id
                  FROM habitacion h
                  JOIN tipo_habitacion th ON th.id = h.tipo_habitacion_id
                  JOIN propiedad p ON p.id = th.propiedad_id
                 WHERE th.codigo = :tipo AND NOT h.fuera_de_servicio
                   AND NOT EXISTS (
                       SELECT 1 FROM reserva_habitacion rh
                        WHERE rh.habitacion_id = h.id AND rh.estado_activo
                          AND daterange(rh.fecha_entrada, rh.fecha_salida, '[)')
                              && daterange(:entrada, :salida, '[)')
                   )
                   AND NOT EXISTS (
                       SELECT 1 FROM retencion_inventario ri
                        WHERE ri.habitacion_id = h.id AND ri.estado = 'ACTIVA'
                          AND ri.expira_en > CURRENT_TIMESTAMP
                          AND daterange(ri.fecha_entrada, ri.fecha_salida, '[)')
                              && daterange(:entrada, :salida, '[)')
                   )
                 ORDER BY h.id
                 LIMIT 1
                 FOR UPDATE OF h SKIP LOCKED
                """)
                .param("tipo", opcion.tipoCodigo())
                .param("entrada", solicitud.fechaEntrada())
                .param("salida", solicitud.fechaSalida())
                .query((rs, fila) -> new Asignacion(
                        rs.getObject("habitacion_id", UUID.class),
                        rs.getObject("tipo_id", UUID.class),
                        rs.getObject("propiedad_id", UUID.class)))
                .optional().orElseThrow(() ->
                        new ConflictoOperacionException("La disponibilidad cambió; vuelva a cotizar"));
        UUID retencion = UUID.randomUUID();
        String identidadInterna = "publico:v1:" + UUID.randomUUID();
        jdbc.sql("""
                SELECT id FROM crear_retencion(
                    :id, :habitacion, :tipo, NULL, :entrada, :salida, :identidad)
                """)
                .param("id", retencion).param("habitacion", asignacion.habitacionId())
                .param("tipo", asignacion.tipoId()).param("entrada", solicitud.fechaEntrada())
                .param("salida", solicitud.fechaSalida()).param("identidad", identidadInterna)
                .query(UUID.class).single();
        OffsetDateTime expira = jdbc.sql(
                "SELECT expira_en FROM retencion_inventario WHERE id = :id")
                .param("id", retencion).query(OffsetDateTime.class).single();
        CredencialEmitida emitida = credenciales.emitir(asignacion.propiedadId(), null,
                retencion, "SESION_RESERVA",
                List.of("RESERVA:CREAR", "RETENCION:LEER", "RETENCION:LIBERAR"), expira);
        return new SesionCreada(emitida.token(), "Publico", retencion(emitida.id()));
    }

    @Transactional
    public RetencionActual retencionActual(String autorizacion, String alcance) {
        Credencial credencial = credenciales.validar(
                autorizacion, "SESION_RESERVA", alcance);
        return retencion(credencial.id());
    }

    @Transactional
    public RetencionActual liberar(String autorizacion) {
        Credencial credencial = credenciales.validar(
                autorizacion, "SESION_RESERVA", "RETENCION:LIBERAR");
        jdbc.sql("SELECT id FROM liberar_retencion(:id, NULL)")
                .param("id", credencial.retencionId()).query(UUID.class).single();
        return retencion(credencial.id());
    }

    @Transactional
    public ReservaCreada crearReserva(
            String autorizacion, String idempotencia, CrearReserva solicitud) {
        exigirIdempotencia(idempotencia);
        if (!Boolean.TRUE.equals(solicitud.aceptaTratamientoDatos())) {
            throw new ReglaNegocioException(
                    "El consentimiento de tratamiento de datos es obligatorio");
        }
        boolean aceptaComunicaciones = Boolean.TRUE.equals(solicitud.aceptaComunicaciones());
        Credencial credencial = credenciales.validar(
                autorizacion, "SESION_RESERVA", "RESERVA:CREAR");
        UUID reservaId = UUID.nameUUIDFromBytes(
                (credencial.id() + ":reserva:" + idempotencia).getBytes(StandardCharsets.UTF_8));
        validarReintento(reservaId, credencial.retencionId(), solicitud);
        RetencionReserva retencion = jdbc.sql("""
                SELECT ri.id, ri.habitacion_id, ri.tipo_habitacion_id,
                       ri.fecha_entrada, ri.fecha_salida,
                       estado_efectivo_retencion(ri.id) AS estado,
                       th.capacidad_adultos, th.capacidad_ninos
                  FROM retencion_inventario ri
                  JOIN tipo_habitacion th ON th.id = ri.tipo_habitacion_id
                 WHERE ri.id = :id FOR UPDATE OF ri
                """).param("id", credencial.retencionId())
                .query((rs, fila) -> new RetencionReserva(
                        rs.getObject("id", UUID.class),
                        rs.getObject("habitacion_id", UUID.class),
                        rs.getObject("tipo_habitacion_id", UUID.class),
                        rs.getObject("fecha_entrada", LocalDate.class),
                        rs.getObject("fecha_salida", LocalDate.class),
                        rs.getString("estado"), rs.getInt("capacidad_adultos"),
                        rs.getInt("capacidad_ninos"))).single();
        validarReintento(reservaId, credencial.retencionId(), solicitud);
        if (!"ACTIVA".equals(retencion.estado())) {
            throw new ConflictoOperacionException("La retención venció o ya no está activa");
        }
        if (solicitud.adultos() > retencion.capacidadAdultos()
                || solicitud.ninos() > retencion.capacidadNinos()) {
            throw new ReglaNegocioException("La ocupación supera la capacidad del tipo");
        }
        Cotizacion cotizacion = cotizar(retencion);
        UUID huesped = UUID.randomUUID();
        jdbc.sql("""
                    INSERT INTO huesped(
                        id, nombre, correo, telefono, consentimiento_datos,
                        fecha_consentimiento, acepta_comunicaciones)
                    VALUES (:id, :nombre, lower(:correo), :telefono, TRUE,
                            CURRENT_DATE, :comunicaciones)
                    """).param("id", huesped).param("nombre", solicitud.nombre().trim())
                    .param("correo", solicitud.correo().trim())
                    .param("telefono", normalizar(solicitud.telefono()))
                    .param("comunicaciones", aceptaComunicaciones).update();
            UUID canal = jdbc.sql("""
                    SELECT id FROM canal ORDER BY (tipo = 'WEB') DESC, id LIMIT 1
                    """).query(UUID.class).single();
            String codigo = codigoUnico();
            jdbc.sql("""
                    INSERT INTO reserva(
                        id, propiedad_id, titular_id, canal_id, politica_cancelacion_id,
                        codigo_confirmacion, fecha_entrada, fecha_salida, adultos, ninos,
                        estado, total, modificada_por)
                    VALUES (:id, :propiedad, :titular, :canal, :politica, :codigo,
                            :entrada, :salida, :adultos, :ninos, 'PENDIENTE', :total, :sistema)
                    """).param("id", reservaId).param("propiedad", credencial.propiedadId())
                    .param("titular", huesped).param("canal", canal)
                    .param("politica", cotizacion.politicaId()).param("codigo", codigo)
                    .param("entrada", retencion.entrada()).param("salida", retencion.salida())
                    .param("adultos", solicitud.adultos()).param("ninos", solicitud.ninos())
                    .param("total", cotizacion.total()).param("sistema", SISTEMA).update();
        jdbc.sql("""
                    INSERT INTO garantia(
                        id, reserva_id, tipo, monto, autorizada_en)
                    VALUES (:id, :reserva, 'TARJETA', :monto, CURRENT_TIMESTAMP)
                    """).param("id", UUID.randomUUID()).param("reserva", reservaId)
                    .param("monto", cotizacion.total()).update();
        jdbc.sql("SELECT id FROM vincular_retencion(:retencion, :reserva)")
                .param("retencion", retencion.id()).param("reserva", reservaId)
                .query(UUID.class).single();
        jdbc.sql("""
                    INSERT INTO reserva_habitacion(
                        id, reserva_id, habitacion_id, tipo_habitacion_id, tarifa_id,
                        fecha_entrada, fecha_salida, precio_total)
                    VALUES (:id, :reserva, :habitacion, :tipo, :tarifa,
                            :entrada, :salida, :total)
                    """).param("id", UUID.randomUUID()).param("reserva", reservaId)
                    .param("habitacion", retencion.habitacionId()).param("tipo", retencion.tipoId())
                    .param("tarifa", cotizacion.tarifaId()).param("entrada", retencion.entrada())
                    .param("salida", retencion.salida()).param("total", cotizacion.total()).update();
        jdbc.sql("""
                    INSERT INTO bitacora(
                        id, usuario_id, entidad, entidad_id, campo,
                        valor_anterior, valor_nuevo, accion)
                    VALUES (:id, :sistema, 'reserva', :reserva, 'estado',
                            NULL, 'PENDIENTE', 'CREAR_WEB')
                    """).param("id", UUID.nameUUIDFromBytes(
                            ("bitacora:crear-web:" + reservaId)
                                    .getBytes(StandardCharsets.UTF_8)))
                .param("sistema", SISTEMA).param("reserva", reservaId).update();
        OffsetDateTime expira = jdbc.sql(
                "SELECT expira_en FROM retencion_inventario WHERE id = :id")
                .param("id", retencion.id()).query(OffsetDateTime.class).single();
        CredencialEmitida pago = credenciales.emitir(credencial.propiedadId(), reservaId,
                null, "PAGO_RESERVA", List.of("PAGO:CREAR", "PAGO:LEER"), expira);
        String zonaHoraria = jdbc.sql(
                "SELECT zona_horaria FROM propiedad WHERE id = :id")
                .param("id", credencial.propiedadId()).query(String.class).single();
        CredencialEmitida consulta = credenciales.emitir(credencial.propiedadId(), reservaId,
                null, "CONSULTA_RESERVA", List.of("RESERVA:LEER"),
                retencion.salida().plusDays(2).atStartOfDay()
                        .atZone(java.time.ZoneId.of(zonaHoraria)).toOffsetDateTime());
        credenciales.registrarUso(credencial.id());
        return new ReservaCreada("PENDIENTE", cotizacion.total(), cotizacion.moneda(),
                pago.token(), consulta.token());
    }

    @Transactional
    public EstadoReserva estadoReserva(String autorizacion) {
        Credencial credencial = credenciales.validar(
                autorizacion, "CONSULTA_RESERVA", "RESERVA:LEER");
        return jdbc.sql("""
                SELECT r.estado,
                       CASE WHEN r.estado = 'CONFIRMADA' THEN r.codigo_confirmacion END AS codigo,
                       CASE WHEN EXISTS (
                           SELECT 1 FROM notificacion_smtp_outbox n
                            WHERE n.reserva_id = r.id AND n.estado = 'ENVIADA')
                         THEN 'ENVIADA' ELSE 'PENDIENTE' END AS comunicacion
                  FROM reserva r WHERE r.id = :id
                """).param("id", credencial.reservaId())
                .query((rs, fila) -> new EstadoReserva(rs.getString("estado"),
                        rs.getString("codigo"), rs.getString("comunicacion"))).single();
    }

    private RetencionActual retencion(UUID credencialId) {
        return jdbc.sql("""
                SELECT estado_efectivo_retencion(ri.id) AS estado,
                       greatest(0, extract(epoch FROM
                           (ri.expira_en - CURRENT_TIMESTAMP))::bigint) AS segundos,
                       ri.fecha_entrada, ri.fecha_salida, th.codigo
                  FROM credencial_publica c
                  JOIN retencion_inventario ri ON ri.id = c.retencion_id
                  JOIN tipo_habitacion th ON th.id = ri.tipo_habitacion_id
                 WHERE c.id = :id
                """).param("id", credencialId)
                .query((rs, fila) -> new RetencionActual(rs.getString("estado"),
                        rs.getLong("segundos"), rs.getObject("fecha_entrada", LocalDate.class),
                        rs.getObject("fecha_salida", LocalDate.class), rs.getString("codigo")))
                .single();
    }

    private Cotizacion cotizar(RetencionReserva retencion) {
        int noches = Math.toIntExact(ChronoUnit.DAYS.between(retencion.entrada(), retencion.salida()));
        return jdbc.sql("""
                SELECT t.id, t.politica_cancelacion_id, p.moneda,
                       sum(pn.monto + round(pn.monto * pn.impuesto_porcentaje / 100, 2)) AS total
                  FROM tarifa t
                  JOIN tipo_habitacion th ON th.id = t.tipo_habitacion_id
                  JOIN propiedad p ON p.id = th.propiedad_id
                  JOIN precio_noche pn ON pn.tarifa_id = t.id
                                      AND pn.fecha >= :entrada AND pn.fecha < :salida
                 WHERE t.tipo_habitacion_id = :tipo AND t.activa
                   AND t.vigencia_inicio <= :entrada AND t.vigencia_fin >= (:salida - 1)
                   AND (:salida - :entrada) >= t.estancia_minima
                   AND (t.estancia_maxima = 0 OR (:salida - :entrada) <= t.estancia_maxima)
                   AND (:entrada - p.fecha_operativa) >= t.cierre_llegada_dias
                   AND (:salida - p.fecha_operativa) >= t.cierre_salida_dias
                 GROUP BY t.id, p.moneda
                HAVING count(DISTINCT pn.fecha) = :noches
                 ORDER BY t.codigo LIMIT 1
                """).param("entrada", retencion.entrada()).param("salida", retencion.salida())
                .param("tipo", retencion.tipoId()).param("noches", noches)
                .query((rs, fila) -> new Cotizacion(rs.getObject("id", UUID.class),
                        rs.getObject("politica_cancelacion_id", UUID.class),
                        rs.getString("moneda"), rs.getBigDecimal("total")))
                .optional().orElseThrow(() ->
                        new ReglaNegocioException("La cotización dejó de ser vendible"));
    }

    private void validarReintento(
            UUID reservaId, UUID retencionId, CrearReserva solicitud) {
        Boolean coincide = jdbc.sql("""
                SELECT ri.reserva_id = r.id
                       AND r.adultos = :adultos AND r.ninos = :ninos
                       AND h.nombre = :nombre
                       AND lower(h.correo) = lower(:correo)
                       AND coalesce(h.telefono, '') = coalesce(:telefono, '')
                       AND h.consentimiento_datos
                       AND h.acepta_comunicaciones = :comunicaciones
                  FROM reserva r
                  JOIN huesped h ON h.id = r.titular_id
                  JOIN retencion_inventario ri ON ri.id = :retencion
                 WHERE r.id = :reserva
                """).param("adultos", solicitud.adultos())
                .param("ninos", solicitud.ninos())
                .param("nombre", solicitud.nombre().trim())
                .param("correo", solicitud.correo().trim())
                .param("telefono", normalizar(solicitud.telefono()))
                .param("comunicaciones", Boolean.TRUE.equals(solicitud.aceptaComunicaciones()))
                .param("retencion", retencionId).param("reserva", reservaId)
                .query(Boolean.class).optional().orElse(null);
        if (coincide == null) {
            return;
        }
        if (!coincide) {
            throw new ConflictoOperacionException(
                    "La clave idempotente fue reutilizada con otro payload");
        }
        throw new ResultadoIdempotenteNoRevelableException(
                "La reserva ya fue creada; las credenciales se entregaron únicamente en la respuesta original.");
    }

    private String codigoUnico() {
        for (int i = 0; i < 10; i++) {
            String codigo = UUID.randomUUID().toString().replace("-", "")
                    .substring(0, 8).toUpperCase();
            boolean libre = !jdbc.sql(
                    "SELECT EXISTS(SELECT 1 FROM reserva WHERE codigo_confirmacion = :codigo)")
                    .param("codigo", codigo).query(Boolean.class).single();
            if (libre) {
                return codigo;
            }
        }
        throw new ConflictoOperacionException("No se pudo generar el código de reserva");
    }

    private static void validarRango(LocalDate entrada, LocalDate salida) {
        if (entrada == null || salida == null || !entrada.isBefore(salida)
                || salida.isAfter(entrada.plusDays(365))) {
            throw new ReglaNegocioException("El rango solicitado no es válido");
        }
    }

    private static void exigirIdempotencia(String clave) {
        if (clave == null || clave.isBlank() || clave.length() > 160) {
            throw new ReglaNegocioException("Idempotency-Key es obligatorio");
        }
    }

    private static String normalizar(String valor) {
        return valor == null || valor.isBlank() ? null : valor.trim();
    }

    private record Asignacion(UUID habitacionId, UUID tipoId, UUID propiedadId) {
    }

    private record RetencionReserva(UUID id, UUID habitacionId, UUID tipoId,
            LocalDate entrada, LocalDate salida, String estado,
            int capacidadAdultos, int capacidadNinos) {
    }

    private record Cotizacion(UUID tarifaId, UUID politicaId, String moneda,
            BigDecimal total) {
    }
}

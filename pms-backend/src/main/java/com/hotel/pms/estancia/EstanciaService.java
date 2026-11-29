package com.hotel.pms.estancia;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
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
import com.hotel.pms.comun.ConflictoOperacionException;
import com.hotel.pms.comun.RecursoNoEncontradoException;
import com.hotel.pms.folio.ComprobanteDto;
import com.hotel.pms.folio.FolioService;
import com.hotel.pms.seguridad.UsuarioAutenticado;

@Service
public class EstanciaService {

    private final JdbcClient jdbc;
    private final Clock reloj;
    private final FolioService folios;

    public EstanciaService(JdbcClient jdbc, Clock reloj, FolioService folios) {
        this.jdbc = jdbc;
        this.reloj = reloj;
        this.folios = folios;
    }

    @Transactional
    public EstanciaDto checkIn(
            UUID reservaId, CheckInRequest solicitud, UsuarioAutenticado usuario) {
        exigir("CHECKIN_REALIZAR", usuario);
        ReservaCheckIn reserva = reservaCheckInBloqueada(reservaId);
        if (!"CONFIRMADA".equals(reserva.estado())) {
            throw new ConflictoOperacionException("La reserva debe estar CONFIRMADA para el check-in");
        }
        if (!reserva.fechaOperativa().equals(reserva.fechaEntrada())) {
            throw new ConflictoOperacionException(
                    "El check-in solo puede realizarse en la fecha operativa de entrada");
        }

        List<Linea> lineas = jdbc.sql("""
                SELECT id, habitacion_id
                  FROM reserva_habitacion
                 WHERE reserva_id = :reserva
                 ORDER BY id
                 FOR UPDATE
                """)
                .param("reserva", reservaId)
                .query((rs, fila) -> new Linea(
                        rs.getObject("id", UUID.class),
                        rs.getObject("habitacion_id", UUID.class)))
                .list();
        if (lineas.size() != 1 || lineas.get(0).habitacionId() == null) {
            throw new ConflictoOperacionException(
                    "El check-in exige exactamente una línea con habitación asignada");
        }
        Linea linea = lineas.get(0);
        HabitacionCheckIn habitacion = jdbc.sql("""
                SELECT id, estado_limpieza, fuera_de_servicio
                  FROM habitacion
                 WHERE id = :id
                 FOR UPDATE
                """)
                .param("id", linea.habitacionId())
                .query((rs, fila) -> new HabitacionCheckIn(
                        rs.getObject("id", UUID.class),
                        rs.getString("estado_limpieza"),
                        rs.getBoolean("fuera_de_servicio")))
                .optional()
                .orElseThrow(() -> new RecursoNoEncontradoException(
                        "Habitación no encontrada: " + linea.habitacionId()));

        if (habitacion.fueraDeServicio()
                || "FUERA_DE_SERVICIO".equals(habitacion.estado())) {
            throw new ConflictoOperacionException(
                    "No se puede realizar el check-in en una habitación fuera de servicio");
        }
        OffsetDateTime ahora = ahora(reserva.zonaHoraria());
        boolean anticipada = ahora.toLocalTime().isBefore(reserva.horaCheckIn());
        if (anticipada) {
            autorizarExcepcion(solicitud.motivoLlegadaAnticipada(), usuario,
                    "La llegada anticipada exige motivo y autorización");
        }
        boolean excepcionHabitacion = !List.of("LIMPIA", "INSPECCIONADA")
                .contains(habitacion.estado());
        if (excepcionHabitacion) {
            autorizarExcepcion(solicitud.motivoEstadoHabitacion(), usuario,
                    "El estado de la habitación exige motivo y autorización");
        }
        if (jdbc.sql("SELECT count(*) FROM estancia WHERE reserva_id = :reserva")
                .param("reserva", reservaId).query(Integer.class).single() > 0) {
            throw new ConflictoOperacionException("La reserva ya tiene una estancia");
        }

        UUID estanciaId = UUID.randomUUID();
        UUID folioId = UUID.randomUUID();
        UUID cargoId = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO estancia (
                    id, reserva_id, reserva_habitacion_id, habitacion_id, propiedad_id,
                    llegada_real,
                    autorizacion_supervisor, autorizacion_supervisor_por,
                    autorizacion_supervisor_en, motivo_autorizacion_supervisor,
                    autorizacion_habitacion, autorizacion_habitacion_por,
                    autorizacion_habitacion_en, motivo_autorizacion_habitacion)
                VALUES (
                    :id, :reserva, :linea, :habitacion, :propiedad, :ahora,
                    :anticipada, :actorAnticipada, :fechaAnticipada, :motivoAnticipada,
                    :excepcionHabitacion, :actorHabitacion, :fechaHabitacion, :motivoHabitacion)
                """)
                .param("id", estanciaId)
                .param("reserva", reservaId)
                .param("linea", linea.id())
                .param("habitacion", habitacion.id())
                .param("propiedad", reserva.propiedadId())
                .param("ahora", ahora)
                .param("anticipada", anticipada)
                .param("actorAnticipada", anticipada ? usuario.id() : null)
                .param("fechaAnticipada", anticipada ? ahora : null)
                .param("motivoAnticipada", anticipada ? solicitud.motivoLlegadaAnticipada().trim() : null)
                .param("excepcionHabitacion", excepcionHabitacion)
                .param("actorHabitacion", excepcionHabitacion ? usuario.id() : null)
                .param("fechaHabitacion", excepcionHabitacion ? ahora : null)
                .param("motivoHabitacion",
                        excepcionHabitacion ? solicitud.motivoEstadoHabitacion().trim() : null)
                .update();
        jdbc.sql("INSERT INTO folio (id, estancia_id) VALUES (:id, :estancia)")
                .param("id", folioId).param("estancia", estanciaId).update();
        jdbc.sql("""
                INSERT INTO cargo (id, folio_id, operacion_id, concepto, monto, fecha)
                VALUES (:id, :folio, :operacion, 'Alojamiento de la reserva', :monto, :fecha)
                """)
                .param("id", cargoId)
                .param("folio", folioId)
                .param("operacion", UUID.randomUUID())
                .param("monto", reserva.total())
                .param("fecha", ahora)
                .update();
        jdbc.sql("""
                UPDATE reserva SET estado = 'EN_CASA', modificada_en = :fecha,
                                   modificada_por = :usuario
                 WHERE id = :id
                """)
                .param("fecha", ahora).param("usuario", usuario.id()).param("id", reservaId).update();
        jdbc.sql("""
                UPDATE habitacion SET estado_limpieza = 'OCUPADA'
                 WHERE id = :id
                """).param("id", habitacion.id()).update();
        bitacora(reservaId, usuario.id(), "reserva", "CHECK_IN", "estado",
                "CONFIRMADA", "EN_CASA", ahora);
        bitacora(estanciaId, usuario.id(), "estancia", "CREAR", "llegada_real",
                null, ahora.toString(), ahora);
        bitacora(cargoId, usuario.id(), "cargo", "REGISTRAR", "monto",
                null, reserva.total().setScale(2, RoundingMode.UNNECESSARY).toPlainString(), ahora);
        return obtenerInterno(estanciaId);
    }

    public List<EstanciaDto> listar(UsuarioAutenticado usuario) {
        exigir("ESTANCIA_LEER", usuario);
        UUID propiedad = jdbc.sql("SELECT id FROM propiedad LIMIT 1").query(UUID.class).single();
        return jdbc.sql("""
                SELECT e.id
                  FROM estancia e
                 WHERE e.propiedad_id = :propiedad
                 ORDER BY e.llegada_real DESC, e.id
                """)
                .param("propiedad", propiedad)
                .query(UUID.class)
                .list().stream().map(this::obtenerInterno).toList();
    }

    public EstanciaDto obtener(UUID id, UsuarioAutenticado usuario) {
        exigir("ESTANCIA_LEER", usuario);
        return obtenerInterno(id);
    }

    public ComprobanteDto folio(UUID id, UsuarioAutenticado usuario) {
        return folios.comprobantePorEstancia(id, usuario);
    }

    @Transactional
    public EstanciaDto checkOut(
            UUID estanciaId, CheckOutRequest solicitud, UsuarioAutenticado usuario) {
        exigir("CHECKOUT_REALIZAR", usuario);
        EstanciaSalida estancia = jdbc.sql("""
                SELECT e.id, e.reserva_id, e.habitacion_id, e.salida_real,
                       p.zona_horaria, p.hora_check_out
                  FROM estancia e
                  JOIN propiedad p ON p.id = e.propiedad_id
                 WHERE e.id = :id
                 FOR UPDATE OF e
                """)
                .param("id", estanciaId)
                .query((rs, fila) -> new EstanciaSalida(
                        rs.getObject("id", UUID.class),
                        rs.getObject("reserva_id", UUID.class),
                        rs.getObject("habitacion_id", UUID.class),
                        rs.getObject("salida_real", OffsetDateTime.class),
                        rs.getString("zona_horaria"),
                        rs.getObject("hora_check_out", LocalTime.class)))
                .optional()
                .orElseThrow(() -> new RecursoNoEncontradoException(
                        "Estancia no encontrada: " + estanciaId));
        String estadoReserva = jdbc.sql("SELECT estado FROM reserva WHERE id = :id FOR UPDATE")
                .param("id", estancia.reservaId()).query(String.class).single();
        jdbc.sql("SELECT id FROM habitacion WHERE id = :id FOR UPDATE")
                .param("id", estancia.habitacionId()).query(UUID.class).single();
        FolioSalida folio = jdbc.sql("""
                SELECT id, saldo FROM folio WHERE estancia_id = :estancia FOR UPDATE
                """)
                .param("estancia", estanciaId)
                .query((rs, fila) -> new FolioSalida(
                        rs.getObject("id", UUID.class), rs.getBigDecimal("saldo")))
                .single();
        if (estancia.salidaReal() != null || !"EN_CASA".equals(estadoReserva)) {
            throw new ConflictoOperacionException("La estancia no está activa o la reserva no está EN_CASA");
        }

        OffsetDateTime ahora = ahora(estancia.zonaHoraria());
        boolean tardia = ahora.toLocalTime().isAfter(estancia.horaCheckOut());
        if (tardia) {
            autorizarExcepcion(solicitud.motivoSalidaTardia(), usuario,
                    "La salida tardía exige motivo y autorización");
        }
        boolean saldoPendiente = folio.saldo().compareTo(BigDecimal.ZERO) > 0;
        if (saldoPendiente) {
            autorizarExcepcion(solicitud.motivoSaldoPendiente(), usuario,
                    "Finalizar con saldo pendiente exige motivo y autorización");
        }

        jdbc.sql("""
                UPDATE estancia
                   SET salida_real = :fecha,
                       autorizacion_salida_tardia = :tardia,
                       autorizacion_salida_tardia_por = :actor,
                       autorizacion_salida_tardia_en = :fechaTardia,
                       motivo_autorizacion_salida_tardia = :motivo
                 WHERE id = :id
                """)
                .param("fecha", ahora)
                .param("tardia", tardia)
                .param("actor", tardia ? usuario.id() : null)
                .param("fechaTardia", tardia ? ahora : null)
                .param("motivo", tardia ? solicitud.motivoSalidaTardia().trim() : null)
                .param("id", estanciaId)
                .update();
        jdbc.sql("""
                UPDATE reserva SET estado = 'FINALIZADA', modificada_en = :fecha,
                                   modificada_por = :usuario
                 WHERE id = :id
                """)
                .param("fecha", ahora).param("usuario", usuario.id())
                .param("id", estancia.reservaId()).update();
        jdbc.sql("""
                UPDATE habitacion SET estado_limpieza = 'SUCIA', fuera_de_servicio = false
                 WHERE id = :id
                """).param("id", estancia.habitacionId()).update();
        jdbc.sql("UPDATE folio SET estado = :estado WHERE id = :id")
                .param("estado", saldoPendiente ? "SALDO_PENDIENTE" : "CERRADO")
                .param("id", folio.id()).update();
        if (saldoPendiente) {
            bitacora(estanciaId, usuario.id(), "estancia", "AUTORIZAR",
                    "saldo_pendiente", null, solicitud.motivoSaldoPendiente().trim(), ahora);
        }
        bitacora(estanciaId, usuario.id(), "estancia", "CHECK_OUT", "salida_real",
                null, ahora.toString(), ahora);
        bitacora(estancia.reservaId(), usuario.id(), "reserva", "FINALIZAR", "estado",
                "EN_CASA", "FINALIZADA", ahora);
        return obtenerInterno(estanciaId);
    }

    private EstanciaDto obtenerInterno(UUID id) {
        return jdbc.sql("""
                SELECT e.id, e.llegada_real, e.salida_real,
                       r.id AS reserva_id, r.codigo_confirmacion, r.estado AS reserva_estado,
                       r.fecha_entrada, r.fecha_salida,
                       h.id AS habitacion_id, h.numero, h.estado_limpieza,
                       f.id AS folio_id, f.estado AS folio_estado, f.saldo
                  FROM estancia e
                  JOIN reserva r ON r.id = e.reserva_id
                  JOIN habitacion h ON h.id = e.habitacion_id
                  JOIN folio f ON f.estancia_id = e.id
                 WHERE e.id = :id
                """)
                .param("id", id)
                .query((rs, fila) -> {
                    UUID folioId = rs.getObject("folio_id", UUID.class);
                    return new EstanciaDto(
                            rs.getObject("id", UUID.class),
                            new ReservaEstanciaDto(
                                    rs.getObject("reserva_id", UUID.class),
                                    rs.getString("codigo_confirmacion"),
                                    rs.getString("reserva_estado"),
                                    rs.getObject("fecha_entrada", LocalDate.class),
                                    rs.getObject("fecha_salida", LocalDate.class)),
                            new HabitacionEstanciaDto(
                                    rs.getObject("habitacion_id", UUID.class),
                                    rs.getString("numero"),
                                    rs.getString("estado_limpieza")),
                            rs.getObject("llegada_real", OffsetDateTime.class),
                            rs.getObject("salida_real", OffsetDateTime.class),
                            folioId, rs.getString("folio_estado"), rs.getBigDecimal("saldo"),
                            folios.movimientos(folioId));
                })
                .optional()
                .orElseThrow(() -> new RecursoNoEncontradoException("Estancia no encontrada: " + id));
    }

    private ReservaCheckIn reservaCheckInBloqueada(UUID id) {
        return jdbc.sql("""
                SELECT r.id, r.propiedad_id, r.estado, r.fecha_entrada, r.total,
                       p.fecha_operativa, p.zona_horaria, p.hora_check_in
                  FROM reserva r
                  JOIN propiedad p ON p.id = r.propiedad_id
                 WHERE r.id = :id
                 FOR UPDATE OF r
                """)
                .param("id", id)
                .query((rs, fila) -> new ReservaCheckIn(
                        rs.getObject("id", UUID.class),
                        rs.getObject("propiedad_id", UUID.class),
                        rs.getString("estado"),
                        rs.getObject("fecha_entrada", LocalDate.class),
                        rs.getBigDecimal("total"),
                        rs.getObject("fecha_operativa", LocalDate.class),
                        rs.getString("zona_horaria"),
                        rs.getObject("hora_check_in", LocalTime.class)))
                .optional()
                .orElseThrow(() -> new RecursoNoEncontradoException("Reserva no encontrada: " + id));
    }

    private void autorizarExcepcion(
            String motivo, UsuarioAutenticado usuario, String mensaje) {
        if (motivo == null || motivo.trim().isEmpty()) {
            throw new ConflictoOperacionException(mensaje);
        }
        if (!usuario.permisos().contains("ESTANCIA_EXCEPCION_AUTORIZAR")) {
            throw new AccesoDenegadoException(mensaje);
        }
    }

    private void bitacora(UUID entidadId, UUID usuarioId, String entidad, String accion,
            String campo, String anterior, String nuevo, OffsetDateTime fecha) {
        jdbc.sql("""
                INSERT INTO bitacora (id, usuario_id, entidad, entidad_id, campo,
                                      valor_anterior, valor_nuevo, accion, fecha)
                VALUES (:id, :usuario, :entidad, :entidadId, :campo,
                        :anterior, :nuevo, :accion, :fecha)
                """)
                .param("id", UUID.randomUUID()).param("usuario", usuarioId)
                .param("entidad", entidad).param("entidadId", entidadId)
                .param("campo", campo).param("anterior", anterior).param("nuevo", nuevo)
                .param("accion", accion).param("fecha", fecha).update();
    }

    private OffsetDateTime ahora(String zona) {
        return reloj.instant().atZone(ZoneId.of(zona)).toOffsetDateTime();
    }

    private static void exigir(String permiso, UsuarioAutenticado usuario) {
        if (usuario == null || !usuario.permisos().contains(permiso)) {
            throw new AccesoDenegadoException("Falta el permiso " + permiso);
        }
    }

    private record ReservaCheckIn(
            UUID id, UUID propiedadId, String estado, LocalDate fechaEntrada, BigDecimal total,
            LocalDate fechaOperativa, String zonaHoraria, LocalTime horaCheckIn) {
    }

    private record Linea(UUID id, UUID habitacionId) {
    }

    private record HabitacionCheckIn(UUID id, String estado, boolean fueraDeServicio) {
    }

    private record EstanciaSalida(
            UUID id, UUID reservaId, UUID habitacionId, OffsetDateTime salidaReal,
            String zonaHoraria, LocalTime horaCheckOut) {
    }

    private record FolioSalida(UUID id, BigDecimal saldo) {
    }
}

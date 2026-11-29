package com.hotel.pms.folio;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.SQLException;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.hotel.pms.comun.AccesoDenegadoException;
import com.hotel.pms.comun.ConflictoOperacionException;
import com.hotel.pms.comun.RecursoNoEncontradoException;
import com.hotel.pms.seguridad.UsuarioAutenticado;

@Service
public class FolioService {

    private final JdbcClient jdbc;
    private final Clock reloj;

    public FolioService(JdbcClient jdbc, Clock reloj) {
        this.jdbc = jdbc;
        this.reloj = reloj;
    }

    @Transactional
    public ResultadoMovimiento registrarCargo(
            UUID folioId, CargoRequest solicitud, UsuarioAutenticado usuario) {
        exigir("FOLIO_MODIFICAR", usuario);
        bloquearFolio(folioId);
        String concepto = solicitud.concepto().trim();
        MovimientoFolioDto previo = buscarCargo(folioId, solicitud.operacionId());
        if (previo != null) {
            if (previo.concepto().equals(concepto)
                    && previo.monto().compareTo(solicitud.monto()) == 0) {
                return new ResultadoMovimiento(previo, false);
            }
            throw new ConflictoOperacionException(
                    "La operación ya existe con un cargo de contenido diferente");
        }

        UUID id = UUID.randomUUID();
        OffsetDateTime fecha = ahora();
        ejecutarInsercionFinanciera(() -> jdbc.sql("""
                    INSERT INTO cargo (id, folio_id, operacion_id, concepto, monto, fecha)
                    VALUES (:id, :folio, :operacion, :concepto, :monto, :fecha)
                    """)
                    .param("id", id)
                    .param("folio", folioId)
                    .param("operacion", solicitud.operacionId())
                    .param("concepto", concepto)
                    .param("monto", solicitud.monto())
                    .param("fecha", fecha)
                    .update());
        bitacora(id, usuario.id(), "cargo", solicitud.monto());
        return new ResultadoMovimiento(new MovimientoFolioDto(
                id, solicitud.operacionId(), "CARGO", concepto, null, null,
                solicitud.monto().setScale(2, RoundingMode.UNNECESSARY), fecha), true);
    }

    @Transactional
    public ResultadoMovimiento registrarPago(
            UUID folioId, PagoRequest solicitud, UsuarioAutenticado usuario) {
        exigir("FOLIO_MODIFICAR", usuario);
        bloquearFolio(folioId);
        String referencia = normalizarReferencia(solicitud.referencia());
        MovimientoFolioDto previo = buscarPago(folioId, solicitud.operacionId());
        if (previo != null) {
            if (previo.metodo() == solicitud.metodo()
                    && previo.monto().compareTo(solicitud.monto()) == 0
                    && Objects.equals(previo.referencia(), referencia)) {
                return new ResultadoMovimiento(previo, false);
            }
            throw new ConflictoOperacionException(
                    "La operación ya existe con un pago de contenido diferente");
        }

        UUID id = UUID.randomUUID();
        OffsetDateTime fecha = ahora();
        ejecutarInsercionFinanciera(() -> jdbc.sql("""
                    INSERT INTO pago (id, folio_id, operacion_id, metodo, monto, referencia, fecha)
                    VALUES (:id, :folio, :operacion, :metodo, :monto, :referencia, :fecha)
                    """)
                    .param("id", id)
                    .param("folio", folioId)
                    .param("operacion", solicitud.operacionId())
                    .param("metodo", solicitud.metodo().name())
                    .param("monto", solicitud.monto())
                    .param("referencia", referencia)
                    .param("fecha", fecha)
                    .update());
        bitacora(id, usuario.id(), "pago", solicitud.monto());
        return new ResultadoMovimiento(new MovimientoFolioDto(
                id, solicitud.operacionId(), "PAGO", null, solicitud.metodo(), referencia,
                solicitud.monto().setScale(2, RoundingMode.UNNECESSARY), fecha), true);
    }

    public ComprobanteDto comprobante(UUID folioId, UsuarioAutenticado usuario) {
        exigir("FOLIO_LEER", usuario);
        return comprobanteInterno(folioId);
    }

    public ComprobanteDto comprobantePorEstancia(UUID estanciaId, UsuarioAutenticado usuario) {
        exigir("FOLIO_LEER", usuario);
        UUID folioId = jdbc.sql("SELECT id FROM folio WHERE estancia_id = :estancia")
                .param("estancia", estanciaId)
                .query(UUID.class)
                .optional()
                .orElseThrow(() -> new RecursoNoEncontradoException(
                        "Folio no encontrado para la estancia: " + estanciaId));
        return comprobanteInterno(folioId);
    }

    public List<MovimientoFolioDto> movimientos(UUID folioId) {
        return jdbc.sql("""
                SELECT id, operacion_id, 'CARGO' AS tipo, concepto,
                       NULL::varchar AS metodo, NULL::text AS referencia, monto, fecha
                  FROM cargo WHERE folio_id = :folio
                UNION ALL
                SELECT id, operacion_id, 'PAGO' AS tipo, NULL::text AS concepto,
                       metodo, referencia, monto, fecha
                  FROM pago WHERE folio_id = :folio
                 ORDER BY fecha, id
                """)
                .param("folio", folioId)
                .query((rs, fila) -> new MovimientoFolioDto(
                        rs.getObject("id", UUID.class),
                        rs.getObject("operacion_id", UUID.class),
                        rs.getString("tipo"),
                        rs.getString("concepto"),
                        rs.getString("metodo") == null
                                ? null : MetodoPago.valueOf(rs.getString("metodo")),
                        rs.getString("referencia"),
                        rs.getBigDecimal("monto"),
                        rs.getObject("fecha", OffsetDateTime.class)))
                .list();
    }

    private ComprobanteDto comprobanteInterno(UUID folioId) {
        return jdbc.sql("""
                SELECT f.id, f.estancia_id, f.estado, f.saldo,
                       r.codigo_confirmacion, h.numero, e.llegada_real, e.salida_real
                  FROM folio f
                  JOIN estancia e ON e.id = f.estancia_id
                  JOIN reserva r ON r.id = e.reserva_id
                  JOIN habitacion h ON h.id = e.habitacion_id
                 WHERE f.id = :id
                """)
                .param("id", folioId)
                .query((rs, fila) -> new ComprobanteDto(
                        rs.getObject("id", UUID.class),
                        rs.getObject("estancia_id", UUID.class),
                        rs.getString("codigo_confirmacion"),
                        rs.getString("numero"),
                        rs.getString("estado"),
                        rs.getBigDecimal("saldo"),
                        rs.getObject("llegada_real", OffsetDateTime.class),
                        rs.getObject("salida_real", OffsetDateTime.class),
                        false,
                        "Comprobante interno no fiscal",
                        movimientos(folioId)))
                .optional()
                .orElseThrow(() -> new RecursoNoEncontradoException("Folio no encontrado: " + folioId));
    }

    private void bloquearFolio(UUID id) {
        boolean existe = jdbc.sql("SELECT true FROM folio WHERE id = :id FOR UPDATE")
                .param("id", id)
                .query(Boolean.class)
                .optional()
                .orElse(false);
        if (!existe) {
            throw new RecursoNoEncontradoException("Folio no encontrado: " + id);
        }
    }

    private MovimientoFolioDto buscarCargo(UUID folioId, UUID operacionId) {
        return jdbc.sql("""
                SELECT id, operacion_id, concepto, monto, fecha
                  FROM cargo
                 WHERE folio_id = :folio AND operacion_id = :operacion
                """)
                .param("folio", folioId)
                .param("operacion", operacionId)
                .query((rs, fila) -> new MovimientoFolioDto(
                        rs.getObject("id", UUID.class), rs.getObject("operacion_id", UUID.class),
                        "CARGO", rs.getString("concepto"), null, null,
                        rs.getBigDecimal("monto"), rs.getObject("fecha", OffsetDateTime.class)))
                .optional().orElse(null);
    }

    private MovimientoFolioDto buscarPago(UUID folioId, UUID operacionId) {
        return jdbc.sql("""
                SELECT id, operacion_id, metodo, referencia, monto, fecha
                  FROM pago
                 WHERE folio_id = :folio AND operacion_id = :operacion
                """)
                .param("folio", folioId)
                .param("operacion", operacionId)
                .query((rs, fila) -> new MovimientoFolioDto(
                        rs.getObject("id", UUID.class), rs.getObject("operacion_id", UUID.class),
                        "PAGO", null, MetodoPago.valueOf(rs.getString("metodo")),
                        rs.getString("referencia"), rs.getBigDecimal("monto"),
                        rs.getObject("fecha", OffsetDateTime.class)))
                .optional().orElse(null);
    }

    private void bitacora(UUID entidadId, UUID usuarioId, String entidad, BigDecimal monto) {
        jdbc.sql("""
                INSERT INTO bitacora (id, usuario_id, entidad, entidad_id, campo,
                                      valor_anterior, valor_nuevo, accion, fecha)
                VALUES (:id, :usuario, :entidad, :entidadId, 'monto',
                        NULL, :monto, 'REGISTRAR', :fecha)
                """)
                .param("id", UUID.randomUUID())
                .param("usuario", usuarioId)
                .param("entidad", entidad)
                .param("entidadId", entidadId)
                .param("monto", monto.setScale(2, RoundingMode.UNNECESSARY).toPlainString())
                .param("fecha", ahora())
                .update();
    }

    private static void ejecutarInsercionFinanciera(Runnable insercion) {
        try {
            insercion.run();
        } catch (DataIntegrityViolationException ex) {
            if (tieneSqlState(ex, "23514")) {
                throw new ConflictoOperacionException(
                        "La operación financiera no está permitida en el estado actual");
            }
            throw ex;
        }
    }

    private static boolean tieneSqlState(Throwable ex, String sqlState) {
        for (Throwable actual = ex; actual != null; actual = actual.getCause()) {
            if (actual instanceof SQLException sqlEx
                    && sqlState.equals(sqlEx.getSQLState())) {
                return true;
            }
        }
        return false;
    }

    private static String normalizarReferencia(String referencia) {
        if (referencia == null || referencia.trim().isEmpty()) {
            return null;
        }
        return referencia.trim();
    }

    private OffsetDateTime ahora() {
        return reloj.instant().atOffset(ZoneOffset.UTC);
    }

    private static void exigir(String permiso, UsuarioAutenticado usuario) {
        if (usuario == null || !usuario.permisos().contains(permiso)) {
            throw new AccesoDenegadoException("Falta el permiso " + permiso);
        }
    }
}

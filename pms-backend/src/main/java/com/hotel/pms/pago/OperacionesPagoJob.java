package com.hotel.pms.pago;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.hotel.pms.publico.CredencialesPublicasService;

/**
 * Ejecuta compensaciones durables. Cada llamada externa ocurre después de
 * cerrar la transacción que reclama la operación.
 */
@Component
public class OperacionesPagoJob {
    private static final UUID SISTEMA =
            UUID.fromString("00000000-0000-0000-0000-000000000803");
    private final JdbcClient jdbc;
    private final ProveedorCheckout proveedor;
    private final TransactionTemplate transaccion;

    public OperacionesPagoJob(JdbcClient jdbc, ProveedorCheckout proveedor,
            PlatformTransactionManager gestor) {
        this.jdbc = jdbc;
        this.proveedor = proveedor;
        this.transaccion = new TransactionTemplate(gestor);
    }

    @Scheduled(fixedDelayString = "${pms.pagos.intervalo-ms:60000}")
    public void ejecutar() {
        transaccion.executeWithoutResult(estado -> expirarReservasVencidas());
        for (int i = 0; i < 20; i++) {
            Operacion operacion = transaccion.execute(estado -> reclamar());
            if (operacion == null) {
                return;
            }
            try {
                ProveedorCheckout.SesionCheckout sesion = null;
                if ("EXPIRAR_CHECKOUT".equals(operacion.tipo())) {
                    proveedor.expirar(operacion.checkout());
                } else if ("REEMBOLSAR".equals(operacion.tipo())) {
                    proveedor.reembolsar(operacion.clave(), operacion.pagoProveedor(),
                            operacion.importe(), operacion.moneda());
                } else if ("CREAR_CHECKOUT".equals(operacion.tipo())) {
                    sesion = operacion.checkout() == null
                            ? proveedor.crear(operacion.clave(), operacion.importe(),
                                    operacion.moneda(), operacion.transaccionId().toString())
                            : proveedor.consultar(operacion.checkout());
                } else if ("RECONCILIAR".equals(operacion.tipo())) {
                    if (operacion.checkout() == null) {
                        throw new IllegalStateException(
                                "La reconciliación no tiene referencia Checkout");
                    }
                    sesion = proveedor.consultar(operacion.checkout());
                }
                ProveedorCheckout.SesionCheckout resultado = sesion;
                transaccion.executeWithoutResult(
                        estado -> completar(operacion, resultado));
            } catch (RuntimeException ex) {
                transaccion.executeWithoutResult(estado -> fallar(operacion.id()));
            }
        }
    }

    private void expirarReservasVencidas() {
        List<Vencida> vencidas = jdbc.sql("""
                SELECT r.id AS reserva_id, r.propiedad_id, tp.id AS pago_id
                  FROM reserva r
                  JOIN retencion_inventario ri ON ri.reserva_id = r.id
                  LEFT JOIN transaccion_pago tp ON tp.reserva_id = r.id
                                               AND tp.estado = 'PENDIENTE'
                 WHERE r.estado = 'PENDIENTE' AND ri.expira_en <= CURRENT_TIMESTAMP
                 ORDER BY ri.expira_en, r.id
                 LIMIT 100 FOR UPDATE OF r SKIP LOCKED
                """).query((rs, fila) -> new Vencida(rs.getObject("reserva_id", UUID.class),
                        rs.getObject("propiedad_id", UUID.class),
                        rs.getObject("pago_id", UUID.class))).list();
        for (Vencida vencida : vencidas) {
            jdbc.sql("""
                    UPDATE reserva SET estado = 'EXPIRADA',
                        modificada_en = CURRENT_TIMESTAMP, modificada_por = :sistema
                     WHERE id = :id AND estado = 'PENDIENTE'
                    """).param("sistema", SISTEMA).param("id", vencida.reservaId()).update();
            jdbc.sql("""
                    INSERT INTO bitacora(
                        id, usuario_id, entidad, entidad_id, campo,
                        valor_anterior, valor_nuevo, accion)
                    VALUES (:id, :sistema, 'reserva', :reserva, 'estado',
                            'PENDIENTE', 'EXPIRADA', 'EXPIRAR')
                    ON CONFLICT (id) DO NOTHING
                    """).param("id", UUID.nameUUIDFromBytes(
                            ("bitacora:expirar-web:" + vencida.reservaId())
                                    .getBytes(java.nio.charset.StandardCharsets.UTF_8)))
                    .param("sistema", SISTEMA).param("reserva", vencida.reservaId()).update();
            if (vencida.pagoId() != null) {
                insertarOperacion(vencida, "EXPIRAR_CHECKOUT");
            }
        }
    }

    private void insertarOperacion(Vencida vencida, String tipo) {
        String clave = "reserva-vencida:" + vencida.reservaId();
        jdbc.sql("""
                INSERT INTO operacion_pago(
                    id, propiedad_id, transaccion_pago_id, tipo,
                    clave_idempotencia, payload_hash)
                VALUES (:id, :propiedad, :pago, :tipo, :clave, :hash)
                ON CONFLICT (propiedad_id, tipo, clave_idempotencia) DO NOTHING
                """).param("id", UUID.randomUUID()).param("propiedad", vencida.propiedadId())
                .param("pago", vencida.pagoId()).param("tipo", tipo).param("clave", clave)
                .param("hash", CredencialesPublicasService.hash(clave)).update();
    }

    private Operacion reclamar() {
        jdbc.sql("""
                UPDATE operacion_pago
                   SET estado = 'FALLIDA',
                       proximo_intento_en = CURRENT_TIMESTAMP,
                       ultimo_error = 'operación interrumpida; requiere reintento'
                 WHERE estado = 'EN_PROCESO'
                   AND iniciada_en < CURRENT_TIMESTAMP - interval '5 minutes'
                """).update();
        jdbc.sql("""
                UPDATE operacion_pago SET estado = 'PENDIENTE', ultimo_error = NULL
                 WHERE estado = 'FALLIDA' AND proximo_intento_en <= CURRENT_TIMESTAMP
                """).update();
        return jdbc.sql("""
                WITH candidata AS (
                    SELECT op.id, tp.id AS transaccion_id,
                           tp.referencia_checkout, tp.referencia_pago,
                           tp.importe, tp.moneda
                      FROM operacion_pago op
                      LEFT JOIN transaccion_pago tp ON tp.id = op.transaccion_pago_id
                     WHERE op.estado = 'PENDIENTE'
                       AND op.tipo IN (
                           'CREAR_CHECKOUT','EXPIRAR_CHECKOUT',
                           'REEMBOLSAR','RECONCILIAR')
                       AND op.proximo_intento_en <= CURRENT_TIMESTAMP
                     ORDER BY op.proximo_intento_en, op.id
                     LIMIT 1 FOR UPDATE OF op SKIP LOCKED
                )
                UPDATE operacion_pago op
                   SET estado = 'EN_PROCESO', intentos = intentos + 1,
                       iniciada_en = CURRENT_TIMESTAMP
                  FROM candidata c
                 WHERE op.id = c.id
                RETURNING op.id, op.tipo, op.clave_idempotencia,
                          c.transaccion_id, c.referencia_checkout,
                          c.referencia_pago, c.importe, c.moneda
                """).query((rs, fila) -> new Operacion(rs.getObject("id", UUID.class),
                        rs.getString("tipo"), rs.getString("clave_idempotencia"),
                        rs.getObject("transaccion_id", UUID.class),
                        rs.getString("referencia_checkout"), rs.getString("referencia_pago"),
                        rs.getBigDecimal("importe"), rs.getString("moneda")))
                .optional().orElse(null);
    }

    private void completar(
            Operacion operacion, ProveedorCheckout.SesionCheckout sesion) {
        if (sesion != null && operacion.transaccionId() != null) {
            jdbc.sql("""
                    UPDATE transaccion_pago
                       SET referencia_checkout = coalesce(referencia_checkout, :referencia)
                     WHERE id = :id
                    """).param("referencia", sesion.referencia())
                    .param("id", operacion.transaccionId()).update();
        }
        jdbc.sql("""
                UPDATE operacion_pago SET estado = 'COMPLETADA',
                       completada_en = CURRENT_TIMESTAMP, ultimo_error = NULL
                 WHERE id = :id AND estado = 'EN_PROCESO'
                """).param("id", operacion.id()).update();
    }

    private void fallar(UUID id) {
        jdbc.sql("""
                UPDATE operacion_pago SET estado = 'FALLIDA',
                       proximo_intento_en = CURRENT_TIMESTAMP
                           + least(intentos, 30) * interval '1 minute',
                       ultimo_error = 'fallo temporal del proveedor'
                 WHERE id = :id AND estado = 'EN_PROCESO'
                """).param("id", id).update();
    }

    private record Vencida(UUID reservaId, UUID propiedadId, UUID pagoId) {
    }
    private record Operacion(UUID id, String tipo, String clave,
            UUID transaccionId, String checkout, String pagoProveedor,
            BigDecimal importe, String moneda) {
    }
}

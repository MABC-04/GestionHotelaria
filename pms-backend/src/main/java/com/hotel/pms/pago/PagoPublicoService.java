package com.hotel.pms.pago;

import static com.hotel.pms.publico.ContratoPublicoDto.Checkout;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotel.pms.comun.ConflictoOperacionException;
import com.hotel.pms.comun.ReglaNegocioException;
import com.hotel.pms.publico.CredencialesPublicasService;
import com.hotel.pms.publico.CredencialesPublicasService.Credencial;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class PagoPublicoService {
    private static final UUID SISTEMA =
            UUID.fromString("00000000-0000-0000-0000-000000000803");
    private final JdbcClient jdbc;
    private final CredencialesPublicasService credenciales;
    private final ProveedorCheckout proveedor;
    private final ObjectMapper json;
    private final TransactionTemplate transaccion;

    public PagoPublicoService(JdbcClient jdbc, CredencialesPublicasService credenciales,
            ProveedorCheckout proveedor, ObjectMapper json,
            PlatformTransactionManager gestor) {
        this.jdbc = jdbc;
        this.credenciales = credenciales;
        this.proveedor = proveedor;
        this.json = json;
        this.transaccion = new TransactionTemplate(gestor);
    }

    /**
     * La transacción registra intención y se cierra antes de llamar a Stripe.
     */
    public Checkout checkout(String autorizacion, String idempotencia) {
        exigirClave(idempotencia);
        Preparacion preparacion = transaccion.execute(estado -> preparar(autorizacion, idempotencia));
        if (preparacion.urlExistente() != null) {
            ProveedorCheckout.SesionCheckout existente =
                    proveedor.consultar(preparacion.urlExistente());
            return new Checkout("PENDIENTE", existente.url(),
                    preparacion.importe(), preparacion.moneda());
        }
        ProveedorCheckout.SesionCheckout sesion;
        try {
            sesion = proveedor.crear(preparacion.claveProveedor(), preparacion.importe(),
                    preparacion.moneda(), preparacion.transaccionId().toString());
        } catch (RuntimeException ex) {
            transaccion.executeWithoutResult(estado -> marcarFallo(preparacion.operacionId()));
            throw new ConflictoOperacionException(
                    "No fue posible iniciar Checkout; la operación se reconciliará");
        }
        transaccion.executeWithoutResult(estado -> {
            jdbc.sql("""
                    UPDATE transaccion_pago SET referencia_checkout = :referencia
                     WHERE id = :id AND referencia_checkout IS NULL
                    """).param("referencia", sesion.referencia())
                    .param("id", preparacion.transaccionId()).update();
            jdbc.sql("""
                    UPDATE operacion_pago
                       SET estado = 'COMPLETADA', completada_en = CURRENT_TIMESTAMP
                     WHERE id = :id AND estado = 'EN_PROCESO'
                    """).param("id", preparacion.operacionId()).update();
        });
        return new Checkout("PENDIENTE", sesion.url(),
                preparacion.importe(), preparacion.moneda());
    }

    public ResultadoWebhook webhook(String cuerpo, String firma) {
        proveedor.verificarFirma(cuerpo, firma);
        EventoStripe evento = leerEvento(cuerpo);
        return transaccion.execute(estado -> aplicarWebhook(evento, cuerpo));
    }

    private Preparacion preparar(String autorizacion, String idempotencia) {
        Credencial credencial = credenciales.validar(
                autorizacion, "PAGO_RESERVA", "PAGO:CREAR");
        DatosReserva reserva = jdbc.sql("""
                SELECT r.total, r.estado, p.moneda
                  FROM reserva r JOIN propiedad p ON p.id = r.propiedad_id
                 WHERE r.id = :id FOR UPDATE OF r
                """).param("id", credencial.reservaId())
                .query((rs, fila) -> new DatosReserva(rs.getBigDecimal("total"),
                        rs.getString("moneda"), rs.getString("estado"))).single();
        if (!"PENDIENTE".equals(reserva.estado())) {
            throw new ConflictoOperacionException(
                    "Checkout solo puede crearse para una reserva pendiente");
        }
        UUID operacionCanonica = UUID.nameUUIDFromBytes(
                (credencial.id() + ":checkout:" + idempotencia)
                        .getBytes(StandardCharsets.UTF_8));
        String claveProveedor = CredencialesPublicasService.hash(
                "stripe-checkout|" + credencial.id() + "|" + idempotencia);
        String hash = CredencialesPublicasService.hash(
                reserva.total().toPlainString() + "|" + reserva.moneda());
        UUID transaccionId = UUID.nameUUIDFromBytes(
                ("pago:" + operacionCanonica).getBytes(StandardCharsets.UTF_8));
        PagoCreado pago = jdbc.sql("""
                SELECT id, referencia_checkout FROM crear_transaccion_pago(
                    :id, :propiedad, :reserva, :operacion, 'CREAR_CHECKOUT',
                    :identidad, :hash, :importe, :moneda)
                """).param("id", transaccionId).param("propiedad", credencial.propiedadId())
                .param("reserva", credencial.reservaId()).param("operacion", operacionCanonica)
                .param("identidad", "credencial:" + credencial.id()).param("hash", hash)
                .param("importe", reserva.total()).param("moneda", reserva.moneda())
                .query((rs, fila) -> new PagoCreado(rs.getObject("id", UUID.class),
                        rs.getString("referencia_checkout"))).single();
        UUID operacionExterna = UUID.nameUUIDFromBytes(
                ("operacion:" + operacionCanonica).getBytes(StandardCharsets.UTF_8));
        jdbc.sql("""
                INSERT INTO operacion_pago(
                    id, propiedad_id, transaccion_pago_id, tipo,
                    clave_idempotencia, payload_hash, estado, intentos, iniciada_en)
                VALUES (:id, :propiedad, :pago, 'CREAR_CHECKOUT',
                        :clave, :hash, 'EN_PROCESO', 1, CURRENT_TIMESTAMP)
                ON CONFLICT (propiedad_id, tipo, clave_idempotencia) DO NOTHING
                """).param("id", operacionExterna).param("propiedad", credencial.propiedadId())
                .param("pago", pago.id()).param("clave", claveProveedor).param("hash", hash).update();
        jdbc.sql("""
                UPDATE operacion_pago SET estado = 'PENDIENTE'
                 WHERE id = :id AND estado = 'FALLIDA'
                """).param("id", operacionExterna).update();
        jdbc.sql("""
                UPDATE operacion_pago SET estado = 'EN_PROCESO',
                       intentos = intentos + 1, iniciada_en = CURRENT_TIMESTAMP
                 WHERE id = :id AND estado = 'PENDIENTE'
                """).param("id", operacionExterna).update();
        return new Preparacion(pago.id(), operacionExterna, reserva.total(),
                reserva.moneda(), pago.referencia(), claveProveedor);
    }

    private ResultadoWebhook aplicarWebhook(EventoStripe evento, String cuerpo) {
        PagoWebhook pago = jdbc.sql("""
                SELECT id, reserva_id, importe, moneda, estado
                  FROM transaccion_pago
                 WHERE referencia_checkout = :checkout
                    OR (:pagoProveedor IS NOT NULL
                        AND referencia_pago = :pagoProveedor)
                 FOR UPDATE
                """).param("checkout", evento.checkout())
                .param("pagoProveedor", evento.pagoProveedor())
                .query((rs, fila) -> new PagoWebhook(rs.getObject("id", UUID.class),
                        rs.getObject("reserva_id", UUID.class), rs.getBigDecimal("importe"),
                        rs.getString("moneda"), rs.getString("estado")))
                .optional().orElseThrow(() ->
                        new ReglaNegocioException("Evento Stripe sin Checkout conocido"));
        if (evento.pagoProveedor() != null) {
            jdbc.sql("""
                    UPDATE transaccion_pago SET referencia_pago = :referencia
                     WHERE id = :id AND (referencia_pago IS NULL
                         OR referencia_pago = :referencia)
                    """).param("referencia", evento.pagoProveedor())
                    .param("id", pago.id()).update();
        }
        UUID eventoId = UUID.nameUUIDFromBytes(
                ("stripe:" + evento.id()).getBytes(StandardCharsets.UTF_8));
        String hash = CredencialesPublicasService.hash(cuerpo);
        EventoRegistrado registrado = jdbc.sql("""
                SELECT id, estado_procesamiento FROM registrar_evento_proveedor_pago(
                    :id, :pago, :referencia, :secuencia, :objetivo, :hash, :ocurrido)
                """).param("id", eventoId).param("pago", pago.id())
                .param("referencia", evento.id()).param("secuencia", evento.secuencia())
                .param("objetivo", evento.estadoObjetivo()).param("hash", hash)
                .param("ocurrido", evento.ocurrido())
                .query((rs, fila) -> new EventoRegistrado(rs.getObject("id", UUID.class),
                        rs.getString("estado_procesamiento"))).single();
        if (java.util.List.of("APLICADO", "IGNORADO").contains(registrado.estado())) {
            return new ResultadoWebhook(registrado.estado());
        }
        if (evento.importe() == null || evento.moneda() == null
                || pago.importe().compareTo(evento.importe()) != 0
                || !pago.moneda().equals(evento.moneda())) {
            jdbc.sql("""
                    UPDATE evento_proveedor_pago
                       SET estado_procesamiento = 'FALLIDO',
                           detalle = 'importe o moneda no coincide'
                     WHERE id = :id
                    """).param("id", registrado.id()).update();
            return new ResultadoWebhook("FALLIDO");
        }
        String estadoFinal = jdbc.sql("""
                SELECT estado_procesamiento
                  FROM aplicar_evento_proveedor_pago(:id)
                """).param("id", registrado.id()).query(String.class).single();
        if ("APLICADO".equals(estadoFinal)
                && "APROBADO".equals(evento.estadoObjetivo())) {
            confirmarOCompensar(pago);
        }
        return new ResultadoWebhook(estadoFinal);
    }

    private void confirmarOCompensar(PagoWebhook pago) {
        Confirmacion reserva = jdbc.sql("""
                SELECT r.estado, ri.id AS retencion_id,
                       estado_efectivo_retencion(ri.id) AS retencion_estado,
                       ri.expira_en, r.propiedad_id
                  FROM reserva r
                  LEFT JOIN retencion_inventario ri ON ri.reserva_id = r.id
                 WHERE r.id = :id FOR UPDATE OF r
                """).param("id", pago.reservaId())
                .query((rs, fila) -> new Confirmacion(rs.getString("estado"),
                        rs.getObject("retencion_id", UUID.class),
                        rs.getString("retencion_estado"),
                        rs.getObject("expira_en", OffsetDateTime.class),
                        rs.getObject("propiedad_id", UUID.class))).single();
        boolean vigente = "PENDIENTE".equals(reserva.estado())
                && "ACTIVA".equals(reserva.retencionEstado());
        if (vigente) {
            jdbc.sql("""
                    UPDATE garantia
                       SET tipo = 'TARJETA', monto = :monto,
                           autorizada_en = CURRENT_TIMESTAMP,
                           hora_limite_liberacion = NULL
                     WHERE reserva_id = :reserva
                    """).param("monto", pago.importe()).param("reserva", pago.reservaId()).update();
            jdbc.sql("""
                    UPDATE reserva SET estado = 'CONFIRMADA',
                        modificada_en = CURRENT_TIMESTAMP, modificada_por = :sistema
                     WHERE id = :id AND estado = 'PENDIENTE'
                    """).param("sistema", SISTEMA).param("id", pago.reservaId()).update();
            jdbc.sql("SELECT id FROM consumir_retencion(:id, :reserva)")
                    .param("id", reserva.retencionId()).param("reserva", pago.reservaId())
                    .query(UUID.class).single();
            auditarEstado(pago.reservaId(), "PENDIENTE", "CONFIRMADA", "CONFIRMAR_WEB");
            programarNotificaciones(pago.reservaId());
        } else {
            if ("PENDIENTE".equals(reserva.estado())) {
                jdbc.sql("""
                        UPDATE reserva SET estado = 'EXPIRADA',
                            modificada_en = CURRENT_TIMESTAMP, modificada_por = :sistema
                         WHERE id = :id
                        """).param("sistema", SISTEMA).param("id", pago.reservaId()).update();
                auditarEstado(pago.reservaId(), "PENDIENTE", "EXPIRADA", "EXPIRAR");
            }
            encolarOperacion(pago.id(), reserva.propiedadId(), "REEMBOLSAR",
                    "tardio:" + pago.id(), pago.importe() + "|" + pago.moneda());
        }
    }

    private void programarNotificaciones(UUID reserva) {
        jdbc.sql("""
                INSERT INTO notificacion_smtp_outbox(
                    id, reserva_id, tipo, plantilla, clave_deduplicacion,
                    programada_en, proximo_intento_en)
                SELECT gen_random_uuid(), r.id, v.tipo, v.plantilla,
                       r.id || ':' || v.tipo, v.programada, v.programada
                  FROM reserva r
                  JOIN propiedad p ON p.id = r.propiedad_id
                  CROSS JOIN LATERAL (VALUES
                    ('CONFIRMACION', 'confirmacion', CURRENT_TIMESTAMP),
                    ('ENLACE_PRE_REGISTRO', 'pre-registro', CURRENT_TIMESTAMP),
                    ('INSTRUCCIONES', 'instrucciones', CURRENT_TIMESTAMP),
                    ('RECORDATORIO_72H', 'recordatorio-72',
                       (r.fecha_entrada::timestamp - interval '72 hours') AT TIME ZONE p.zona_horaria),
                    ('RECORDATORIO_24H', 'recordatorio-24',
                       (r.fecha_entrada::timestamp - interval '24 hours') AT TIME ZONE p.zona_horaria)
                  ) AS v(tipo, plantilla, programada)
                 WHERE r.id = :reserva
                ON CONFLICT (reserva_id, tipo) DO NOTHING
                """).param("reserva", reserva).update();
    }

    private void encolarOperacion(UUID pago, UUID propiedad, String tipo,
            String clave, String carga) {
        jdbc.sql("""
                INSERT INTO operacion_pago(
                    id, propiedad_id, transaccion_pago_id, tipo,
                    clave_idempotencia, payload_hash)
                VALUES (:id, :propiedad, :pago, :tipo, :clave, :hash)
                ON CONFLICT (propiedad_id, tipo, clave_idempotencia) DO NOTHING
                """).param("id", UUID.randomUUID()).param("propiedad", propiedad)
                .param("pago", pago).param("tipo", tipo).param("clave", clave)
                .param("hash", CredencialesPublicasService.hash(carga)).update();
    }

    private EventoStripe leerEvento(String cuerpo) {
        try {
            JsonNode raiz = json.readTree(cuerpo);
            JsonNode objeto = raiz.path("data").path("object");
            String tipo = raiz.path("type").asText();
            if (raiz.path("livemode").asBoolean(false)) {
                throw new ReglaNegocioException("No se admiten eventos Stripe LIVE");
            }
            String objetivo = switch (tipo) {
                case "checkout.session.completed",
                     "checkout.session.async_payment_succeeded" -> "APROBADO";
                case "checkout.session.expired" -> "CANCELADO";
                case "checkout.session.async_payment_failed" -> "RECHAZADO";
                case "charge.refunded" -> "REEMBOLSADO";
                default -> throw new ReglaNegocioException("Tipo de evento Stripe no admitido");
            };
            if ("APROBADO".equals(objetivo)
                    && !"paid".equals(objeto.path("payment_status").asText())) {
                throw new ReglaNegocioException(
                        "Checkout no informa un pago liquidado");
            }
            long centavos = "charge.refunded".equals(tipo)
                    ? objeto.path("amount_refunded").asLong(-1)
                    : objeto.path("amount_total").asLong(-1);
            BigDecimal importe = centavos < 0 ? null
                    : BigDecimal.valueOf(centavos, 2);
            String moneda = objeto.hasNonNull("currency")
                    ? objeto.path("currency").asText().toUpperCase() : null;
            String checkout = "charge.refunded".equals(tipo)
                    ? objeto.path("metadata").path("checkout").asText()
                    : objeto.path("id").asText();
            long creada = raiz.path("created").asLong();
            String pagoProveedor = objeto.hasNonNull("payment_intent")
                    ? objeto.path("payment_intent").asText() : null;
            long secuencia = Math.addExact(Math.multiplyExact(creada, 1_000_000L),
                    Math.floorMod(raiz.path("id").asText().hashCode(), 1_000_000));
            return new EventoStripe(raiz.path("id").asText(), checkout,
                    pagoProveedor, secuencia, objetivo, importe, moneda,
                    OffsetDateTime.ofInstant(Instant.ofEpochSecond(creada), ZoneOffset.UTC));
        } catch (java.io.IOException ex) {
            throw new ReglaNegocioException("Carga webhook inválida");
        }
    }

    private void marcarFallo(UUID operacion) {
        jdbc.sql("""
                UPDATE operacion_pago SET estado = 'FALLIDA', intentos = intentos + 1,
                       proximo_intento_en = CURRENT_TIMESTAMP + interval '1 minute',
                       ultimo_error = 'fallo temporal del proveedor'
                 WHERE id = :id AND estado = 'EN_PROCESO'
                """).param("id", operacion).update();
    }

    private void auditarEstado(UUID reserva, String anterior, String nuevo, String accion) {
        UUID id = UUID.nameUUIDFromBytes(
                ("bitacora:" + accion + ":" + reserva).getBytes(StandardCharsets.UTF_8));
        jdbc.sql("""
                INSERT INTO bitacora(
                    id, usuario_id, entidad, entidad_id, campo,
                    valor_anterior, valor_nuevo, accion)
                VALUES (:id, :sistema, 'reserva', :reserva, 'estado',
                        :anterior, :nuevo, :accion)
                ON CONFLICT (id) DO NOTHING
                """).param("id", id).param("sistema", SISTEMA).param("reserva", reserva)
                .param("anterior", anterior).param("nuevo", nuevo)
                .param("accion", accion).update();
    }

    private static void exigirClave(String clave) {
        if (clave == null || clave.isBlank() || clave.length() > 160) {
            throw new ReglaNegocioException("Idempotency-Key es obligatorio");
        }
    }

    public record ResultadoWebhook(String estado) {
    }

    private record Preparacion(UUID transaccionId, UUID operacionId,
            BigDecimal importe, String moneda, String urlExistente,
            String claveProveedor) {
    }
    private record DatosReserva(BigDecimal total, String moneda, String estado) {
    }
    private record PagoCreado(UUID id, String referencia) {
    }
    private record PagoWebhook(UUID id, UUID reservaId, BigDecimal importe,
            String moneda, String estado) {
    }
    private record EventoRegistrado(UUID id, String estado) {
    }
    private record Confirmacion(String estado, UUID retencionId,
            String retencionEstado, OffsetDateTime expiraEn, UUID propiedadId) {
    }
    private record EventoStripe(String id, String checkout, String pagoProveedor, long secuencia,
            String estadoObjetivo, BigDecimal importe, String moneda,
            OffsetDateTime ocurrido) {
    }
}

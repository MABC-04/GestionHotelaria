package com.hotel.pms.persistencia;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hotel.pms.comun.ConflictoOperacionException;
import com.hotel.pms.comun.CredencialPublicaException;
import com.hotel.pms.comun.ReglaNegocioException;
import com.hotel.pms.comun.ResultadoIdempotenteNoRevelableException;
import com.hotel.pms.noshow.NoShowService;
import com.hotel.pms.notificacion.CanalCorreo;
import com.hotel.pms.notificacion.NotificacionesSmtpJob;
import com.hotel.pms.pago.OperacionesPagoJob;
import com.hotel.pms.pago.PagoPublicoService;
import com.hotel.pms.pago.ProveedorCheckout;
import com.hotel.pms.publico.ContratoPublicoDto.CompletarPreRegistro;
import com.hotel.pms.publico.ContratoPublicoDto.CrearReserva;
import com.hotel.pms.publico.ContratoPublicoDto.ReservaCreada;
import com.hotel.pms.publico.ContratoPublicoDto.SolicitudBusqueda;
import com.hotel.pms.publico.CredencialesPublicasService;
import com.hotel.pms.publico.PreRegistroPublicoService;
import com.hotel.pms.publico.ReservaPublicaService;
import com.hotel.pms.seguridad.UsuarioAutenticado;

/**
 * S5.2 sobre PostgreSQL real. Complementa las funciones de V10 probadas en
 * {@link PagosPublicosNoShowIT}: aquí se atraviesan los servicios Java, sus
 * transacciones cortas y las carreras de mayor riesgo.
 */
@DisplayName("S5.2: backend público, pagos, outbox y no-show")
@EnabledIf("postgresDisponible")
class S52BackendIT {
    private static final String URL = System.getenv("PMS_TEST_DB_URL");
    private static final String USUARIO = System.getenv("PMS_DB_USER");
    private static final String CLAVE = System.getenv("PMS_DB_PASSWORD");

    private static final UUID PROPIEDAD =
            UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID HUESPED =
            UUID.fromString("00000000-0000-0000-0000-000000000601");
    private static final UUID CANAL =
            UUID.fromString("00000000-0000-0000-0000-000000000501");
    private static final UUID POLITICA =
            UUID.fromString("00000000-0000-0000-0000-000000000302");
    private static final UUID TIPO =
            UUID.fromString("00000000-0000-0000-0000-000000000101");
    private static final UUID TARIFA =
            UUID.fromString("00000000-0000-0000-0000-000000000401");
    private static final UUID GERENTE =
            UUID.fromString("00000000-0000-0000-0000-000000000801");

    private static String esquema;
    private static boolean esquemaCreado;
    private static PGSimpleDataSource fuente;
    private static JdbcClient jdbc;
    private static TransactionTemplate tx;
    private static CredencialesPublicasService credenciales;
    private static ReservaPublicaService reservas;
    private static ProveedorFalso proveedor;
    private static PagoPublicoService pagos;

    static boolean postgresDisponible() {
        if (URL == null || !URL.startsWith("jdbc:postgresql://127.0.0.1:55432/")
                || USUARIO == null || USUARIO.isBlank() || CLAVE == null) {
            System.err.println("S5.2 exige PostgreSQL aislado en 127.0.0.1:55432");
            return false;
        }
        try (Connection ignored = DriverManager.getConnection(URL, USUARIO, CLAVE)) {
            return true;
        } catch (SQLException ex) {
            System.err.println("PostgreSQL S5.2 no disponible: " + ex.getMessage());
            return false;
        }
    }

    @BeforeAll
    static void preparar() throws SQLException {
        esquema = "pms_it_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        try (Connection admin = DriverManager.getConnection(URL, USUARIO, CLAVE);
                Statement sentencia = admin.createStatement()) {
            sentencia.execute("CREATE SCHEMA " + esquema);
            esquemaCreado = true;
        }
        fuente = new PGSimpleDataSource();
        fuente.setUrl(URL);
        fuente.setUser(USUARIO);
        fuente.setPassword(CLAVE);
        fuente.setCurrentSchema(esquema + ",public");
        Flyway.configure().dataSource(fuente).locations("classpath:db/migration")
                .schemas(esquema).defaultSchema(esquema).load().migrate();

        jdbc = JdbcClient.create(fuente);
        var gestor = new DataSourceTransactionManager(fuente);
        tx = new TransactionTemplate(gestor);
        credenciales = new CredencialesPublicasService(jdbc);
        reservas = new ReservaPublicaService(jdbc, credenciales);
        proveedor = new ProveedorFalso();
        pagos = new PagoPublicoService(
                jdbc, credenciales, proveedor, new ObjectMapper(), gestor);
    }

    @BeforeEach
    void prepararInventarioVendible() {
        proveedor.restablecer();
        jdbc.sql("""
                UPDATE propiedad
                   SET fecha_operativa = CURRENT_DATE,
                       hora_limite_llegada = TIME '00:00'
                 WHERE id = :id
                """).param("id", PROPIEDAD).update();
        jdbc.sql("""
                UPDATE tarifa SET activa = false
                 WHERE tipo_habitacion_id = :tipo
                """).param("tipo", TIPO).update();
        jdbc.sql("DELETE FROM precio_noche WHERE tarifa_id = :id")
                .param("id", TARIFA).update();
        jdbc.sql("""
                UPDATE tarifa
                   SET vigencia_inicio = CURRENT_DATE,
                       vigencia_fin = CURRENT_DATE + 365,
                       estancia_minima = 1, estancia_maxima = 0,
                       cierre_llegada_dias = 0, cierre_salida_dias = 0
                 WHERE id = :id
                """).param("id", TARIFA).update();
        jdbc.sql("""
                INSERT INTO precio_noche(
                    id, tarifa_id, fecha, monto, impuesto_porcentaje)
                SELECT md5(:tarifa || ':' || fecha::date)::uuid, :id,
                       fecha::date, 100.00, 12.00
                  FROM generate_series(
                      CURRENT_DATE, CURRENT_DATE + 365, interval '1 day') fecha
                """).param("tarifa", TARIFA.toString()).param("id", TARIFA).update();
        jdbc.sql("UPDATE tarifa SET activa = true WHERE id = :id")
                .param("id", TARIFA).update();
    }

    @AfterAll
    static void limpiar() {
        if (!esquemaCreado) {
            return;
        }
        try (Connection admin = DriverManager.getConnection(URL, USUARIO, CLAVE);
                Statement sentencia = admin.createStatement()) {
            sentencia.execute("DROP SCHEMA IF EXISTS " + esquema + " CASCADE");
        } catch (SQLException ex) {
            System.err.println("No se pudo limpiar " + esquema + ": " + ex.getMessage());
        }
    }

    @Test
    @DisplayName("motor público aplica restricciones, retiene sin exponer habitación y serializa reserva")
    void motorPublicoYReservaConcurrente() throws Exception {
        LocalDate entrada = LocalDate.now().plusDays(20);
        String tipo = codigoTipo();
        jdbc.sql("""
                UPDATE tarifa SET estancia_minima=2, estancia_maxima=3,
                    cierre_llegada_dias=5, cierre_salida_dias=5 WHERE id=:id
                """).param("id", TARIFA).update();

        assertTrue(reservas.disponibilidad(
                new SolicitudBusqueda(entrada, entrada.plusDays(1), 1, 0, tipo))
                .opciones().isEmpty());
        assertTrue(reservas.disponibilidad(
                new SolicitudBusqueda(entrada, entrada.plusDays(4), 1, 0, tipo))
                .opciones().isEmpty());
        var disponible = reservas.disponibilidad(
                new SolicitudBusqueda(entrada, entrada.plusDays(2), 1, 0, tipo));
        assertFalse(disponible.opciones().isEmpty());
        int libresAntes = disponible.opciones().stream()
                .mapToInt(opcion -> opcion.disponibles()).sum();
        assertTrue(disponible.opciones().stream().allMatch(opcion ->
                java.util.Arrays.stream(opcion.getClass().getRecordComponents())
                        .noneMatch(componente ->
                                componente.getName().equalsIgnoreCase("id")
                                || componente.getName().toLowerCase()
                                        .contains("habitacion"))));
        jdbc.sql("""
                UPDATE tarifa SET cierre_llegada_dias=25 WHERE id=:id
                """).param("id", TARIFA).update();
        assertTrue(reservas.disponibilidad(
                new SolicitudBusqueda(entrada, entrada.plusDays(2), 1, 0, tipo))
                .opciones().isEmpty());
        jdbc.sql("""
                UPDATE tarifa SET cierre_llegada_dias=5 WHERE id=:id
                """).param("id", TARIFA).update();

        var sesion = enTx(() -> reservas.crearSesion(
                new SolicitudBusqueda(entrada, entrada.plusDays(2), 1, 0, tipo)));
        assertEquals("ACTIVA", sesion.retencion().estado());
        assertNotNull(sesion.token());
        assertFalse(sesion.toString().toLowerCase().contains("habitacion"));
        int libresDespues = reservas.disponibilidad(
                new SolicitudBusqueda(entrada, entrada.plusDays(2), 1, 0, tipo))
                .opciones().stream().mapToInt(opcion -> opcion.disponibles()).sum();
        assertEquals(libresAntes - 1, libresDespues);

        CrearReserva solicitud = new CrearReserva(
                "Huésped web", "web@example.invalid", null, 1, 0, true, false);
        var ejecutor = Executors.newFixedThreadPool(2);
        try {
            Callable<Object> tarea = () -> {
                try {
                    return enTx(() -> reservas.crearReserva(
                            "Publico " + sesion.token(), "reserva-concurrente", solicitud));
                } catch (ResultadoIdempotenteNoRevelableException ex) {
                    return ex;
                }
            };
            List<Object> resultados = ejecutor.invokeAll(List.of(tarea, tarea)).stream()
                    .map(futuro -> {
                        try {
                            return futuro.get();
                        } catch (Exception ex) {
                            throw new AssertionError(ex);
                        }
                    }).toList();
            assertEquals(1, resultados.stream().filter(ReservaCreada.class::isInstance).count());
            assertEquals(1, resultados.stream()
                    .filter(ResultadoIdempotenteNoRevelableException.class::isInstance).count());
        } finally {
            ejecutor.shutdownNow();
        }
        assertEquals(1, entero("""
                SELECT count(*) FROM reserva r
                 JOIN retencion_inventario ri ON ri.reserva_id=r.id
                 JOIN credencial_publica c ON c.retencion_id=ri.id
                WHERE c.token_hash=:hash
                """, "hash", CredencialesPublicasService.hash(sesion.token())));
    }

    @Test
    @DisplayName("consentimiento obligatorio se valida y persiste separado de comunicaciones")
    void consentimientoPersistidoYValidado() {
        LocalDate entrada = LocalDate.now().plusDays(200);
        var sesion = enTx(() -> reservas.crearSesion(new SolicitudBusqueda(
                entrada, entrada.plusDays(2), 1, 0, codigoTipo())));
        String autorizacion = "Publico " + sesion.token();
        String correo = "consentimiento-" + UUID.randomUUID() + "@example.invalid";
        CrearReserva solicitud = new CrearReserva(
                "Huésped consentimiento", correo, null, 1, 0, true, true);
        ReservaCreada creada = enTx(() -> reservas.crearReserva(
                autorizacion, "consent-1", solicitud));
        UUID reserva = jdbc.sql("""
                SELECT reserva_id FROM credencial_publica WHERE token_hash=:hash
                """).param("hash", CredencialesPublicasService.hash(creada.credencialPago()))
                .query(UUID.class).single();

        var datos = jdbc.sql("""
                SELECT h.consentimiento_datos, h.fecha_consentimiento,
                       h.acepta_comunicaciones
                  FROM reserva r JOIN huesped h ON h.id=r.titular_id
                 WHERE r.id=:id
                """).param("id", reserva)
                .query((rs, fila) -> new Object[] {rs.getBoolean(1), rs.getObject(2),
                        rs.getBoolean(3)}).single();
        assertEquals(Boolean.TRUE, datos[0]);
        assertNotNull(datos[1]);
        assertEquals(Boolean.TRUE, datos[2]);

        assertThrows(ResultadoIdempotenteNoRevelableException.class, () -> enTx(() ->
                reservas.crearReserva(autorizacion, "consent-1", solicitud)));
        assertThrows(ConflictoOperacionException.class, () -> enTx(() ->
                reservas.crearReserva(autorizacion, "consent-1",
                        new CrearReserva("Huésped consentimiento", correo,
                                null, 1, 0, true, false))));

        String correoInvalido = "sin-consentimiento-" + UUID.randomUUID()
                + "@example.invalid";
        assertThrows(ReglaNegocioException.class, () -> enTx(() ->
                reservas.crearReserva(autorizacion, "consent-invalido",
                        new CrearReserva("Sin consentimiento", correoInvalido,
                                null, 1, 0, false, true))));
        assertEquals(0, entero("""
                SELECT count(*) FROM huesped WHERE lower(correo)=lower(:correo)
                """, "correo", correoInvalido));
    }

    @Test
    @DisplayName("webhook aprobado confirma una vez y rechazado no confirma")
    void pagosAprobadoRechazadoYDuplicado() {
        Pendiente aprobable = crearPendiente(40);
        pagos.checkout("Publico " + aprobable.credencialPago(), "checkout-aprobado");
        String referencia = referenciaPago(aprobable.reserva());
        String aprobado = evento("evt-aprobado", "checkout.session.completed",
                referencia, aprobable.total(), 100, "paid");

        assertEquals("APLICADO", pagos.webhook(aprobado, "valida").estado());
        assertEquals("CONFIRMADA", texto(
                "SELECT estado FROM reserva WHERE id=:id", "id", aprobable.reserva()));
        assertEquals(5, entero("""
                SELECT count(*) FROM notificacion_smtp_outbox WHERE reserva_id=:id
                """, "id", aprobable.reserva()));
        assertEquals("APLICADO", pagos.webhook(aprobado, "valida").estado());
        assertEquals(5, entero("""
                SELECT count(*) FROM notificacion_smtp_outbox WHERE reserva_id=:id
                """, "id", aprobable.reserva()));

        Pendiente rechazable = crearPendiente(50);
        pagos.checkout("Publico " + rechazable.credencialPago(), "checkout-rechazado");
        String rechazado = evento("evt-rechazado", "checkout.session.async_payment_failed",
                referenciaPago(rechazable.reserva()), rechazable.total(), 200, "unpaid");
        assertEquals("APLICADO", pagos.webhook(rechazado, "valida").estado());
        assertEquals("PENDIENTE", texto(
                "SELECT estado FROM reserva WHERE id=:id", "id", rechazable.reserva()));
        assertEquals("RECHAZADO", texto("""
                SELECT estado FROM transaccion_pago WHERE reserva_id=:id
                """, "id", rechazable.reserva()));
    }

    @Test
    @DisplayName("evento fuera de orden no confirma y pago tardío compensa sin reactivar")
    void fueraDeOrdenYTardio() {
        Pendiente fueraDeOrden = crearPendiente(60);
        pagos.checkout("Publico " + fueraDeOrden.credencialPago(), "checkout-orden");
        String referencia = referenciaPago(fueraDeOrden.reserva());
        pagos.webhook(evento("evt-rechazo-nuevo", "checkout.session.async_payment_failed",
                referencia, fueraDeOrden.total(), 400, "unpaid"), "valida");
        assertEquals("IGNORADO", pagos.webhook(evento(
                "evt-aprobado-viejo", "checkout.session.completed",
                referencia, fueraDeOrden.total(), 300, "paid"), "valida").estado());
        assertEquals("PENDIENTE", texto(
                "SELECT estado FROM reserva WHERE id=:id", "id", fueraDeOrden.reserva()));

        Pendiente tardio = crearPendiente(70);
        pagos.checkout("Publico " + tardio.credencialPago(), "checkout-tardio");
        expirarRetencion(tardio.reserva());
        String tardioJson = evento("evt-tardio", "checkout.session.completed",
                referenciaPago(tardio.reserva()), tardio.total(), 500, "paid");
        assertEquals("APLICADO", pagos.webhook(tardioJson, "valida").estado());
        assertEquals("EXPIRADA", texto(
                "SELECT estado FROM reserva WHERE id=:id", "id", tardio.reserva()));
        assertEquals(1, entero("""
                SELECT count(*) FROM operacion_pago op
                 JOIN transaccion_pago tp ON tp.id=op.transaccion_pago_id
                WHERE tp.reserva_id=:id AND op.tipo='REEMBOLSAR'
                """, "id", tardio.reserva()));
    }

    @Test
    @DisplayName("expiración y fallo externo dejan operaciones durables y reintentables")
    void expiracionYReintentoDurable() {
        Pendiente pendiente = crearPendiente(80);
        pagos.checkout("Publico " + pendiente.credencialPago(), "checkout-expira");
        expirarRetencion(pendiente.reserva());
        jdbc.sql("""
                UPDATE reserva SET estado='EXPIRADA' WHERE id=:id
                """).param("id", pendiente.reserva()).update();
        jdbc.sql("""
                INSERT INTO operacion_pago(
                    id, propiedad_id, transaccion_pago_id, tipo,
                    clave_idempotencia, payload_hash)
                SELECT gen_random_uuid(), propiedad_id, id, 'EXPIRAR_CHECKOUT',
                       'expirar-it:' || id, repeat('a', 64)
                  FROM transaccion_pago WHERE reserva_id=:id
                ON CONFLICT (propiedad_id, tipo, clave_idempotencia) DO NOTHING
                """).param("id", pendiente.reserva()).update();
        new OperacionesPagoJob(jdbc, proveedor,
                new DataSourceTransactionManager(fuente)).ejecutar();

        assertEquals("EXPIRADA", texto(
                "SELECT estado FROM reserva WHERE id=:id", "id", pendiente.reserva()));
        assertEquals("COMPLETADA", texto("""
                SELECT op.estado FROM operacion_pago op
                 JOIN transaccion_pago tp ON tp.id=op.transaccion_pago_id
                WHERE tp.reserva_id=:id AND op.tipo='EXPIRAR_CHECKOUT'
                """, "id", pendiente.reserva()));
        assertTrue(proveedor.expiraciones > 0);

        Pendiente incierto = crearPendiente(90);
        proveedor.fallarCreacion = true;
        assertThrows(ConflictoOperacionException.class, () ->
                pagos.checkout("Publico " + incierto.credencialPago(), "checkout-incierto"));
        assertEquals("FALLIDA", texto("""
                SELECT op.estado FROM operacion_pago op
                 JOIN transaccion_pago tp ON tp.id=op.transaccion_pago_id
                WHERE tp.reserva_id=:id AND op.tipo='CREAR_CHECKOUT'
                """, "id", incierto.reserva()));
        assertNotNull(texto("""
                SELECT op.ultimo_error FROM operacion_pago op
                 JOIN transaccion_pago tp ON tp.id=op.transaccion_pago_id
                WHERE tp.reserva_id=:id AND op.tipo='CREAR_CHECKOUT'
                """, "id", incierto.reserva()));
        jdbc.sql("""
                UPDATE operacion_pago SET proximo_intento_en=CURRENT_TIMESTAMP
                 WHERE transaccion_pago_id=(
                     SELECT id FROM transaccion_pago WHERE reserva_id=:id)
                   AND tipo='CREAR_CHECKOUT'
                """).param("id", incierto.reserva()).update();
        proveedor.fallarCreacion = false;
        new OperacionesPagoJob(jdbc, proveedor,
                new DataSourceTransactionManager(fuente)).ejecutar();
        assertEquals("COMPLETADA", texto("""
                SELECT op.estado FROM operacion_pago op
                 JOIN transaccion_pago tp ON tp.id=op.transaccion_pago_id
                WHERE tp.reserva_id=:id AND op.tipo='CREAR_CHECKOUT'
                """, "id", incierto.reserva()));
    }

    @Test
    @DisplayName("credenciales aíslan alcance, revocación y expiración; pre-registro es idempotente")
    void credencialesYPreRegistro() throws InterruptedException {
        Pendiente pendiente = crearPendiente(100);
        UUID reserva = pendiente.reserva();
        jdbc.sql("UPDATE reserva SET estado='CONFIRMADA' WHERE id=:id")
                .param("id", reserva).update();
        var emitida = enTx(() -> credenciales.emitir(PROPIEDAD, reserva, null,
                "PRE_REGISTRO", List.of("PRE_REGISTRO:LEER", "PRE_REGISTRO:ESCRIBIR"),
                OffsetDateTime.now(ZoneOffset.UTC).plusDays(1)));
        jdbc.sql("""
                INSERT INTO pre_registro(id,reserva_id,credencial_publica_id)
                VALUES (:id,:reserva,:credencial)
                """).param("id", UUID.randomUUID()).param("reserva", reserva)
                .param("credencial", emitida.id()).update();
        PreRegistroPublicoService servicio =
                new PreRegistroPublicoService(jdbc, credenciales);
        CompletarPreRegistro solicitud =
                new CompletarPreRegistro(LocalTime.of(16, 0), true, "2026-11");

        assertEquals("COMPLETADO", enTx(() -> servicio.completar(
                "Publico " + emitida.token(), "pre-1", solicitud)).estado());
        assertEquals("COMPLETADO", enTx(() -> servicio.completar(
                "Publico " + emitida.token(), "pre-1", solicitud)).estado());
        assertThrows(CredencialPublicaException.class, () -> enTx(() ->
                credenciales.validar("Publico " + emitida.token(),
                        "PAGO_RESERVA", "PAGO:CREAR")));

        jdbc.sql("UPDATE credencial_publica SET revocada_en=now() WHERE id=:id")
                .param("id", emitida.id()).update();
        assertThrows(CredencialPublicaException.class, () -> enTx(() ->
                servicio.consultar("Publico " + emitida.token())));

        var vencida = enTx(() -> credenciales.emitir(PROPIEDAD, reserva, null,
                "CONSULTA_RESERVA", List.of("RESERVA:LEER"),
                OffsetDateTime.now(ZoneOffset.UTC).plusSeconds(2)));
        Thread.sleep(2_100);
        assertThrows(CredencialPublicaException.class, () -> enTx(() ->
                credenciales.validar("Publico " + vencida.token(),
                        "CONSULTA_RESERVA", "RESERVA:LEER")));
    }

    private void expirarRetencion(UUID reserva) {
        jdbc.sql("""
                SELECT expirar_retenciones_habitacion(
                    habitacion_id, CURRENT_TIMESTAMP + interval '11 minutes')
                  FROM retencion_inventario WHERE reserva_id=:id
                """).param("id", reserva).query(Integer.class).single();
    }

    @Test
    @DisplayName("outbox deduplica, reintenta sin revertir reserva y no-show manual/automático es único")
    void outboxYNoShow() {
        Pendiente pendiente = crearPendiente(110);
        pagos.checkout("Publico " + pendiente.credencialPago(), "checkout-outbox");
        pagos.webhook(evento("evt-outbox", "checkout.session.completed",
                referenciaPago(pendiente.reserva()), pendiente.total(), 600, "paid"), "valida");
        assertEquals(5, entero("""
                SELECT count(*) FROM notificacion_smtp_outbox WHERE reserva_id=:id
                """, "id", pendiente.reserva()));

        CorreoFalso correo = new CorreoFalso();
        correo.fallar = true;
        NotificacionesSmtpJob job = new NotificacionesSmtpJob(
                jdbc, correo, credenciales, new DataSourceTransactionManager(fuente),
                "https://pms.invalid/pre-registro");
        job.enviarPendientes();
        assertEquals("CONFIRMADA", texto(
                "SELECT estado FROM reserva WHERE id=:id", "id", pendiente.reserva()));
        assertTrue(entero("""
                SELECT count(*) FROM notificacion_smtp_outbox
                 WHERE reserva_id=:id AND estado='FALLIDA'
                """, "id", pendiente.reserva()) > 0);
        jdbc.sql("""
                UPDATE notificacion_smtp_outbox
                   SET proximo_intento_en=CURRENT_TIMESTAMP
                 WHERE reserva_id=:id AND estado='FALLIDA'
                """).param("id", pendiente.reserva()).update();
        correo.fallar = false;
        job.enviarPendientes();
        assertTrue(entero("""
                SELECT count(*) FROM notificacion_smtp_outbox
                 WHERE reserva_id=:id AND estado='ENVIADA'
                """, "id", pendiente.reserva()) > 0);

        UUID manual = insertarConfirmada("MANU");
        NoShowService noShow = new NoShowService(jdbc);
        UsuarioAutenticado gerente = new UsuarioAutenticado(
                GERENTE, "gerente", List.of("RESERVA_MODIFICAR"));
        var primero = enTx(() -> noShow.registrarManual(manual, "no-show-manual", gerente));
        var repetido = enTx(() -> noShow.registrarManual(manual, "no-show-manual", gerente));
        assertEquals(primero.registradoEn(), repetido.registradoEn());
        assertEquals("NO_SHOW", texto(
                "SELECT estado FROM reserva WHERE id=:id", "id", manual));
        assertEquals(1, entero(
                "SELECT count(*) FROM registro_no_show WHERE reserva_id=:id", "id", manual));

        UUID automatico = insertarConfirmada("AUTO");
        assertTrue(enTx(noShow::registrarAutomaticos) >= 1);
        assertEquals("NO_SHOW", texto(
                "SELECT estado FROM reserva WHERE id=:id", "id", automatico));
    }

    private static Pendiente crearPendiente(int dias) {
        LocalDate entrada = LocalDate.now().plusDays(dias);
        var sesion = enTx(() -> reservas.crearSesion(new SolicitudBusqueda(
                entrada, entrada.plusDays(2), 1, 0, codigoTipo())));
        ReservaCreada creada = enTx(() -> reservas.crearReserva(
                "Publico " + sesion.token(), "reserva-" + dias,
                new CrearReserva("Huésped " + dias, "h" + dias + "@example.invalid",
                        null, 1, 0, true, false)));
        UUID reserva = jdbc.sql("""
                SELECT reserva_id FROM credencial_publica WHERE token_hash=:hash
                """).param("hash", CredencialesPublicasService.hash(creada.credencialPago()))
                .query(UUID.class).single();
        return new Pendiente(reserva, creada.credencialPago(), creada.total());
    }

    private static UUID insertarConfirmada(String prefijo) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO reserva(
                    id,propiedad_id,titular_id,canal_id,politica_cancelacion_id,
                    codigo_confirmacion,fecha_entrada,fecha_salida,adultos,ninos,
                    estado,descuento_porcentaje,total,hora_limite_llegada)
                VALUES (:id,:propiedad,:huesped,:canal,:politica,:codigo,
                        CURRENT_DATE,CURRENT_DATE+1,1,0,'CONFIRMADA',0,100,TIME '00:00')
                """).param("id", id).param("propiedad", PROPIEDAD).param("huesped", HUESPED)
                .param("canal", CANAL).param("politica", POLITICA)
                .param("codigo", (prefijo + id.toString().replace("-", ""))
                        .substring(0, 8).toUpperCase()).update();
        return id;
    }

    private static String evento(String id, String tipo, String checkout,
            BigDecimal importe, long secuencia, String estadoPago) {
        long centavos = importe.movePointRight(2).longValueExact();
        long ocurrido = Instant.now().getEpochSecond() - 10_000 + secuencia;
        return """
                {"id":"%s","type":"%s","created":%d,"livemode":false,
                 "data":{"object":{"id":"%s","payment_status":"%s",
                 "amount_total":%d,"currency":"usd","payment_intent":"pi_%s"}}}
                """.formatted(id, tipo, ocurrido,
                        checkout, estadoPago, centavos, id);
    }

    private static String referenciaPago(UUID reserva) {
        return texto("""
                SELECT referencia_checkout FROM transaccion_pago WHERE reserva_id=:id
                """, "id", reserva);
    }

    private static String codigoTipo() {
        return texto("SELECT codigo FROM tipo_habitacion WHERE id=:id", "id", TIPO);
    }

    private static <T> T enTx(java.util.function.Supplier<T> operacion) {
        return tx.execute(estado -> operacion.get());
    }

    private static int entero(String sql, Object... parametros) {
        var consulta = jdbc.sql(sql);
        for (int i = 0; i < parametros.length; i += 2) {
            consulta.param((String) parametros[i], parametros[i + 1]);
        }
        return consulta.query(Integer.class).single();
    }

    private static String texto(String sql, Object... parametros) {
        var consulta = jdbc.sql(sql);
        for (int i = 0; i < parametros.length; i += 2) {
            consulta.param((String) parametros[i], parametros[i + 1]);
        }
        return consulta.query(String.class).single();
    }

    private record Pendiente(UUID reserva, String credencialPago, BigDecimal total) {
    }

    private static final class ProveedorFalso implements ProveedorCheckout {
        boolean fallarCreacion;
        int expiraciones;

        void restablecer() {
            fallarCreacion = false;
            expiraciones = 0;
        }

        @Override
        public SesionCheckout crear(String clave, BigDecimal importe,
                String moneda, String referenciaInterna) {
            if (fallarCreacion) {
                throw new IllegalStateException("incertidumbre simulada");
            }
            String referencia = "cs_test_" + referenciaInterna.replace("-", "");
            return new SesionCheckout(
                    referencia, "https://checkout.invalid/" + referencia);
        }

        @Override
        public SesionCheckout consultar(String referencia) {
            return new SesionCheckout(
                    referencia, "https://checkout.invalid/" + referencia);
        }

        @Override
        public void expirar(String referencia) {
            expiraciones++;
        }

        @Override
        public void reembolsar(String clave, String referenciaPago,
                BigDecimal importe, String moneda) {
            // El webhook de reembolso sigue siendo la única confirmación.
        }

        @Override
        public void verificarFirma(String cuerpo, String firma) {
            if (!"valida".equals(firma)) {
                throw new CredencialPublicaException("Firma inválida");
            }
        }
    }

    private static final class CorreoFalso implements CanalCorreo {
        boolean fallar;

        @Override
        public void enviar(String destinatario, String asunto, String cuerpo) {
            if (fallar) {
                throw new IllegalStateException("SMTP temporal");
            }
        }
    }
}

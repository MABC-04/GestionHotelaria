package com.hotel.pms.reserva;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import com.hotel.pms.comun.ReglaNegocioException;
import com.hotel.pms.comun.AccesoDenegadoException;
import com.hotel.pms.comun.ConflictoEstadoReservaException;
import com.hotel.pms.comun.ConflictoOperacionException;
import com.hotel.pms.disponibilidad.DisponibilidadDto;
import com.hotel.pms.disponibilidad.DisponibilidadService;
import com.hotel.pms.inventario.InventarioService;
import com.hotel.pms.retencion.CrearRetencionRequest;
import com.hotel.pms.retencion.RetencionService;
import com.hotel.pms.seguridad.UsuarioAutenticado;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

/** Ciclo de reservas contra PostgreSQL 16, con esquema desechable. */
@DisplayName("Reservas en PostgreSQL real (Fase C, bloque C-01/C-02)")
@EnabledIf("postgresDisponible")
class ReservaIT {

    private static final String URL = entorno("PMS_TEST_DB_URL", "jdbc:postgresql://localhost:5432/postgres");
    private static final String USUARIO = entorno("PMS_DB_USER", "postgres");
    private static final String CLAVE = entorno("PMS_DB_PASSWORD", "postgres");

    private static final UUID HAB_101 = UUID.fromString("00000000-0000-0000-0000-000000000201");
    private static final UUID TITULAR = UUID.fromString("00000000-0000-0000-0000-000000000601");
    private static final UUID GERENTE = UUID.fromString("00000000-0000-0000-0000-000000000801");
    private static final UUID RECEPCION = UUID.fromString("00000000-0000-0000-0000-000000000802");
    private static final UUID SISTEMA = UUID.fromString("00000000-0000-0000-0000-000000000803");
    private static final ZoneId ZONA_PROPIEDAD = ZoneId.of("America/Guayaquil");

    private static final UsuarioAutenticado GERENTE_AUTH = new UsuarioAutenticado(GERENTE, "gerente", List.of(
            "RESERVA_CREAR", "RESERVA_MODIFICAR", "RESERVA_CANCELAR",
            "RESERVA_CONFIRMAR", "DESCUENTO_APROBAR"));
    private static final UsuarioAutenticado RECEPCION_AUTH = new UsuarioAutenticado(RECEPCION, "recepcion",
            List.of("RESERVA_CREAR", "RESERVA_MODIFICAR", "RESERVA_CANCELAR", "RESERVA_CONFIRMAR"));
    private static final UsuarioAutenticado SIN_CONFIRMAR = new UsuarioAutenticado(GERENTE, "sin-permiso",
            List.of("RESERVA_CREAR"));

    private static String esquema;
    private static boolean esquemaCreado;
    private static HikariDataSource pool;
    private static ReservaService servicio;
    private static DisponibilidadService disponibilidad;
    private static RetencionService retenciones;

    static boolean postgresDisponible() {
        try (Connection c = DriverManager.getConnection(URL, USUARIO, CLAVE)) {
            return true;
        } catch (SQLException e) {
            System.err.println("Sin PostgreSQL en " + URL + ": " + e.getMessage());
            return false;
        }
    }

    @BeforeAll
    static void prepararBaseDeDatos() {
        esquema = "pms_it_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        try (Connection admin = DriverManager.getConnection(URL, USUARIO, CLAVE);
                Statement s = admin.createStatement()) {
            s.execute("CREATE SCHEMA " + esquema);
            esquemaCreado = true;
        } catch (SQLException e) {
            Assumptions.assumeTrue(false, "PostgreSQL no disponible en " + URL + ": " + e.getMessage());
            return;
        }

        PGSimpleDataSource fuente = new PGSimpleDataSource();
        fuente.setUrl(URL);
        fuente.setUser(USUARIO);
        fuente.setPassword(CLAVE);
        fuente.setCurrentSchema(esquema + ",public");
        Flyway.configure()
                .dataSource(fuente)
                .locations("classpath:db/migration")
                .schemas(esquema)
                .defaultSchema(esquema)
                .load()
                .migrate();

        HikariConfig configuracion = new HikariConfig();
        configuracion.setDataSource(fuente);
        configuracion.setPoolName("pms-it-reserva");
        configuracion.setConnectionInitSql("SET search_path TO " + esquema + ", public");
        pool = new HikariDataSource(configuracion);

        JdbcClient jdbc = JdbcClient.create(pool);
        InventarioService inventario = new InventarioService(jdbc);
        disponibilidad = new DisponibilidadService(jdbc, inventario);
        retenciones = new RetencionService(jdbc);
        servicio = servicioConReloj(Instant.parse("2026-11-19T17:00:00Z"));
    }

    @AfterAll
    static void limpiar() {
        if (pool != null) {
            pool.close();
        }
        if (esquema == null || !esquemaCreado) {
            return;
        }
        try (Connection admin = DriverManager.getConnection(URL, USUARIO, CLAVE);
                Statement s = admin.createStatement()) {
            s.execute("DROP SCHEMA IF EXISTS " + esquema + " CASCADE");
        } catch (SQLException e) {
            System.err.println("No se pudo limpiar el esquema " + esquema + ": " + e.getMessage());
        }
    }

    @Test
    @DisplayName("Alta feliz: código de 8 caracteres, total desde precio_noche y bitácora")
    void altaFeliz() {
        UUID id = servicio.crear(solicitud(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 13),
                "TARJETA", BigDecimal.ZERO, null), GERENTE_AUTH);

        ReservaDetalleDto detalle = servicio.obtener(id);
        assertNotNull(detalle);
        assertEquals(8, detalle.codigoConfirmacion().length());
        assertEquals("PENDIENTE", detalle.estado());
        assertEquals(0, new BigDecimal("348.00").compareTo(detalle.total()));
        assertEquals("TARJETA", detalle.tipoGarantia());
        assertEquals(1, detalle.lineas().size());
        assertEquals("101", detalle.lineas().get(0).numero());
        assertEquals(1, contar("SELECT count(*) FROM bitacora WHERE entidad_id = ? AND accion = 'CREAR'", id));
    }

    @Test
    @DisplayName("la ficha enmascara pago, pre-registro y notificaciones según permiso")
    void estadosIntegracionEnmascarados() {
        UUID id = servicio.crear(solicitud(LocalDate.of(2026, 9, 10),
                LocalDate.of(2026, 9, 12), "TARJETA", BigDecimal.ZERO, null), GERENTE_AUTH);
        UUID propiedad = consultarUuid("SELECT propiedad_id FROM reserva WHERE id = ?", id);
        ejecutar("""
                INSERT INTO transaccion_pago(
                    id, propiedad_id, reserva_id, operacion_id, tipo_operacion,
                    identidad_idempotente, payload_hash, importe, moneda, estado)
                VALUES (?, ?, ?, ?, 'CREAR_CHECKOUT', ?, repeat('a', 64),
                        100.00, 'USD', 'PENDIENTE')
                """, UUID.randomUUID(), propiedad, id, UUID.randomUUID(), "pago-it-" + id);
        actualizarEstado(id, "CONFIRMADA");
        UUID credencial = UUID.randomUUID();
        ejecutar("""
                INSERT INTO credencial_publica(
                    id, propiedad_id, reserva_id, proposito, token_hash, alcance, expira_en)
                VALUES (?, ?, ?, 'PRE_REGISTRO', repeat('b', 64),
                        ARRAY['PRE_REGISTRO:LEER','PRE_REGISTRO:ESCRIBIR'],
                        now() + interval '1 day')
                """, credencial, propiedad, id);
        ejecutar("""
                INSERT INTO pre_registro(id, reserva_id, credencial_publica_id)
                VALUES (?, ?, ?)
                """, UUID.randomUUID(), id, credencial);
        ejecutar("""
                INSERT INTO notificacion_smtp_outbox(
                    id, reserva_id, tipo, plantilla, clave_deduplicacion,
                    programada_en, proximo_intento_en, estado)
                VALUES (?, ?, 'CONFIRMACION', 'confirmacion', ?, now(), now(), 'PENDIENTE')
                """, UUID.randomUUID(), id, "notif-it-" + id);

        UsuarioAutenticado operativo = new UsuarioAutenticado(GERENTE, "gerente",
                List.of("FOLIO_LEER", "ESTANCIA_LEER"));
        ReservaDetalleDto completo = servicio.obtener(id, operativo);
        assertEquals("PENDIENTE", completo.estadoPago());
        assertEquals("BORRADOR", completo.estadoPreRegistro());
        assertEquals("PENDIENTE", completo.estadoNotificaciones());

        UsuarioAutenticado minimo = new UsuarioAutenticado(GERENTE, "basico",
                List.of("RESERVA_CREAR"));
        ReservaDetalleDto restringido = servicio.obtener(id, minimo);
        assertNull(restringido.estadoPago());
        assertNull(restringido.estadoPreRegistro());
        assertNull(restringido.estadoNotificaciones());
    }

    @Test
    @DisplayName("D0.1: una retención incompatible revierte reserva, garantía, línea y bitácora")
    void altaEsAtomicaSiLaRetencionNoCoincide() {
        LocalDate entrada = LocalDate.of(2026, 11, 4);
        UUID retencion = retenciones.crear(
                new CrearRetencionRequest(UUID.randomUUID(), HAB_101, entrada, entrada.plusDays(2)),
                GERENTE_AUTH).retencion().id();
        CrearReservaRequest incompatible = new CrearReservaRequest(
                retencion, HAB_101, entrada, entrada.plusDays(3), TITULAR, null,
                2, 0, BigDecimal.ZERO, "TARJETA", null);
        long reservasAntes = contarSinParametro("SELECT count(*) FROM reserva");
        long garantiasAntes = contarSinParametro("SELECT count(*) FROM garantia");
        long lineasAntes = contarSinParametro("SELECT count(*) FROM reserva_habitacion");
        long bitacorasAntes = contarSinParametro("SELECT count(*) FROM bitacora");

        assertThrows(ConflictoOperacionException.class,
                () -> servicio.crear(incompatible, GERENTE_AUTH));

        assertEquals(reservasAntes, contarSinParametro("SELECT count(*) FROM reserva"));
        assertEquals(garantiasAntes, contarSinParametro("SELECT count(*) FROM garantia"));
        assertEquals(lineasAntes, contarSinParametro("SELECT count(*) FROM reserva_habitacion"));
        assertEquals(bitacorasAntes, contarSinParametro("SELECT count(*) FROM bitacora"));
    }

    @Test
    @DisplayName("Un segundo intento en las mismas fechas se rechaza como conflicto 409")
    void solapeRechazado() {
        LocalDate entrada = LocalDate.of(2026, 12, 20);
        LocalDate salida = LocalDate.of(2026, 12, 23);
        servicio.crear(solicitud(entrada, salida, "TARJETA", BigDecimal.ZERO, null), GERENTE_AUTH);

        var error = assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                () -> servicio.crear(
                        solicitud(entrada, salida, "TARJETA", BigDecimal.ZERO, null), GERENTE_AUTH));
        assertTrue(esSolapamiento(error), "PostgreSQL debe rechazar con 23P01");
    }

    @Test
    @DisplayName("RN-09: descuento mayor al 10 % sin aprobación se rechaza")
    void descuentoSinAprobacion() {
        BigDecimal descuento = new BigDecimal("15");
        assertThrows(ReglaNegocioException.class, () -> servicio.crear(
                solicitud(LocalDate.of(2026, 1, 10), LocalDate.of(2026, 1, 13), "TARJETA", descuento, null),
                GERENTE_AUTH));
    }

    @Test
    @DisplayName("RN-09: con aprobación suficiente del gerente el descuento se aplica")
    void descuentoAprobado() {
        BigDecimal descuento = new BigDecimal("15");
        CrearReservaRequest.AprobacionDescuento aprobacion =
                new CrearReservaRequest.AprobacionDescuento(GERENTE, descuento, "Tarifa corporativa");

        UUID id = servicio.crear(solicitud(LocalDate.of(2026, 2, 10), LocalDate.of(2026, 2, 13),
                "TARJETA", descuento, aprobacion), GERENTE_AUTH);

        assertEquals(0, new BigDecimal("295.80").compareTo(servicio.obtener(id).total()));
        assertEquals(1, contar("SELECT count(*) FROM aprobacion_descuento WHERE reserva_id = ?", id));
    }

    @Test
    @DisplayName("RN-06: SIN_GARANTIA fija la hora límite de llegada de la propiedad")
    void sinGarantiaFijaHoraLimite() {
        UUID id = servicio.crear(solicitud(LocalDate.of(2026, 3, 10), LocalDate.of(2026, 3, 13),
                "SIN_GARANTIA", BigDecimal.ZERO, null), GERENTE_AUTH);

        ReservaDetalleDto detalle = servicio.obtener(id);
        assertEquals(LocalTime.of(18, 0), detalle.horaLimiteLlegada());
        assertEquals("SIN_GARANTIA", detalle.tipoGarantia());
        assertEquals(Instant.parse("2026-03-10T23:00:00Z"),
                consultarOffset("SELECT hora_limite_liberacion FROM garantia WHERE reserva_id = ?", id).toInstant());
    }

    @Test
    @DisplayName("RN-06: al modificar la entrada se recalcula el límite exacto en la zona de la propiedad")
    void modificarRecalculaDeadlineSinGarantia() {
        UUID id = servicio.crear(solicitud(LocalDate.of(2026, 5, 10), LocalDate.of(2026, 5, 12),
                "SIN_GARANTIA", BigDecimal.ZERO, null), GERENTE_AUTH);

        servicio.modificar(id,
                new ModificarReservaRequest(LocalDate.of(2026, 5, 14), LocalDate.of(2026, 5, 16), HAB_101),
                GERENTE_AUTH);

        assertEquals(Instant.parse("2026-05-14T23:00:00Z"),
                consultarOffset("SELECT hora_limite_liberacion FROM garantia WHERE reserva_id = ?", id).toInstant());
    }

    @Test
    @DisplayName("Cancelar dentro del umbral aplica cargo de una noche y libera inventario")
    void cancelacionConCargo() {
        LocalDate entrada = LocalDate.of(2026, 11, 20);
        LocalDate salida = LocalDate.of(2026, 11, 23);
        UUID id = servicio.crear(solicitud(entrada, salida, "TARJETA", BigDecimal.ZERO, null), GERENTE_AUTH);

        CancelacionRespuestaDto respuesta = servicio.cancelar(
                id, new CancelarReservaRequest("Cambio de planes"), GERENTE_AUTH);

        assertEquals("CANCELADA", respuesta.estado());
        assertEquals(0, new BigDecimal("100.00").compareTo(respuesta.cargo()),
                "la política MODERADA cobra exactamente la primera noche");
        assertEquals(1, contar("SELECT count(*) FROM bitacora WHERE entidad_id = ? AND accion = 'CANCELAR'", id));

        DisponibilidadDto libre = disponibilidad.consultar(entrada, salida, null);
        assertEquals(4, libre.habitaciones().size(), "el inventario se libera al cancelar");
    }

    @Test
    @DisplayName("Modificar fechas recalcula el total y deja rastro en bitácora")
    void modificarRecalcula() {
        UUID id = servicio.crear(solicitud(LocalDate.of(2026, 4, 10), LocalDate.of(2026, 4, 12),
                "TARJETA", BigDecimal.ZERO, null), GERENTE_AUTH);

        ReservaDetalleDto detalle = servicio.modificar(id,
                new ModificarReservaRequest(LocalDate.of(2026, 4, 10), LocalDate.of(2026, 4, 13), HAB_101),
                GERENTE_AUTH);

        assertEquals(0, new BigDecimal("348.00").compareTo(detalle.total()));
        assertEquals(1, contar("SELECT count(*) FROM bitacora WHERE entidad_id = ? AND accion = 'MODIFICAR'", id));
    }

    @Test
    @DisplayName("V4: GERENTE y RECEPCION tienen RESERVA_CONFIRMAR; SISTEMA está inactivo y sin permisos")
    void permisosConfirmacionYActorSistema() {
        assertEquals(2, contarSinParametro("""
                SELECT count(*) FROM rol
                 WHERE nombre IN ('GERENTE', 'RECEPCION')
                   AND 'RESERVA_CONFIRMAR' = ANY(permisos)
                """));
        assertEquals(1, contarSinParametro("""
                SELECT count(*)
                  FROM usuario u JOIN rol r ON r.id = u.rol_id
                 WHERE u.id = '00000000-0000-0000-0000-000000000803'
                   AND NOT u.activo AND r.nombre = 'SISTEMA'
                   AND cardinality(r.permisos) = 0
                """));
    }

    @Test
    @DisplayName("C-01: TARJETA, DEPOSITO y EMPRESA autorizadas se confirman por roles habilitados")
    void confirmarGarantiasAutorizadas() {
        String[] garantias = {"TARJETA", "DEPOSITO", "EMPRESA"};
        UsuarioAutenticado[] actores = {GERENTE_AUTH, RECEPCION_AUTH, GERENTE_AUTH};
        for (int i = 0; i < garantias.length; i++) {
            LocalDate entrada = LocalDate.of(2026, 6, 10 + i * 3);
            UUID id = servicio.crear(solicitud(entrada, entrada.plusDays(2), garantias[i],
                    BigDecimal.ZERO, null), GERENTE_AUTH);

            ReservaDetalleDto confirmada = servicio.confirmar(id, actores[i]);

            assertEquals("CONFIRMADA", confirmada.estado());
            assertEquals(1, contar("SELECT count(*) FROM bitacora WHERE entidad_id = ? AND accion = 'CONFIRMAR'", id));
        }
    }

    @Test
    @DisplayName("C-01: confirmar una CONFIRMADA es idempotente y no duplica la bitácora")
    void confirmarEsIdempotente() {
        UUID id = servicio.crear(solicitud(LocalDate.of(2026, 6, 22), LocalDate.of(2026, 6, 24),
                "TARJETA", BigDecimal.ZERO, null), GERENTE_AUTH);

        servicio.confirmar(id, GERENTE_AUTH);
        ReservaDetalleDto segunda = servicio.confirmar(id, GERENTE_AUTH);

        assertEquals("CONFIRMADA", segunda.estado());
        assertEquals(1, contar("SELECT count(*) FROM bitacora WHERE entidad_id = ? AND accion = 'CONFIRMAR'", id));
    }

    @Test
    @DisplayName("D0.1: confirmar vencida conserva EXPIRADA pese a la excepción y no audita CONFIRMAR")
    void confirmarRetencionVencidaPersisteExpiracion() {
        UUID id = servicio.crear(solicitud(LocalDate.of(2026, 12, 27), LocalDate.of(2026, 12, 29),
                "TARJETA", BigDecimal.ZERO, null), GERENTE_AUTH);
        UUID retencion = consultarUuid(
                "SELECT id FROM retencion_inventario WHERE reserva_id = ?", id);
        envejecerRetencion(retencion);

        ConflictoEstadoReservaException error = assertThrows(
                ConflictoEstadoReservaException.class,
                () -> servicio.confirmar(id, GERENTE_AUTH));

        assertTrue(error.getMessage().contains("retención venció"));
        assertEquals("EXPIRADA", servicio.obtener(id).estado(),
                "noRollbackFor debe conservar la expiración decidida por PostgreSQL");
        assertEquals(0, contar(
                "SELECT count(*) FROM bitacora WHERE entidad_id = ? AND accion = 'CONFIRMAR'", id));
        assertEquals(1, contar(
                "SELECT count(*) FROM bitacora WHERE entidad_id = ? AND accion = 'EXPIRAR'", id),
                "la transición persistida a EXPIRADA debe quedar auditada una sola vez");
        assertEquals(0, contar(
                "SELECT count(*) FROM reserva_habitacion WHERE reserva_id = ? AND estado_activo", id));
    }

    @Test
    @DisplayName("C-01: sin permiso o SIN_GARANTIA no se confirma ni se escribe bitácora")
    void confirmarRechazaPermisoYGarantia() {
        UUID tarjeta = servicio.crear(solicitud(LocalDate.of(2026, 6, 25), LocalDate.of(2026, 6, 27),
                "TARJETA", BigDecimal.ZERO, null), GERENTE_AUTH);
        assertThrows(AccesoDenegadoException.class, () -> servicio.confirmar(tarjeta, SIN_CONFIRMAR));
        assertEquals("PENDIENTE", servicio.obtener(tarjeta).estado());

        UUID sinGarantia = servicio.crear(solicitud(LocalDate.of(2026, 6, 28), LocalDate.of(2026, 6, 30),
                "SIN_GARANTIA", BigDecimal.ZERO, null), GERENTE_AUTH);
        assertThrows(ConflictoEstadoReservaException.class,
                () -> servicio.confirmar(sinGarantia, GERENTE_AUTH));
        assertEquals("PENDIENTE", servicio.obtener(sinGarantia).estado());
        assertEquals(0, contar("SELECT count(*) FROM bitacora WHERE entidad_id = ? AND accion = 'CONFIRMAR'",
                sinGarantia));
    }

    @Test
    @DisplayName("C-01: estados distintos de PENDIENTE/CONFIRMADA se rechazan sin mutación")
    void confirmarRechazaEstadosInvalidos() {
        String[] estados = {"EN_CASA", "FINALIZADA", "NO_SHOW", "EXPIRADA", "CANCELADA"};
        for (int i = 0; i < estados.length; i++) {
            LocalDate entrada = LocalDate.of(2026, 7, 2 + i * 3);
            UUID id = servicio.crear(solicitud(entrada, entrada.plusDays(2), "TARJETA",
                    BigDecimal.ZERO, null), GERENTE_AUTH);
            actualizarEstado(id, estados[i]);

            assertThrows(ConflictoEstadoReservaException.class,
                    () -> servicio.confirmar(id, GERENTE_AUTH), estados[i]);
            assertEquals(estados[i], servicio.obtener(id).estado());
            assertEquals(0, contar(
                    "SELECT count(*) FROM bitacora WHERE entidad_id = ? AND accion = 'CONFIRMAR'", id));
        }
    }

    @Test
    @DisplayName("C-01: dos confirmaciones simultáneas dejan una sola transición y una sola bitácora")
    void confirmacionConcurrenteUnaSolaTransicion() throws Exception {
        UUID id = servicio.crear(solicitud(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 3),
                "TARJETA", BigDecimal.ZERO, null), GERENTE_AUTH);

        ExecutorService ejecutor = Executors.newFixedThreadPool(2);
        CountDownLatch listos = new CountDownLatch(2);
        CountDownLatch salida = new CountDownLatch(1);
        try {
            Callable<ReservaDetalleDto> tarea = () -> {
                listos.countDown();
                salida.await(10, TimeUnit.SECONDS);
                return servicio.confirmar(id, GERENTE_AUTH);
            };
            Future<ReservaDetalleDto> uno = ejecutor.submit(tarea);
            Future<ReservaDetalleDto> dos = ejecutor.submit(tarea);
            assertTrue(listos.await(10, TimeUnit.SECONDS), "los dos hilos deben quedar listos");
            salida.countDown();

            assertEquals("CONFIRMADA", uno.get(30, TimeUnit.SECONDS).estado());
            assertEquals("CONFIRMADA", dos.get(30, TimeUnit.SECONDS).estado());
            assertEquals(1, contar(
                    "SELECT count(*) FROM bitacora WHERE entidad_id = ? AND accion = 'CONFIRMAR'", id));
        } finally {
            ejecutor.shutdownNow();
        }
    }

    @Test
    @DisplayName("HU-19: una reserva anterior a la fecha operativa se rechaza al crear")
    void confirmarRechazaFueraDeVigencia() {
        assertThrows(ReglaNegocioException.class, () -> servicio.crear(
                solicitud(LocalDate.of(2026, 1, 2), LocalDate.of(2026, 1, 4),
                        "TARJETA", BigDecimal.ZERO, null),
                GERENTE_AUTH));
    }

    @Test
    @DisplayName("C-02/RN-06: antes no expira; en y después del límite expira una sola vez como SISTEMA")
    void expirarEnFronterasEIdempotencia() {
        // El job de RN-06 es global: no filtra por fecha, solo por estado,
        // tipo de garantía y vencimiento. La clase comparte un esquema para
        // ahorrar migraciones, así que las reservas SIN_GARANTIA pendientes de
        // otros métodos (marzo y mayo) entrarían en el lote y romperían los
        // conteos en función del orden de JUnit. Se retiran del alcance del job
        // pasándolas a CONFIRMADA, que el job ignora por no ser PENDIENTE y que
        // `modificar` sigue aceptando, de modo que sus propios tests conservan
        // sus aserciones. El filtro de fechas excluye las reservas de agosto que
        // crea este mismo método.
        ejecutarSinParametro("""
                UPDATE reserva r SET estado = 'CONFIRMADA'
                 WHERE r.estado = 'PENDIENTE'
                   AND r.fecha_entrada NOT BETWEEN DATE '2026-08-01' AND DATE '2026-08-31'
                   AND EXISTS (SELECT 1 FROM garantia g
                                WHERE g.reserva_id = r.id AND g.tipo = 'SIN_GARANTIA')
                """);
        ReservaService antes = servicioConReloj(Instant.parse("2026-08-10T22:59:59Z"));
        UUID primera = antes.crear(solicitud(LocalDate.of(2026, 8, 10), LocalDate.of(2026, 8, 12),
                "SIN_GARANTIA", BigDecimal.ZERO, null), GERENTE_AUTH);

        assertEquals(0, antes.expirarSinGarantiaVencidas());
        assertEquals("PENDIENTE", antes.obtener(primera).estado());

        ReservaService enLimite = servicioConReloj(Instant.parse("2026-08-10T23:00:00Z"));
        assertEquals(1, enLimite.expirarSinGarantiaVencidas());
        assertEquals("EXPIRADA", enLimite.obtener(primera).estado());
        assertEquals(0, enLimite.expirarSinGarantiaVencidas(), "la reejecución no repite la transición");
        assertEquals(1, contarBitacoraSistema(primera));

        UUID segunda = enLimite.crear(solicitud(LocalDate.of(2026, 8, 14), LocalDate.of(2026, 8, 16),
                "SIN_GARANTIA", BigDecimal.ZERO, null), GERENTE_AUTH);
        ReservaService despues = servicioConReloj(Instant.parse("2026-08-15T00:00:00Z"));
        assertEquals(1, despues.expirarSinGarantiaVencidas());
        assertEquals("EXPIRADA", despues.obtener(segunda).estado());
        assertEquals(1, contarBitacoraSistema(segunda));

        DisponibilidadDto libre = disponibilidad.consultar(
                LocalDate.of(2026, 8, 10), LocalDate.of(2026, 8, 12), null);
        assertEquals(4, libre.habitaciones().size(), "EXPIRADA libera el inventario");
    }

    @Test
    @DisplayName("Cancelar funciona desde CONFIRMADA y vuelve a liberar inventario")
    void cancelarConfirmada() {
        LocalDate entrada = LocalDate.of(2026, 9, 10);
        UUID id = servicio.crear(solicitud(entrada, entrada.plusDays(2), "TARJETA",
                BigDecimal.ZERO, null), GERENTE_AUTH);
        servicio.confirmar(id, GERENTE_AUTH);

        CancelacionRespuestaDto cancelada = servicio.cancelar(
                id, new CancelarReservaRequest("Solicitud del huésped"), RECEPCION_AUTH);

        assertEquals("CANCELADA", cancelada.estado());
        assertEquals(4, disponibilidad.consultar(entrada, entrada.plusDays(2), null).habitaciones().size());
    }

    @Test
    @DisplayName("Cancelar rechaza EN_CASA/FINALIZADA/NO_SHOW/EXPIRADA/CANCELADA sin mutación")
    void cancelarRechazaEstadosInvalidos() {
        String[] estados = {"EN_CASA", "FINALIZADA", "NO_SHOW", "EXPIRADA", "CANCELADA"};
        for (int i = 0; i < estados.length; i++) {
            LocalDate entrada = LocalDate.of(2026, 9, 14 + i * 3);
            UUID id = servicio.crear(solicitud(entrada, entrada.plusDays(2), "TARJETA",
                    BigDecimal.ZERO, null), GERENTE_AUTH);
            actualizarEstado(id, estados[i]);

            assertThrows(ConflictoEstadoReservaException.class,
                    () -> servicio.cancelar(id, new CancelarReservaRequest("No permitido"), GERENTE_AUTH),
                    estados[i]);
            assertEquals(estados[i], servicio.obtener(id).estado());
            assertEquals(0, contar("SELECT count(*) FROM bitacora WHERE entidad_id = ? AND accion = 'CANCELAR'", id));
            assertFalse(existeFechaCancelacion(id), "no debe registrar fecha de cancelación para " + estados[i]);
        }
    }

    @Test
    @DisplayName("RN-05: una tarifa NO_REEMBOLSABLE cobra el cien por ciento")
    void cancelacionNoReembolsable() {
        UUID id = servicio.crear(solicitud(LocalDate.of(2026, 10, 10), LocalDate.of(2026, 10, 13),
                "TARJETA", BigDecimal.ZERO, null), GERENTE_AUTH);
        ejecutar("UPDATE reserva SET politica_cancelacion_id = "
                + "'00000000-0000-0000-0000-000000000303' WHERE id = ?", id);

        CancelacionRespuestaDto respuesta = servicio.cancelar(
                id, new CancelarReservaRequest("Tarifa no reembolsable"), GERENTE_AUTH);

        assertEquals(0, new BigDecimal("348.00").compareTo(respuesta.cargo()));
    }

    // ---------------------------------------------------------------- ayudas

    private static CrearReservaRequest solicitud(LocalDate entrada, LocalDate salida, String garantia,
            BigDecimal descuento, CrearReservaRequest.AprobacionDescuento aprobacion) {
        UUID retencion = retenciones.crear(
                new CrearRetencionRequest(UUID.randomUUID(), HAB_101, entrada, salida),
                GERENTE_AUTH).retencion().id();
        return new CrearReservaRequest(retencion, HAB_101, entrada, salida, TITULAR, null,
                2, 0, descuento, garantia, aprobacion);
    }

    private static long contar(String sql, UUID id) {
        try (Connection c = pool.getConnection();
                var ps = c.prepareStatement(sql)) {
            ps.setObject(1, id);
            var rs = ps.executeQuery();
            rs.next();
            return rs.getLong(1);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static long contarSinParametro(String sql) {
        try (Connection c = pool.getConnection();
                var ps = c.prepareStatement(sql);
                var rs = ps.executeQuery()) {
            rs.next();
            return rs.getLong(1);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void ejecutar(String sql, Object... parametros) {
        try (Connection c = pool.getConnection();
                var ps = c.prepareStatement(sql)) {
            for (int i = 0; i < parametros.length; i++) {
                ps.setObject(i + 1, parametros[i]);
            }
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static long contarBitacoraSistema(UUID id) {
        try (Connection c = pool.getConnection();
                var ps = c.prepareStatement("""
                        SELECT count(*) FROM bitacora
                         WHERE entidad_id = ? AND accion = 'EXPIRAR' AND usuario_id = ?
                        """)) {
            ps.setObject(1, id);
            ps.setObject(2, SISTEMA);
            var rs = ps.executeQuery();
            rs.next();
            return rs.getLong(1);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static OffsetDateTime consultarOffset(String sql, UUID id) {
        try (Connection c = pool.getConnection();
                var ps = c.prepareStatement(sql)) {
            ps.setObject(1, id);
            var rs = ps.executeQuery();
            rs.next();
            return rs.getObject(1, OffsetDateTime.class);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static UUID consultarUuid(String sql, UUID id) {
        try (Connection c = pool.getConnection();
                var ps = c.prepareStatement(sql)) {
            ps.setObject(1, id);
            var rs = ps.executeQuery();
            rs.next();
            return rs.getObject(1, UUID.class);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void envejecerRetencion(UUID id) {
        try (Connection c = pool.getConnection();
                Statement sentencia = c.createStatement()) {
            sentencia.execute("ALTER TABLE retencion_inventario DISABLE TRIGGER USER");
            try (var ps = c.prepareStatement("""
                    UPDATE retencion_inventario
                       SET creada_en = now() - interval '11 minutes',
                           expira_en = now() - interval '1 minute'
                     WHERE id = ?
                    """)) {
                ps.setObject(1, id);
                assertEquals(1, ps.executeUpdate());
            } finally {
                sentencia.execute("ALTER TABLE retencion_inventario ENABLE TRIGGER USER");
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void actualizarEstado(UUID id, String estado) {
        try (Connection c = pool.getConnection()) {
            try (var consumo = c.prepareStatement("""
                    SELECT consumir_retencion(
                        (SELECT id FROM retencion_inventario WHERE reserva_id = ?),
                        ?)
                    """)) {
                consumo.setObject(1, id);
                consumo.setObject(2, id);
                consumo.execute();
            }
            if ("NO_SHOW".equals(estado)) {
                c.setAutoCommit(false);
                UUID propiedad;
                LocalDate fechaOperativa;
                LocalDate entrada;
                try (var datos = c.prepareStatement("""
                        SELECT p.id, p.fecha_operativa, r.fecha_entrada
                          FROM reserva r JOIN propiedad p ON p.id=r.propiedad_id
                         WHERE r.id=?
                        """)) {
                    datos.setObject(1, id);
                    var rs = datos.executeQuery();
                    rs.next();
                    propiedad = rs.getObject(1, UUID.class);
                    fechaOperativa = rs.getObject(2, LocalDate.class);
                    entrada = rs.getObject(3, LocalDate.class);
                }
                try (var confirmar = c.prepareStatement(
                            "UPDATE reserva SET estado='CONFIRMADA' WHERE id=?");
                        var ajustarFecha = c.prepareStatement(
                            "UPDATE propiedad SET fecha_operativa=? WHERE id=?");
                        var noShow = c.prepareStatement("""
                            SELECT id FROM registrar_no_show(
                                gen_random_uuid(), ?, gen_random_uuid(),
                                repeat('a', 64), 'MANUAL',
                                '00000000-0000-0000-0000-000000000801'::uuid)
                            """)) {
                    confirmar.setObject(1, id);
                    confirmar.executeUpdate();
                    ajustarFecha.setObject(1, entrada);
                    ajustarFecha.setObject(2, propiedad);
                    ajustarFecha.executeUpdate();
                    noShow.setObject(1, id);
                    noShow.execute();
                    ajustarFecha.setObject(1, fechaOperativa);
                    ajustarFecha.setObject(2, propiedad);
                    ajustarFecha.executeUpdate();
                    c.commit();
                }
                return;
            }
            try (var ps = c.prepareStatement("UPDATE reserva SET estado = ? WHERE id = ?")) {
                ps.setString(1, estado);
                ps.setObject(2, id);
                assertEquals(1, ps.executeUpdate());
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean existeFechaCancelacion(UUID id) {
        try (Connection c = pool.getConnection();
                var ps = c.prepareStatement("SELECT fecha_cancelacion IS NOT NULL FROM reserva WHERE id = ?")) {
            ps.setObject(1, id);
            var rs = ps.executeQuery();
            rs.next();
            return rs.getBoolean(1);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void ejecutar(String sql, UUID id) {
        try (Connection c = pool.getConnection();
                var ps = c.prepareStatement(sql)) {
            ps.setObject(1, id);
            assertEquals(1, ps.executeUpdate());
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void ejecutarSinParametro(String sql) {
        try (Connection c = pool.getConnection();
                var ps = c.prepareStatement(sql)) {
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ReservaService servicioConReloj(Instant instante) {
        JdbcClient jdbc = JdbcClient.create(pool);
        ReservaService objetivo = new ReservaService(jdbc, new InventarioService(jdbc),
                Clock.fixed(instante, ZONA_PROPIEDAD));
        TransactionInterceptor transacciones = new TransactionInterceptor(
                new DataSourceTransactionManager(pool), new AnnotationTransactionAttributeSource());
        ProxyFactory fabrica = new ProxyFactory(objetivo);
        fabrica.addAdvice(transacciones);
        return (ReservaService) fabrica.getProxy();
    }

    private static boolean esSolapamiento(Throwable error) {
        for (Throwable actual = error; actual != null; actual = actual.getCause()) {
            if (actual instanceof SQLException sql && "23P01".equals(sql.getSQLState())) {
                return true;
            }
        }
        return false;
    }

    private static String entorno(String nombre, String porDefecto) {
        String valor = System.getenv(nombre);
        return valor == null || valor.isBlank() ? porDefecto : valor;
    }
}

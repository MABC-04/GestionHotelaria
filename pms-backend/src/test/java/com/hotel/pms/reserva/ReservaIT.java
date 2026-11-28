package com.hotel.pms.reserva;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
import java.util.List;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.hotel.pms.comun.ReglaNegocioException;
import com.hotel.pms.disponibilidad.DisponibilidadDto;
import com.hotel.pms.disponibilidad.DisponibilidadService;
import com.hotel.pms.inventario.InventarioService;
import com.hotel.pms.seguridad.UsuarioAutenticado;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

/** Ciclo de reservas contra PostgreSQL 16, con esquema desechable. */
@DisplayName("Reservas en PostgreSQL real (Fase B)")
@EnabledIf("postgresDisponible")
class ReservaIT {

    private static final String URL = entorno("PMS_TEST_DB_URL", "jdbc:postgresql://localhost:5432/postgres");
    private static final String USUARIO = entorno("PMS_DB_USER", "postgres");
    private static final String CLAVE = entorno("PMS_DB_PASSWORD", "postgres");

    private static final UUID HAB_101 = UUID.fromString("00000000-0000-0000-0000-000000000201");
    private static final UUID TITULAR = UUID.fromString("00000000-0000-0000-0000-000000000601");
    private static final UUID GERENTE = UUID.fromString("00000000-0000-0000-0000-000000000801");

    private static final UsuarioAutenticado GERENTE_AUTH = new UsuarioAutenticado(GERENTE, "gerente", List.of(
            "RESERVA_CREAR", "RESERVA_MODIFICAR", "RESERVA_CANCELAR", "DESCUENTO_APROBAR"));

    private static String esquema;
    private static boolean esquemaCreado;
    private static HikariDataSource pool;
    private static ReservaService servicio;
    private static DisponibilidadService disponibilidad;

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
        servicio = new ReservaService(jdbc, inventario);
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
    @DisplayName("Un segundo intento en las mismas fechas se rechaza como conflicto 409")
    void solapeRechazado() {
        LocalDate entrada = LocalDate.of(2026, 12, 20);
        LocalDate salida = LocalDate.of(2026, 12, 23);
        servicio.crear(solicitud(entrada, salida, "TARJETA", BigDecimal.ZERO, null), GERENTE_AUTH);

        var error = assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                () -> servicio.crear(solicitud(entrada, salida, "TARJETA", BigDecimal.ZERO, null), GERENTE_AUTH));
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
        assertTrue(respuesta.cargo().compareTo(BigDecimal.ZERO) > 0, "la política MODERADA cobra una noche");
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

    // ---------------------------------------------------------------- ayudas

    private static CrearReservaRequest solicitud(LocalDate entrada, LocalDate salida, String garantia,
            BigDecimal descuento, CrearReservaRequest.AprobacionDescuento aprobacion) {
        return new CrearReservaRequest(HAB_101, entrada, salida, TITULAR, null, 2, 0, descuento, garantia,
                aprobacion);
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

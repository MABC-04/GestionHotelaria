package com.hotel.pms.disponibilidad;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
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

import com.hotel.pms.comun.RangoInvalidoException;
import com.hotel.pms.disponibilidad.DisponibilidadDto;
import com.hotel.pms.disponibilidad.DisponibilidadService;
import com.hotel.pms.disponibilidad.HabitacionDisponibleDto;
import com.hotel.pms.inventario.InventarioService;
import com.hotel.pms.tablero.TableroDto;
import com.hotel.pms.tablero.TableroService;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

/**
 * Disponibilidad y tablero contra PostgreSQL 16, con esquema desechable.
 *
 * <p>Cubre los cuatro casos del criterio de done de la Fase A: solapamiento,
 * fechas contiguas, tipo sin precio y rango inválido, además del total a tres
 * noches y del resumen operativo.</p>
 */
@DisplayName("Disponibilidad en PostgreSQL real (Fase A)")
@EnabledIf("postgresDisponible")
class DisponibilidadIT {

    private static final String URL = entorno("PMS_TEST_DB_URL", "jdbc:postgresql://localhost:5432/postgres");
    private static final String USUARIO = entorno("PMS_DB_USER", "postgres");
    private static final String CLAVE = entorno("PMS_DB_PASSWORD", "postgres");

    private static final String PROPIEDAD = "00000000-0000-0000-0000-000000000001";
    private static final String TIPO_DOBLE = "00000000-0000-0000-0000-000000000101";
    private static final String HAB_101 = "00000000-0000-0000-0000-000000000201";
    private static final String POLITICA = "00000000-0000-0000-0000-000000000302";
    private static final String TARIFA_DOBLE = "00000000-0000-0000-0000-000000000401";
    private static final String CANAL = "00000000-0000-0000-0000-000000000501";
    private static final String HUESPED = "00000000-0000-0000-0000-000000000601";

    private static String esquema;
    private static boolean esquemaCreado;
    private static HikariDataSource pool;
    private static DisponibilidadService disponibilidad;
    private static TableroService tablero;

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
            Assumptions.assumeTrue(false,
                    "PostgreSQL no disponible en " + URL + " (" + e.getMessage() + ")");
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
        configuracion.setPoolName("pms-it-disponibilidad");
        configuracion.setConnectionInitSql("SET search_path TO " + esquema + ", public");
        pool = new HikariDataSource(configuracion);

        JdbcClient jdbc = JdbcClient.create(pool);
        InventarioService inventario = new InventarioService(jdbc);
        disponibilidad = new DisponibilidadService(jdbc, inventario);
        tablero = new TableroService(jdbc);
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

    // ---------------------------------------------------------------- pruebas

    @Test
    @DisplayName("Tres noches: cuatro habitaciones libres con subtotal, impuestos y total correctos")
    void totalCorrectoTresNoches() {
        DisponibilidadDto respuesta = disponibilidad.consultar(
                LocalDate.of(2026, 5, 10), LocalDate.of(2026, 5, 13), null);

        assertEquals(4, respuesta.habitaciones().size());
        assertEquals(3, respuesta.noches());
        assertEquals("USD", respuesta.moneda());

        HabitacionDisponibleDto doble = porNumero(respuesta, "101");
        assertEquals("DOBLE", doble.tipoCodigo());
        assertEquals("TAR-DOBLE-2026", doble.tarifaCodigo());
        assertEquals(0, new BigDecimal("300.00").compareTo(doble.subtotal()));
        assertEquals(0, new BigDecimal("48.00").compareTo(doble.impuestos()));
        assertEquals(0, new BigDecimal("348.00").compareTo(doble.total()));
        assertEquals(3, doble.preciosPorNoche().size());
        assertFalse(doble.sinPrecio());
        assertTrue(doble.estanciaValida());

        HabitacionDisponibleDto suite = porNumero(respuesta, "201");
        assertEquals(0, new BigDecimal("450.00").compareTo(suite.subtotal()));
        assertEquals(0, new BigDecimal("72.00").compareTo(suite.impuestos()));
        assertEquals(0, new BigDecimal("522.00").compareTo(suite.total()));
    }

    @Test
    @DisplayName("Una línea activa solapada excluye la habitación del resultado")
    void solapamientoExcluyeHabitacion() throws SQLException {
        reservar(HAB_101, TIPO_DOBLE, TARIFA_DOBLE, "2026-06-10", "2026-06-13");

        DisponibilidadDto respuesta = disponibilidad.consultar(
                LocalDate.of(2026, 6, 10), LocalDate.of(2026, 6, 13), null);

        assertEquals(3, respuesta.habitaciones().size());
        assertTrue(respuesta.habitaciones().stream().noneMatch(h -> "101".equals(h.numero())));
    }

    @Test
    @DisplayName("El día de salida se puede reutilizar como día de entrada")
    void fechasContiguasNoBloquean() throws SQLException {
        reservar(HAB_101, TIPO_DOBLE, TARIFA_DOBLE, "2026-07-08", "2026-07-10");

        DisponibilidadDto respuesta = disponibilidad.consultar(
                LocalDate.of(2026, 7, 10), LocalDate.of(2026, 7, 13), null);

        assertEquals(4, respuesta.habitaciones().size());
        assertTrue(porNumero(respuesta, "101").total().compareTo(BigDecimal.ZERO) > 0);
    }

    @Test
    @DisplayName("D0.1: disponibilidad excluye ACTIVA vigente y recupera la habitación tras expiry efectivo")
    void retencionVigenteYExpirada() throws SQLException {
        UUID retencion = UUID.randomUUID();
        try (Connection c = pool.getConnection();
                PreparedStatement ps = c.prepareStatement(
                        "SELECT crear_retencion(?, ?::uuid, ?::uuid, NULL, DATE '2026-12-25',"
                                + " DATE '2026-12-27', ?)")) {
            ps.setObject(1, retencion);
            ps.setString(2, HAB_101);
            ps.setString(3, TIPO_DOBLE);
            ps.setString(4, "disponibilidad-" + retencion);
            ps.execute();
        }

        DisponibilidadDto retenida = disponibilidad.consultar(
                LocalDate.of(2026, 12, 25), LocalDate.of(2026, 12, 27), null);
        assertEquals(3, retenida.habitaciones().size());
        assertTrue(retenida.habitaciones().stream().noneMatch(h -> "101".equals(h.numero())));

        try (Connection c = pool.getConnection();
                Statement sentencia = c.createStatement()) {
            sentencia.execute("ALTER TABLE retencion_inventario DISABLE TRIGGER USER");
            try (PreparedStatement ps = c.prepareStatement("""
                    UPDATE retencion_inventario
                       SET creada_en = now() - interval '11 minutes',
                           expira_en = now() - interval '1 minute'
                     WHERE id = ?
                    """)) {
                ps.setObject(1, retencion);
                assertEquals(1, ps.executeUpdate());
            } finally {
                sentencia.execute("ALTER TABLE retencion_inventario ENABLE TRIGGER USER");
            }
        }

        DisponibilidadDto expirada = disponibilidad.consultar(
                LocalDate.of(2026, 12, 25), LocalDate.of(2026, 12, 27), null);
        assertEquals(4, expirada.habitaciones().size());
        assertEquals("101", porNumero(expirada, "101").numero());
    }

    @Test
    @DisplayName("RN-04: un tipo sin precio_noche se declara sinPrecio en lugar de inventar importes")
    void tipoSinPrecioDeclaraSinPrecio() throws SQLException {
        UUID tipo = UUID.randomUUID();
        ejecutar("""
                INSERT INTO tipo_habitacion (id, propiedad_id, codigo, nombre, capacidad_adultos)
                VALUES (?, ?, 'SINPRECIO', 'Tipo sin precio', 2)
                """, ps -> {
            ps.setObject(1, tipo);
            ps.setObject(2, UUID.fromString(PROPIEDAD));
        });
        ejecutar("""
                INSERT INTO habitacion (id, propiedad_id, tipo_habitacion_id, numero, piso)
                VALUES (?, ?, ?, '999', 9)
                """, ps -> {
            ps.setObject(1, UUID.randomUUID());
            ps.setObject(2, UUID.fromString(PROPIEDAD));
            ps.setObject(3, tipo);
        });
        ejecutar("""
                INSERT INTO tarifa (id, tipo_habitacion_id, politica_cancelacion_id, codigo, nombre,
                                    plan, vigencia_inicio, vigencia_fin)
                VALUES (?, ?, ?, 'TAR-SIN-PRECIO', 'Sin precio', 'SOLO_HABITACION',
                        DATE '2026-01-01', DATE '2026-12-31')
                """, ps -> {
            ps.setObject(1, UUID.randomUUID());
            ps.setObject(2, tipo);
            ps.setObject(3, UUID.fromString(POLITICA));
        });

        DisponibilidadDto respuesta = disponibilidad.consultar(
                LocalDate.of(2026, 8, 10), LocalDate.of(2026, 8, 13), "SINPRECIO");

        assertEquals(1, respuesta.habitaciones().size());
        HabitacionDisponibleDto habitacion = respuesta.habitaciones().get(0);
        assertTrue(habitacion.sinPrecio());
        assertEquals("TAR-SIN-PRECIO", habitacion.tarifaCodigo());
        assertEquals(List.of(LocalDate.of(2026, 8, 10), LocalDate.of(2026, 8, 11), LocalDate.of(2026, 8, 12)),
                habitacion.nochesSinPrecio());
        assertNull(habitacion.total());
        assertNull(habitacion.subtotal());

        // El esquema es compartido por todos los tests de la clase: se retira
        // este tipo de prueba para no alterar los conteos de los demás casos.
        ejecutar("DELETE FROM tarifa WHERE codigo = 'TAR-SIN-PRECIO'", ps -> { });
        ejecutar("DELETE FROM habitacion WHERE numero = '999'", ps -> { });
        ejecutar("DELETE FROM tipo_habitacion WHERE id = ?", ps -> ps.setObject(1, tipo));
    }

    @Test
    @DisplayName("Un rango inválido se rechaza antes de consultar la base")
    void rangoInvalido() {
        assertThrows(RangoInvalidoException.class, () -> disponibilidad.consultar(
                LocalDate.of(2026, 9, 13), LocalDate.of(2026, 9, 10), null));
    }

    @Test
    @DisplayName("El tablero refleja ocupación, limpieza, llegadas y salidas")
    void tableroReflejaOperacion() throws SQLException {
        TableroDto sinReservas = tablero.resumen(LocalDate.of(2026, 10, 14));
        long totales = sinReservas.habitacionesTotales();
        assertTrue(totales >= 4, "el seed del esquema tiene al menos 4 habitaciones");
        assertEquals(0, sinReservas.ocupadas());
        assertEquals(totales, sinReservas.libres());
        assertEquals(0, new BigDecimal("0.0").compareTo(sinReservas.porcentajeOcupacion()));
        assertEquals(totales, sinReservas.porEstadoLimpieza().values().stream().mapToLong(Long::longValue).sum());
        assertTrue(sinReservas.porEstadoLimpieza().get("LIMPIA") >= 3L);
        assertEquals(1L, sinReservas.porEstadoLimpieza().get("INSPECCIONADA"));

        reservar(HAB_101, TIPO_DOBLE, TARIFA_DOBLE, "2026-10-15", "2026-10-18");
        TableroDto conReservas = tablero.resumen(LocalDate.of(2026, 10, 15));
        assertEquals(1, conReservas.ocupadas());
        assertEquals(totales - 1, conReservas.libres());
        assertEquals(1, conReservas.llegadas().size());
        assertEquals("101", conReservas.llegadas().get(0).habitaciones());
        assertEquals(0, conReservas.salidas().size());
    }

    // ---------------------------------------------------------------- ayudas

    private static HabitacionDisponibleDto porNumero(DisponibilidadDto respuesta, String numero) {
        return respuesta.habitaciones().stream()
                .filter(h -> numero.equals(h.numero()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No hay habitación " + numero));
    }

    private static void reservar(String habitacion, String tipo, String tarifa, String entrada, String salida)
            throws SQLException {
        UUID id = UUID.randomUUID();
        ejecutar("""
                INSERT INTO reserva (id, propiedad_id, titular_id, canal_id, politica_cancelacion_id,
                                     codigo_confirmacion, fecha_entrada, fecha_salida, adultos,
                                     estado, total)
                VALUES (?, ?, ?, ?, ?, ?, ?::date, ?::date, 2, 'CONFIRMADA', 0)
                """, ps -> {
            ps.setObject(1, id);
            ps.setObject(2, UUID.fromString(PROPIEDAD));
            ps.setObject(3, UUID.fromString(HUESPED));
            ps.setObject(4, UUID.fromString(CANAL));
            ps.setObject(5, UUID.fromString(POLITICA));
            ps.setString(6, UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase());
            ps.setString(7, entrada);
            ps.setString(8, salida);
        });
        ejecutar("""
                INSERT INTO reserva_habitacion (id, reserva_id, habitacion_id, tipo_habitacion_id,
                                                tarifa_id, fecha_entrada, fecha_salida, precio_total)
                VALUES (?, ?, ?, ?, ?, ?::date, ?::date, 0)
                """, ps -> {
            ps.setObject(1, UUID.randomUUID());
            ps.setObject(2, id);
            ps.setObject(3, UUID.fromString(habitacion));
            ps.setObject(4, UUID.fromString(tipo));
            ps.setObject(5, UUID.fromString(tarifa));
            ps.setString(6, entrada);
            ps.setString(7, salida);
        });
    }

    @FunctionalInterface
    private interface Configuracion {
        void configurar(PreparedStatement ps) throws SQLException;
    }

    private static void ejecutar(String sql, Configuracion configuracion) throws SQLException {
        try (Connection c = pool.getConnection();
                PreparedStatement ps = c.prepareStatement(sql)) {
            configuracion.configurar(ps);
            ps.executeUpdate();
        }
    }

    private static String entorno(String nombre, String porDefecto) {
        String valor = System.getenv(nombre);
        return valor == null || valor.isBlank() ? porDefecto : valor;
    }
}

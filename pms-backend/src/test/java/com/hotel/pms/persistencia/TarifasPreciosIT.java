package com.hotel.pms.persistencia;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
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

@DisplayName("D0.2/HU-18: tarifas y precios en PostgreSQL")
@EnabledIf("postgresDisponible")
class TarifasPreciosIT {

    private static final String URL = entorno("PMS_TEST_DB_URL", "jdbc:postgresql://localhost:5432/postgres");
    private static final String USUARIO = entorno("PMS_DB_USER", "postgres");
    private static final String CLAVE = entorno("PMS_DB_PASSWORD", "postgres");

    private static final UUID TIPO = uuid("00000000-0000-0000-0000-000000000101");
    private static final UUID POLITICA = uuid("00000000-0000-0000-0000-000000000302");
    private static final UUID TARIFA_LEGADA = uuid("10000000-0000-0000-0000-000000000001");
    private static final UUID PRECIO_LEGADO = uuid("10000000-0000-0000-0000-000000000002");

    private static String esquema;
    private static boolean esquemaCreado;
    private static PGSimpleDataSource fuente;

    static boolean postgresDisponible() {
        try (Connection ignored = DriverManager.getConnection(URL, USUARIO, CLAVE)) {
            return true;
        } catch (SQLException e) {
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
        } catch (SQLException e) {
            Assumptions.assumeTrue(false, "No se pudo crear el esquema IT: " + e.getMessage());
        }

        fuente = new PGSimpleDataSource();
        fuente.setUrl(URL);
        fuente.setUser(USUARIO);
        fuente.setPassword(CLAVE);
        fuente.setCurrentSchema(esquema + ",public");

        migrar("7");
        insertarTarifa(TARIFA_LEGADA, "LEGADO-CERO", "MEDIA_PENSION",
                "2050-01-01", "2050-12-31", false);
        ejecutar("""
                INSERT INTO precio_noche(id, tarifa_id, fecha, monto, impuesto_porcentaje)
                VALUES (?, ?, DATE '2050-06-01', 0, 0)
                """, PRECIO_LEGADO, TARIFA_LEGADA);
        migrar(null);
    }

    @AfterAll
    static void limpiar() {
        if (!esquemaCreado) {
            return;
        }
        try (Connection admin = DriverManager.getConnection(URL, USUARIO, CLAVE);
                Statement sentencia = admin.createStatement()) {
            sentencia.execute("DROP SCHEMA IF EXISTS " + esquema + " CASCADE");
        } catch (SQLException e) {
            System.err.println("No se pudo limpiar " + esquema + ": " + e.getMessage());
        }
    }

    @Test
    @DisplayName("V8-V11 actualizan V1-V7 sin perder precios cero legados")
    void actualizaAV8SinPerdida() throws SQLException {
        assertEquals("11", texto("""
                SELECT version FROM flyway_schema_history
                 WHERE success ORDER BY installed_rank DESC LIMIT 1
                """));
        assertEquals(1, entero("SELECT count(*) FROM precio_noche WHERE id = ?", PRECIO_LEGADO));
        assertEquals("0.00", texto("SELECT monto::text FROM precio_noche WHERE id = ?", PRECIO_LEGADO));
    }

    @Test
    @DisplayName("La exclusión GiST decide la carrera y las vigencias son inclusivas")
    void excluyeSolapamientoActivoConcurrente() throws Exception {
        UUID primera = UUID.randomUUID();
        UUID segunda = UUID.randomUUID();
        CyclicBarrier barrera = new CyclicBarrier(2);
        ExecutorService ejecutor = Executors.newFixedThreadPool(2);
        try {
            Future<String> uno = ejecutor.submit(() ->
                    insertarTarifaEnCarrera(primera, "CARRERA-A", barrera));
            Future<String> dos = ejecutor.submit(() ->
                    insertarTarifaEnCarrera(segunda, "CARRERA-B", barrera));
            List<String> resultados = List.of(uno.get(20, TimeUnit.SECONDS), dos.get(20, TimeUnit.SECONDS));
            assertEquals(1, resultados.stream().filter("OK"::equals).count());
            assertEquals(1, resultados.stream().filter("23P01"::equals).count());

            SQLException borde = assertThrows(SQLException.class, () ->
                    insertarTarifa(UUID.randomUUID(), "BORDE-INCLUSIVO", "SOLO_HABITACION",
                            "2040-01-10", "2040-01-20", true));
            assertEquals("23P01", borde.getSQLState());
        } finally {
            ejecutor.shutdownNow();
        }
    }

    @Test
    @DisplayName("Tarifas inactivas se solapan y la reactivación conflictiva se rechaza")
    void admiteInactivasYRechazaReactivacion() throws SQLException {
        UUID primera = UUID.randomUUID();
        UUID segunda = UUID.randomUUID();
        insertarTarifa(primera, "INACTIVA-A", "DESAYUNO", "2042-01-01", "2042-12-31", false);
        insertarTarifa(segunda, "INACTIVA-B", "DESAYUNO", "2042-06-01", "2042-06-30", false);

        ejecutar("UPDATE tarifa SET activa = true WHERE id = ?", primera);
        SQLException error = assertThrows(SQLException.class,
                () -> ejecutar("UPDATE tarifa SET activa = true WHERE id = ?", segunda));

        assertEquals("23P01", error.getSQLState());
        assertEquals("false", texto("SELECT activa::text FROM tarifa WHERE id = ?", segunda));
    }

    @Test
    @DisplayName("Importe, impuesto y vigencia se validan sin recalcular históricos")
    void validaPreciosYPreservaPrecioReservado() throws SQLException {
        UUID tarifa = UUID.randomUUID();
        UUID precio = UUID.randomUUID();
        insertarTarifa(tarifa, "PRECIO-2044", "MEDIA_PENSION", "2044-01-01", "2044-12-31", true);
        ejecutar("""
                INSERT INTO precio_noche(id, tarifa_id, fecha, monto, impuesto_porcentaje)
                VALUES (?, ?, DATE '2044-06-01', 125.50, 16)
                """, precio, tarifa);

        SQLException cero = assertThrows(SQLException.class, () -> ejecutar("""
                INSERT INTO precio_noche(id, tarifa_id, fecha, monto, impuesto_porcentaje)
                VALUES (?, ?, DATE '2044-06-02', 0, 16)
                """, UUID.randomUUID(), tarifa));
        assertEquals("23514", cero.getSQLState());

        SQLException fuera = assertThrows(SQLException.class, () -> ejecutar("""
                INSERT INTO precio_noche(id, tarifa_id, fecha, monto, impuesto_porcentaje)
                VALUES (?, ?, DATE '2045-01-01', 10, 16)
                """, UUID.randomUUID(), tarifa));
        assertEquals("23514", fuera.getSQLState());

        SQLException impuesto = assertThrows(SQLException.class, () -> ejecutar("""
                INSERT INTO precio_noche(id, tarifa_id, fecha, monto, impuesto_porcentaje)
                VALUES (?, ?, DATE '2044-06-03', 10, 100.01)
                """, UUID.randomUUID(), tarifa));
        assertEquals("23514", impuesto.getSQLState());

        SQLException acortamiento = assertThrows(SQLException.class,
                () -> ejecutar("UPDATE tarifa SET vigencia_fin = DATE '2044-05-31' WHERE id = ?", tarifa));
        assertEquals("23514", acortamiento.getSQLState());
        assertEquals("2044-12-31", texto("SELECT vigencia_fin::text FROM tarifa WHERE id = ?", tarifa));

        UUID reserva = UUID.randomUUID();
        ejecutar("""
                INSERT INTO reserva(
                    id, propiedad_id, titular_id, canal_id, politica_cancelacion_id,
                    codigo_confirmacion, fecha_entrada, fecha_salida, adultos, ninos,
                    estado, descuento_porcentaje, total)
                VALUES (?,
                    '00000000-0000-0000-0000-000000000001',
                    '00000000-0000-0000-0000-000000000601',
                    '00000000-0000-0000-0000-000000000501',
                    '00000000-0000-0000-0000-000000000302',
                    ?, DATE '2044-06-01', DATE '2044-06-02', 2, 0,
                    'FINALIZADA', 0, 321)
                """, reserva, codigoConfirmacion());
        ejecutar("""
                INSERT INTO reserva_habitacion(
                    id, reserva_id, habitacion_id, tipo_habitacion_id, tarifa_id,
                    fecha_entrada, fecha_salida, precio_total, estado_activo)
                VALUES (?, ?, NULL, ?, ?, DATE '2044-06-01', DATE '2044-06-02', 321, false)
                """, UUID.randomUUID(), reserva, TIPO, tarifa);

        ejecutar("UPDATE precio_noche SET monto = 199.99 WHERE id = ?", precio);
        assertEquals("321.00", texto("""
                SELECT precio_total::text FROM reserva_habitacion WHERE reserva_id = ?
                """, reserva));
    }

    private static String insertarTarifaEnCarrera(UUID id, String codigo, CyclicBarrier barrera) {
        try {
            barrera.await(10, TimeUnit.SECONDS);
            insertarTarifa(id, codigo, "SOLO_HABITACION", "2040-01-01", "2040-01-10", true);
            return "OK";
        } catch (SQLException e) {
            return e.getSQLState();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void insertarTarifa(
            UUID id, String codigo, String plan, String inicio, String fin, boolean activa) throws SQLException {
        ejecutar("""
                INSERT INTO tarifa(
                    id, tipo_habitacion_id, politica_cancelacion_id, codigo, nombre,
                    plan, vigencia_inicio, vigencia_fin, estancia_minima,
                    estancia_maxima, cierre_llegada_dias, activa)
                VALUES (?, ?, ?, ?, ?, ?, ?::date, ?::date, 1, 0, 0, ?)
                """, id, TIPO, POLITICA, codigo, codigo, plan, inicio, fin, activa);
    }

    private static void migrar(String objetivo) {
        var configuracion = Flyway.configure()
                .dataSource(fuente)
                .locations("classpath:db/migration")
                .schemas(esquema)
                .defaultSchema(esquema);
        if (objetivo != null) {
            configuracion.target(objetivo);
        }
        configuracion.load().migrate();
    }

    private static void ejecutar(String sql, Object... parametros) throws SQLException {
        try (Connection conexion = fuente.getConnection();
                PreparedStatement ps = preparar(conexion, sql, parametros)) {
            ps.executeUpdate();
        }
    }

    private static int entero(String sql, Object... parametros) throws SQLException {
        try (Connection conexion = fuente.getConnection();
                PreparedStatement ps = preparar(conexion, sql, parametros);
                ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private static String texto(String sql, Object... parametros) throws SQLException {
        try (Connection conexion = fuente.getConnection();
                PreparedStatement ps = preparar(conexion, sql, parametros);
                ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getString(1);
        }
    }

    private static PreparedStatement preparar(Connection conexion, String sql, Object... parametros)
            throws SQLException {
        PreparedStatement ps = conexion.prepareStatement(sql);
        for (int i = 0; i < parametros.length; i++) {
            ps.setObject(i + 1, parametros[i]);
        }
        return ps;
    }

    private static String codigoConfirmacion() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
    }

    private static UUID uuid(String valor) {
        return UUID.fromString(valor);
    }

    private static String entorno(String nombre, String defecto) {
        String valor = System.getenv(nombre);
        return valor == null || valor.isBlank() ? defecto : valor;
    }
}

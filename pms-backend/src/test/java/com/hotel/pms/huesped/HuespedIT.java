package com.hotel.pms.huesped;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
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

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

/** Perfil e historial del huésped y restricciones RN-15 (S4). */
@DisplayName("Perfil de huésped en PostgreSQL real (S4)")
@EnabledIf("postgresDisponible")
class HuespedIT {

    private static final String URL = entorno("PMS_TEST_DB_URL", "jdbc:postgresql://localhost:5432/postgres");
    private static final String USUARIO = entorno("PMS_DB_USER", "postgres");
    private static final String CLAVE = entorno("PMS_DB_PASSWORD", "postgres");
    private static final UUID HAB_101 = UUID.fromString("00000000-0000-0000-0000-000000000201");
    private static final UUID TITULAR = UUID.fromString("00000000-0000-0000-0000-000000000601");

    private static String esquema;
    private static boolean esquemaCreado;
    private static HikariDataSource pool;
    private static HuespedService servicio;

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
        Flyway.configure().dataSource(fuente).locations("classpath:db/migration")
                .schemas(esquema).defaultSchema(esquema).load().migrate();

        HikariConfig configuracion = new HikariConfig();
        configuracion.setDataSource(fuente);
        configuracion.setPoolName("pms-it-huesped");
        configuracion.setConnectionInitSql("SET search_path TO " + esquema + ", public");
        pool = new HikariDataSource(configuracion);
        servicio = new HuespedService(JdbcClient.create(pool));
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
    @DisplayName("El perfil muestra notas y la estancia asociada al titular")
    void perfilConHistorial() {
        UUID reserva = crearReserva(LocalDate.of(2026, 9, 10), LocalDate.of(2026, 9, 13),
                "CONFIRMADA", new BigDecimal("348.00"));
        ejecutar("UPDATE huesped SET notas = 'Prefiere piso alto' WHERE id = ?", TITULAR);

        HuespedPerfilDto perfil = servicio.perfil(reserva);

        assertNotNull(perfil);
        assertEquals("Prefiere piso alto", perfil.notas());
        assertEquals(1, perfil.estanciasAnteriores().size());
        assertEquals("101", perfil.estanciasAnteriores().get(0).numeroHabitacion());
        assertEquals(0, new BigDecimal("348.00").compareTo(perfil.estanciasAnteriores().get(0).total()));
    }

    @Test
    @DisplayName("RN-15: datos personales exigen consentimiento y supresión anonimiza")
    void consentimientoAntesDeTratar() {
        SQLException sinConsentimiento = assertThrows(SQLException.class, () -> insertar(
                UUID.randomUUID(), "sin-consentimiento@hotel.com", false, true, false, false));
        org.junit.jupiter.api.Assertions.assertTrue(sinConsentimiento.getMessage().contains("huesped_consentimiento"));

        SQLException supresionSinAnonimizar = assertThrows(SQLException.class, () -> insertar(
                UUID.randomUUID(), "supresion@hotel.com", true, false, true, false));
        org.junit.jupiter.api.Assertions.assertTrue(supresionSinAnonimizar.getMessage().contains("huesped_supresion"));

        SQLException correoInvalido = assertThrows(SQLException.class, () -> insertar(
                UUID.randomUUID(), "correo-mal", false, false, false, false));
        org.junit.jupiter.api.Assertions.assertTrue(correoInvalido.getMessage().contains("huesped_correo"));
    }

    /** Inserta directamente: el `ReservaService` de V5+ exige una retención previa. */
    private static UUID crearReserva(LocalDate entrada, LocalDate salida, String estado, BigDecimal total) {
        UUID id = UUID.randomUUID();
        String codigo = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        try (Connection c = pool.getConnection();
                var ps = c.prepareStatement("""
                        INSERT INTO reserva (id, propiedad_id, titular_id, canal_id,
                                             politica_cancelacion_id, codigo_confirmacion,
                                             fecha_entrada, fecha_salida, adultos, ninos, estado, total)
                        VALUES (?, '00000000-0000-0000-0000-000000000001', ?,
                                '00000000-0000-0000-0000-000000000501',
                                '00000000-0000-0000-0000-000000000302', ?, ?, ?, 2, 0, ?, ?)
                        """)) {
            ps.setObject(1, id);
            ps.setObject(2, TITULAR);
            ps.setString(3, codigo);
            ps.setObject(4, entrada);
            ps.setObject(5, salida);
            ps.setString(6, estado);
            ps.setBigDecimal(7, total);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
        try (Connection c = pool.getConnection();
                var ps = c.prepareStatement("""
                        INSERT INTO reserva_habitacion (id, reserva_id, habitacion_id,
                                                        tipo_habitacion_id, tarifa_id,
                                                        fecha_entrada, fecha_salida, precio_total)
                        VALUES (?, ?, ?, '00000000-0000-0000-0000-000000000101',
                                '00000000-0000-0000-0000-000000000401', ?, ?, ?)
                        """)) {
            ps.setObject(1, UUID.randomUUID());
            ps.setObject(2, id);
            ps.setObject(3, HAB_101);
            ps.setObject(4, entrada);
            ps.setObject(5, salida);
            ps.setBigDecimal(6, total);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
        return id;
    }

    private static void insertar(UUID id, String correo, boolean consentimiento, boolean datosPersonales,
            boolean supresion, boolean anonimizado) throws SQLException {
        try (Connection c = pool.getConnection();
                var ps = c.prepareStatement("""
                        INSERT INTO huesped (id, nombre, correo, consentimiento_datos,
                                             fecha_consentimiento, datos_personales,
                                             solicitud_supresion, datos_anonimizados)
                        VALUES (?, 'Prueba', ?, ?, DATE '2026-01-01', ?, ?, ?)
                        """)) {
            ps.setObject(1, id);
            ps.setString(2, correo);
            ps.setBoolean(3, consentimiento);
            ps.setBoolean(4, datosPersonales);
            ps.setBoolean(5, supresion);
            ps.setBoolean(6, anonimizado);
            ps.executeUpdate();
        }
    }

    private static void ejecutar(String sql, UUID id) {
        try (Connection c = pool.getConnection();
                var ps = c.prepareStatement(sql)) {
            ps.setObject(1, id);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String entorno(String nombre, String porDefecto) {
        String valor = System.getenv(nombre);
        return valor == null || valor.isBlank() ? porDefecto : valor;
    }
}

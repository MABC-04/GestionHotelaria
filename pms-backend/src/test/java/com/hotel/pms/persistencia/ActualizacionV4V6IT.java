package com.hotel.pms.persistencia;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.postgresql.ds.PGSimpleDataSource;

/** Verifica la ruta de actualización soportada, no solo una instalación vacía. */
@DisplayName("Actualización real de Flyway V4 a V6")
@EnabledIf("postgresDisponible")
class ActualizacionV4V6IT {

    private static final String URL = entorno("PMS_TEST_DB_URL", "jdbc:postgresql://localhost:5432/postgres");
    private static final String USUARIO = entorno("PMS_DB_USER", "postgres");
    private static final String CLAVE = entorno("PMS_DB_PASSWORD", "postgres");
    private static final UUID SENTINELA = UUID.randomUUID();
    private static final String CODIGO = "V4LEGADO";

    private static String esquema;
    private static boolean esquemaCreado;
    private static PGSimpleDataSource fuente;

    static boolean postgresDisponible() {
        try (Connection ignored = DriverManager.getConnection(URL, USUARIO, CLAVE)) {
            return true;
        } catch (SQLException e) {
            System.err.println("Sin PostgreSQL en " + URL + ": " + e.getMessage());
            return false;
        }
    }

    @BeforeAll
    static void prepararV4() throws SQLException {
        esquema = "pms_it_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        try (Connection admin = DriverManager.getConnection(URL, USUARIO, CLAVE);
                Statement s = admin.createStatement()) {
            s.execute("CREATE SCHEMA " + esquema);
            esquemaCreado = true;
        } catch (SQLException e) {
            Assumptions.assumeTrue(false, "No se pudo crear el esquema IT: " + e.getMessage());
        }

        fuente = new PGSimpleDataSource();
        fuente.setUrl(URL);
        fuente.setUser(USUARIO);
        fuente.setPassword(CLAVE);
        fuente.setCurrentSchema(esquema + ",public");

        Flyway.configure()
                .dataSource(fuente)
                .locations("classpath:db/migration")
                .schemas(esquema)
                .defaultSchema(esquema)
                .target("4")
                .load()
                .migrate();

        try (Connection c = fuente.getConnection();
                PreparedStatement ps = c.prepareStatement("""
                        INSERT INTO reserva(
                            id,propiedad_id,titular_id,canal_id,politica_cancelacion_id,
                            codigo_confirmacion,fecha_entrada,fecha_salida,adultos,ninos,
                            estado,descuento_porcentaje,total)
                        VALUES (?,'00000000-0000-0000-0000-000000000001',
                                '00000000-0000-0000-0000-000000000601',
                                '00000000-0000-0000-0000-000000000501',
                                '00000000-0000-0000-0000-000000000302',
                                ?,DATE '2044-06-01',DATE '2044-06-03',2,0,
                                'CONFIRMADA',0,200)
                        """)) {
            ps.setObject(1, SENTINELA);
            ps.setString(2, CODIGO);
            ps.executeUpdate();
        }
    }

    @AfterAll
    static void limpiar() {
        if (!esquemaCreado) {
            return;
        }
        try (Connection admin = DriverManager.getConnection(URL, USUARIO, CLAVE);
                Statement s = admin.createStatement()) {
            s.execute("DROP SCHEMA IF EXISTS " + esquema + " CASCADE");
        } catch (SQLException e) {
            System.err.println("No se pudo limpiar " + esquema + ": " + e.getMessage());
        }
    }

    @Test
    @DisplayName("Datos legados sobreviven y Flyway termina exactamente en V6")
    void actualizaV4AV6SinPerdida() throws SQLException {
        try (Connection c = fuente.getConnection()) {
            assertEquals(4, escalar(c, "SELECT count(*) FROM flyway_schema_history WHERE success"));
            assertFalse(existeTabla(c, "estancia"), "V4 todavía no debe contener estancia");
        }

        Flyway.configure()
                .dataSource(fuente)
                .locations("classpath:db/migration")
                .schemas(esquema)
                .defaultSchema(esquema)
                .target("6")
                .load()
                .migrate();

        try (Connection c = fuente.getConnection()) {
            assertEquals("6", texto(c, """
                    SELECT version FROM flyway_schema_history
                     WHERE success ORDER BY installed_rank DESC LIMIT 1
                    """));
            assertEquals(6, escalar(c, "SELECT count(*) FROM flyway_schema_history WHERE success"));
            assertEquals(1, escalar(c, "SELECT count(*) FROM reserva WHERE id=? AND codigo_confirmacion=?",
                    SENTINELA, CODIGO));
            assertTrue(existeTabla(c, "estancia"));
            assertTrue(existeTabla(c, "folio"));
            assertTrue(existeTabla(c, "cargo"));
            assertTrue(existeTabla(c, "pago"));
            assertEquals(1, escalar(c, """
                    SELECT count(*) FROM rol
                     WHERE nombre='GERENTE'
                       AND permisos @> ARRAY['RESERVA_CONFIRMAR','ESTANCIA_LEER',
                                             'FOLIO_LEER','ESTANCIA_EXCEPCION_AUTORIZAR']::text[]
                    """));
        }
    }

    private static boolean existeTabla(Connection c, String tabla) throws SQLException {
        return escalar(c, """
                SELECT count(*) FROM information_schema.tables
                 WHERE table_schema=current_schema() AND table_name=?
                """, tabla) == 1;
    }

    private static long escalar(Connection c, String sql, Object... parametros) throws SQLException {
        try (PreparedStatement ps = preparar(c, sql, parametros);
                ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private static String texto(Connection c, String sql) throws SQLException {
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            rs.next();
            return rs.getString(1);
        }
    }

    private static PreparedStatement preparar(Connection c, String sql, Object... parametros) throws SQLException {
        PreparedStatement ps = c.prepareStatement(sql);
        for (int i = 0; i < parametros.length; i++) {
            ps.setObject(i + 1, parametros[i]);
        }
        return ps;
    }

    private static String entorno(String nombre, String defecto) {
        String valor = System.getenv(nombre);
        return valor == null || valor.isBlank() ? defecto : valor;
    }
}

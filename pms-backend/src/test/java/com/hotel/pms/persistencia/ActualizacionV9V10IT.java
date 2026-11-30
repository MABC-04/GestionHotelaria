package com.hotel.pms.persistencia;

import static org.junit.jupiter.api.Assertions.assertEquals;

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

@DisplayName("S5.1/S5.4.1: actualización real de Flyway V9 a V11")
@EnabledIf("postgresDisponible")
class ActualizacionV9V10IT {

    private static final String URL = System.getenv("PMS_TEST_DB_URL");
    private static final String USUARIO = System.getenv("PMS_DB_USER");
    private static final String CLAVE = System.getenv("PMS_DB_PASSWORD");
    private static final UUID SENTINELA = UUID.randomUUID();
    private static String esquema;
    private static boolean esquemaCreado;
    private static PGSimpleDataSource fuente;

    static boolean postgresDisponible() {
        if (URL == null || URL.isBlank() || USUARIO == null || USUARIO.isBlank() || CLAVE == null) {
            return false;
        }
        try (Connection ignored = DriverManager.getConnection(URL, USUARIO, CLAVE)) {
            return true;
        } catch (SQLException e) {
            System.err.println("PostgreSQL de IT no disponible: " + e.getMessage());
            return false;
        }
    }

    @BeforeAll
    static void prepararV9() throws SQLException {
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
        migrar("9");
        ejecutar("""
                INSERT INTO reserva(
                    id,propiedad_id,titular_id,canal_id,politica_cancelacion_id,
                    codigo_confirmacion,fecha_entrada,fecha_salida,adultos,ninos,
                    estado,descuento_porcentaje,total)
                VALUES (?,'00000000-0000-0000-0000-000000000001',
                        '00000000-0000-0000-0000-000000000601',
                        '00000000-0000-0000-0000-000000000501',
                        '00000000-0000-0000-0000-000000000302',
                        'V9SENTIN',DATE '2026-08-01',DATE '2026-08-03',2,0,
                        'CONFIRMADA',0,200)
                """, SENTINELA);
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
    @DisplayName("V10/V11 conservan el sentinela, V7, rh_sin_solape y el consentimiento")
    void actualizaSinPerdida() throws SQLException {
        assertEquals("9", texto("""
                SELECT version FROM flyway_schema_history
                 WHERE success ORDER BY installed_rank DESC LIMIT 1
                """));
        migrar(null);
        assertEquals("11", texto("""
                SELECT version FROM flyway_schema_history
                 WHERE success ORDER BY installed_rank DESC LIMIT 1
                """));
        assertEquals(1, entero("SELECT count(*) FROM reserva WHERE id=?", SENTINELA));
        assertEquals(1, entero("""
                SELECT count(*) FROM pg_constraint
                 WHERE connamespace=current_schema()::regnamespace
                   AND conname='rh_sin_solape' AND contype='x'
                """));
        assertEquals(1, entero("""
                SELECT count(*) FROM pg_trigger
                 WHERE tgrelid='retencion_inventario'::regclass
                   AND tgname='trg_retencion_validar' AND NOT tgisinternal
                """));
        assertEquals(0, entero("""
                SELECT cierre_salida_dias FROM tarifa
                 WHERE id='00000000-0000-0000-0000-000000000401'
                """));
        assertEquals(0, entero("""
                SELECT count(*) FROM huesped WHERE acepta_comunicaciones
                """));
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
        try (Connection c = fuente.getConnection();
                PreparedStatement ps = preparar(c, sql, parametros)) {
            ps.executeUpdate();
        }
    }

    private static int entero(String sql, Object... parametros) throws SQLException {
        try (Connection c = fuente.getConnection();
                PreparedStatement ps = preparar(c, sql, parametros);
                ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private static String texto(String sql) throws SQLException {
        try (Connection c = fuente.getConnection();
                Statement s = c.createStatement();
                ResultSet rs = s.executeQuery(sql)) {
            rs.next();
            return rs.getString(1);
        }
    }

    private static PreparedStatement preparar(Connection c, String sql, Object... parametros)
            throws SQLException {
        PreparedStatement ps = c.prepareStatement(sql);
        for (int i = 0; i < parametros.length; i++) {
            ps.setObject(i + 1, parametros[i]);
        }
        return ps;
    }
}

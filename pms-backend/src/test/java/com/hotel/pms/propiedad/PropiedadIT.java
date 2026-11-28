package com.hotel.pms.propiedad;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalTime;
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

/**
 * Lectura real de la configuración sembrada en PostgreSQL 16.
 *
 * <p>Comprueba el SQL del controlador y la conversión de {@code time} y
 * {@code date} a {@link LocalTime} y {@link LocalDate}, que el test de contrato
 * solo ve ya convertidos. Como {@link com.hotel.pms.persistencia.SinSolapamientoIT},
 * crea un esquema desechable y se desactiva si no hay PostgreSQL.</p>
 */
@DisplayName("Configuración de la propiedad en PostgreSQL real")
@EnabledIf("postgresDisponible")
class PropiedadIT {

    private static final String URL = entorno("PMS_TEST_DB_URL", "jdbc:postgresql://localhost:5432/postgres");
    private static final String USUARIO = entorno("PMS_DB_USER", "postgres");
    private static final String CLAVE = entorno("PMS_DB_PASSWORD", "postgres");

    private static String esquema;
    private static boolean esquemaCreado;
    private static HikariDataSource pool;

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
        configuracion.setPoolName("pms-it-propiedad");
        configuracion.setConnectionInitSql("SET search_path TO " + esquema + ", public");
        pool = new HikariDataSource(configuracion);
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
    @DisplayName("El seed se lee con JdbcClient y tipos Java correctos")
    void configuracionSembrada() {
        PropiedadDto dto = new PropiedadController(JdbcClient.create(pool)).obtener();

        assertEquals("Hotel Andino", dto.nombre());
        assertEquals("USD", dto.moneda());
        assertEquals("America/Guayaquil", dto.zonaHoraria());
        assertEquals(LocalTime.of(15, 0), dto.horaCheckIn());
        assertEquals(LocalTime.of(12, 0), dto.horaCheckOut());
        assertEquals(LocalTime.of(18, 0), dto.horaLimiteSinGarantia());
        assertEquals(LocalDate.of(2026, 1, 5), dto.fechaOperativa());
    }

    private static String entorno(String nombre, String porDefecto) {
        String valor = System.getenv(nombre);
        return valor == null || valor.isBlank() ? porDefecto : valor;
    }
}

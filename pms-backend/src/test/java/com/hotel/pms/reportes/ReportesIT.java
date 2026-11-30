package com.hotel.pms.reportes;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

import com.hotel.pms.comun.RangoInvalidoException;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

/** Panel de indicadores en PostgreSQL real (S4). */
@DisplayName("Reportes base en PostgreSQL real (S4)")
@EnabledIf("postgresDisponible")
class ReportesIT {

    private static final String URL = entorno("PMS_TEST_DB_URL", "jdbc:postgresql://localhost:5432/postgres");
    private static final String USUARIO = entorno("PMS_DB_USER", "postgres");
    private static final String CLAVE = entorno("PMS_DB_PASSWORD", "postgres");
    private static final UUID HAB_101 = UUID.fromString("00000000-0000-0000-0000-000000000201");
    private static final UUID TITULAR = UUID.fromString("00000000-0000-0000-0000-000000000601");

    private static String esquema;
    private static boolean esquemaCreado;
    private static HikariDataSource pool;
    private static ReporteService reportes;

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
        configuracion.setPoolName("pms-it-reportes");
        configuracion.setConnectionInitSql("SET search_path TO " + esquema + ", public");
        pool = new HikariDataSource(configuracion);
        reportes = new ReporteService(JdbcClient.create(pool));

        crearReserva(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 3),
                "CONFIRMADA", new BigDecimal("232.00"));
        crearReserva(LocalDate.of(2026, 10, 5), LocalDate.of(2026, 10, 7),
                "CANCELADA", new BigDecimal("232.00"));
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
    @DisplayName("ADR, RevPAR, ocupación y cancelaciones cuadran con las reservas del periodo")
    void indicadores() {
        IndicadoresDto dto = reportes.indicadores(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 11, 1));

        assertEquals("USD", dto.moneda());
        assertEquals(4, dto.habitacionesDisponibles());
        assertEquals(2, dto.nochesVendidas());
        assertEquals(0, dto.ingresos().compareTo(new BigDecimal("232.00")));
        assertEquals(0, dto.adr().compareTo(new BigDecimal("116.00")));
        assertEquals(0, dto.revpar().compareTo(new BigDecimal("58.00")));
        assertEquals(0, dto.ocupacionPorcentaje().compareTo(new BigDecimal("1.6")));
        assertEquals(1, dto.cancelaciones());
        assertEquals(1, dto.porCanal().size());
        assertEquals("Directo", dto.porCanal().get(0).canal());
        assertEquals(0, dto.porCanal().get(0).ingresos().compareTo(new BigDecimal("232.00")));
    }

    @Test
    @DisplayName("Un rango inválido se rechaza con RANGO_INVALIDO")
    void rangoInvalido() {
        assertThrows(RangoInvalidoException.class,
                () -> reportes.indicadores(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 10, 1)));
    }

    /** Inserta directamente: el `ReservaService` de V5+ exige una retención previa. */
    private static void crearReserva(LocalDate entrada, LocalDate salida, String estado, BigDecimal total) {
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
    }

    private static String entorno(String nombre, String porDefecto) {
        String valor = System.getenv(nombre);
        return valor == null || valor.isBlank() ? porDefecto : valor;
    }
}

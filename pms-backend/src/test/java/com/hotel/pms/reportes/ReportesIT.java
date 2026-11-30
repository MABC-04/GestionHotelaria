package com.hotel.pms.reportes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.OffsetDateTime;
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
    private static final UUID HAB_202 = UUID.fromString("00000000-0000-0000-0000-000000000204");
    private static final UUID TITULAR = UUID.fromString("00000000-0000-0000-0000-000000000601");
    private static final UUID DIRECTO = UUID.fromString("00000000-0000-0000-0000-000000000501");
    private static final UUID OTA = UUID.fromString("00000000-0000-0000-0000-000000000503");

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

        ejecutar("UPDATE habitacion SET fuera_de_servicio = true WHERE id = '" + HAB_202 + "'");
        ReservaPrueba real = crearReserva(LocalDate.of(2026, 10, 9), LocalDate.of(2026, 10, 12),
                "FINALIZADA", new BigDecimal("300.00"), new BigDecimal("10.00"), DIRECTO, null);
        crearEstancia(real, "2026-10-09T15:00:00Z", "2026-10-12T12:00:00Z");
        crearReserva(LocalDate.of(2026, 10, 12), LocalDate.of(2026, 10, 14),
                "CONFIRMADA", new BigDecimal("200.00"), BigDecimal.ZERO, OTA, null);
        crearReserva(LocalDate.of(2026, 10, 20), LocalDate.of(2026, 10, 21),
                "CANCELADA", new BigDecimal("100.00"), BigDecimal.ZERO, DIRECTO,
                OffsetDateTime.parse("2026-10-11T10:00:00Z"));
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
    @DisplayName("HU-30: recorta límites, separa real/proyección y calcula neto sin impuestos")
    void indicadoresControlados() {
        IndicadoresDto dto = reportes.indicadores(LocalDate.of(2026, 10, 10), LocalDate.of(2026, 10, 13));

        assertEquals("USD", dto.moneda());
        assertEquals(3, dto.habitacionesDisponibles(), "excluye la habitación fuera de servicio");
        assertEquals(9, dto.habitacionesNocheDisponibles());
        assertEquals(3, dto.nochesVendidas());
        assertEquals(2, dto.habitacionesNocheReales());
        assertEquals(1, dto.habitacionesNocheProyectadas());
        assertEquals(0, dto.ingresos().compareTo(new BigDecimal("280.00")));
        assertEquals(0, dto.ingresoAlojamientoReal().compareTo(new BigDecimal("180.00")));
        assertEquals(0, dto.ingresoAlojamientoProyectado().compareTo(new BigDecimal("100.00")));
        assertEquals(0, dto.adr().compareTo(new BigDecimal("93.33")));
        assertEquals(0, dto.revpar().compareTo(new BigDecimal("31.11")));
        assertEquals(0, dto.ocupacionPorcentaje().compareTo(new BigDecimal("33.3")));
        assertEquals(1, dto.cancelaciones());
        assertEquals(false, dto.ingresosIncluyenImpuestos());
        assertEquals(true, dto.descuentosAplicados());
        assertEquals(2, dto.porCanal().size());
        assertEquals("Directo", dto.porCanal().get(0).canal());
        assertEquals(0, dto.porCanal().get(0).ingresos().compareTo(new BigDecimal("180.00")));
        assertEquals("OTA", dto.porCanal().get(1).canal());
        assertEquals(0, dto.porCanal().get(1).ingresos().compareTo(new BigDecimal("100.00")));
        assertEquals(3, dto.tendencias().size());
        assertEquals(LocalDate.of(2026, 10, 10), dto.tendencias().get(0).fecha());
        assertEquals(1, dto.tendencias().get(0).habitacionesNocheReales());
        assertEquals(1, dto.tendencias().get(2).habitacionesNocheProyectadas());
    }

    @Test
    @DisplayName("HU-30: sin ventas ADR, RevPAR y ocupación tienen denominadores seguros")
    void indicadoresSinVentas() {
        IndicadoresDto dto = reportes.indicadores(LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 4));

        assertEquals(0, dto.adr().compareTo(BigDecimal.ZERO));
        assertEquals(0, dto.revpar().compareTo(BigDecimal.ZERO));
        assertEquals(0, dto.ocupacionPorcentaje().compareTo(BigDecimal.ZERO));
        assertEquals(3, dto.tendencias().size());
        assertEquals(0, dto.tendencias().get(0).habitacionesNocheReales());
        assertEquals(0, dto.tendencias().get(0).habitacionesNocheProyectadas());
    }

    @Test
    @DisplayName("Un rango inválido se rechaza con RANGO_INVALIDO")
    void rangoInvalido() {
        assertThrows(RangoInvalidoException.class,
                () -> reportes.indicadores(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 10, 1)));
    }

    /** Inserta directamente: el `ReservaService` de V5+ exige una retención previa. */
    private static ReservaPrueba crearReserva(LocalDate entrada, LocalDate salida, String estado,
            BigDecimal total, BigDecimal descuento, UUID canal, OffsetDateTime fechaCancelacion) {
        UUID id = UUID.randomUUID();
        UUID linea = UUID.randomUUID();
        String codigo = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        try (Connection c = pool.getConnection();
                var ps = c.prepareStatement("""
                        INSERT INTO reserva (id, propiedad_id, titular_id, canal_id,
                                             politica_cancelacion_id, codigo_confirmacion,
                                             fecha_entrada, fecha_salida, adultos, ninos, estado, total,
                                             descuento_porcentaje, fecha_cancelacion)
                        VALUES (?, '00000000-0000-0000-0000-000000000001', ?,
                                ?, '00000000-0000-0000-0000-000000000302',
                                ?, ?, ?, 2, 0, ?, ?, ?, ?)
                        """)) {
            ps.setObject(1, id);
            ps.setObject(2, TITULAR);
            ps.setObject(3, canal);
            ps.setString(4, codigo);
            ps.setObject(5, entrada);
            ps.setObject(6, salida);
            ps.setString(7, estado);
            ps.setBigDecimal(8, total);
            ps.setBigDecimal(9, descuento);
            ps.setObject(10, fechaCancelacion);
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
            ps.setObject(1, linea);
            ps.setObject(2, id);
            ps.setObject(3, HAB_101);
            ps.setObject(4, entrada);
            ps.setObject(5, salida);
            ps.setBigDecimal(6, total);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
        return new ReservaPrueba(id, linea);
    }

    private static void crearEstancia(ReservaPrueba reserva, String llegada, String salida) {
        UUID estanciaId = UUID.randomUUID();
        try (Connection c = pool.getConnection()) {
            c.setAutoCommit(false);
            try (var ps = c.prepareStatement("""
                        INSERT INTO estancia
                            (id, reserva_id, reserva_habitacion_id, habitacion_id, propiedad_id,
                             llegada_real, salida_real)
                        VALUES (?, ?, ?, ?, '00000000-0000-0000-0000-000000000001', ?, ?)
                        """)) {
                ps.setObject(1, estanciaId);
                ps.setObject(2, reserva.id());
                ps.setObject(3, reserva.lineaId());
                ps.setObject(4, HAB_101);
                ps.setObject(5, OffsetDateTime.parse(llegada));
                ps.setObject(6, OffsetDateTime.parse(salida));
                ps.executeUpdate();
            }
            try (var ps = c.prepareStatement(
                    "INSERT INTO folio (id, estancia_id, estado) VALUES (?, ?, 'CERRADO')")) {
                ps.setObject(1, UUID.randomUUID());
                ps.setObject(2, estanciaId);
                ps.executeUpdate();
            }
            c.commit();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void ejecutar(String sql) {
        try (Connection c = pool.getConnection(); Statement s = c.createStatement()) {
            s.execute(sql);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String entorno(String nombre, String porDefecto) {
        String valor = System.getenv(nombre);
        return valor == null || valor.isBlank() ? porDefecto : valor;
    }

    private record ReservaPrueba(UUID id, UUID lineaId) {
    }
}

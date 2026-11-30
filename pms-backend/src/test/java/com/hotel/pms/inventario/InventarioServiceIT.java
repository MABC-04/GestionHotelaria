package com.hotel.pms.inventario;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.hotel.pms.seguridad.UsuarioAutenticado;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

@DisplayName("D0.2/HU-18: servicio de tarifas en PostgreSQL real")
@EnabledIf("postgresDisponible")
class InventarioServiceIT {

    private static final String URL =
            entorno("PMS_TEST_DB_URL", "jdbc:postgresql://localhost:5432/postgres");
    private static final String USUARIO = entorno("PMS_DB_USER", "postgres");
    private static final String CLAVE = entorno("PMS_DB_PASSWORD", "postgres");
    private static final UsuarioAutenticado GERENTE = new UsuarioAutenticado(
            UUID.fromString("00000000-0000-0000-0000-000000000801"),
            "gerente", List.of("TARIFA_MODIFICAR"));

    private static String esquema;
    private static boolean esquemaCreado;
    private static HikariDataSource pool;
    private static JdbcClient jdbc;
    private static InventarioService servicio;

    static boolean postgresDisponible() {
        try (Connection ignored = DriverManager.getConnection(URL, USUARIO, CLAVE)) {
            return true;
        } catch (SQLException e) {
            System.err.println("Sin PostgreSQL en " + URL + ": " + e.getMessage());
            return false;
        }
    }

    @BeforeAll
    static void preparar() {
        esquema = "pms_it_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        try (Connection admin = DriverManager.getConnection(URL, USUARIO, CLAVE);
                Statement sentencia = admin.createStatement()) {
            sentencia.execute("CREATE SCHEMA " + esquema);
            esquemaCreado = true;
        } catch (SQLException e) {
            Assumptions.assumeTrue(false,
                    "No se pudo crear el esquema IT: " + e.getMessage());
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
        configuracion.setPoolName("pms-it-inventario-servicio");
        configuracion.setConnectionInitSql("SET search_path TO " + esquema + ", public");
        pool = new HikariDataSource(configuracion);
        jdbc = JdbcClient.create(pool);
        servicio = new InventarioService(jdbc);
    }

    @AfterAll
    static void limpiar() {
        if (pool != null) {
            pool.close();
        }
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
    @DisplayName("Crea, lee, modifica, desactiva y reactiva con una auditoría por cambio")
    void cicloDeVidaYNoOp() {
        GuardarTarifaRequest inicial = solicitud("SERVICIO-2030", "Servicio 2030",
                LocalDate.of(2030, 1, 1), LocalDate.of(2030, 1, 3),
                new BigDecimal("120.00"));
        TarifaDto creada = servicio.crear(inicial, GERENTE);
        assertTrue(creada.activa());
        assertEquals(0, new BigDecimal("120.00").compareTo(creada.montoPorNoche()));
        assertEquals(3, contar("SELECT count(*) FROM precio_noche WHERE tarifa_id = :id",
                creada.id()));
        assertEquals(1, auditorias(creada.id()));
        assertEquals(creada, servicio.tarifa(creada.id()));
        assertTrue(servicio.tarifas(LocalDate.of(2030, 1, 2),
                LocalDate.of(2030, 1, 4)).stream().anyMatch(t -> t.id().equals(creada.id())));

        TarifaDto sinCambio = servicio.modificar(creada.id(), inicial, GERENTE);
        assertEquals(creada, sinCambio);
        assertEquals(1, auditorias(creada.id()),
                "Un PATCH sin cambio real no debe escribir bitácora");

        GuardarTarifaRequest modificada = solicitud("SERVICIO-2030", "Servicio actualizado",
                LocalDate.of(2030, 2, 1), LocalDate.of(2030, 2, 2),
                new BigDecimal("135.50"));
        TarifaDto actualizada = servicio.modificar(creada.id(), modificada, GERENTE);
        assertEquals("Servicio actualizado", actualizada.nombre());
        assertEquals(2, contar("SELECT count(*) FROM precio_noche WHERE tarifa_id = :id",
                creada.id()));
        assertEquals(2, auditorias(creada.id()));

        assertEquals(false, servicio.cambiarEstado(creada.id(),
                new CambiarEstadoTarifaRequest(false), GERENTE).activa());
        assertEquals(3, auditorias(creada.id()));
        servicio.cambiarEstado(creada.id(), new CambiarEstadoTarifaRequest(false), GERENTE);
        assertEquals(3, auditorias(creada.id()),
                "Repetir el mismo estado no debe escribir bitácora");
        assertEquals(true, servicio.cambiarEstado(creada.id(),
                new CambiarEstadoTarifaRequest(true), GERENTE).activa());
        assertEquals(4, auditorias(creada.id()));
    }

    @Test
    @DisplayName("Crear una tarifa activa solapada conserva el rechazo PostgreSQL")
    void conflictoActivo() {
        GuardarTarifaRequest primera = solicitud("SOLAPE-A", "Solape A",
                LocalDate.of(2032, 1, 1), LocalDate.of(2032, 1, 31),
                new BigDecimal("110.00"));
        GuardarTarifaRequest segunda = solicitud("SOLAPE-B", "Solape B",
                LocalDate.of(2032, 1, 31), LocalDate.of(2032, 2, 10),
                new BigDecimal("115.00"));
        servicio.crear(primera, GERENTE);

        assertThrows(DataIntegrityViolationException.class,
                () -> servicio.crear(segunda, GERENTE));
    }

    private static GuardarTarifaRequest solicitud(String codigo, String nombre,
            LocalDate inicio, LocalDate fin, BigDecimal monto) {
        return new GuardarTarifaRequest(codigo, nombre, "DOBLE", "MODERADA",
                "MEDIA_PENSION", inicio, fin, 1, 0, 0, monto, new BigDecimal("16.00"));
    }

    private static int auditorias(UUID id) {
        return contar("""
                SELECT count(*) FROM bitacora
                 WHERE entidad = 'tarifa' AND entidad_id = :id
                """, id);
    }

    private static int contar(String sql, UUID id) {
        return jdbc.sql(sql).param("id", id).query(Integer.class).single();
    }

    private static String entorno(String nombre, String defecto) {
        String valor = System.getenv(nombre);
        return valor == null || valor.isBlank() ? defecto : valor;
    }
}

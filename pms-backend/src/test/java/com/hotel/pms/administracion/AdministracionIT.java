package com.hotel.pms.administracion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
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

import com.hotel.pms.comun.AccesoDenegadoException;
import com.hotel.pms.comun.ReglaNegocioException;
import com.hotel.pms.seguridad.Permisos;
import com.hotel.pms.seguridad.UsuarioAutenticado;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

/** Roles, permisos y bitácora en PostgreSQL 16 (S4). */
@DisplayName("Administración y bitácora en PostgreSQL real (S4)")
@EnabledIf("postgresDisponible")
class AdministracionIT {

    private static final String URL = entorno("PMS_TEST_DB_URL", "jdbc:postgresql://localhost:5432/postgres");
    private static final String USUARIO = entorno("PMS_DB_USER", "postgres");
    private static final String CLAVE = entorno("PMS_DB_PASSWORD", "postgres");
    private static final UUID ROL_GERENTE = UUID.fromString("00000000-0000-0000-0000-000000000701");
    private static final UUID GERENTE = UUID.fromString("00000000-0000-0000-0000-000000000801");

    private static final UsuarioAutenticado ADMIN = new UsuarioAutenticado(GERENTE, "gerente", Permisos.VALIDOS);
    private static final UsuarioAutenticado SIN_ADMIN =
            new UsuarioAutenticado(GERENTE, "recepcion", List.of("RESERVA_CREAR"));

    private static String esquema;
    private static boolean esquemaCreado;
    private static HikariDataSource pool;
    private static RolService roles;
    private static BitacoraService bitacora;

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
        configuracion.setPoolName("pms-it-administracion");
        configuracion.setConnectionInitSql("SET search_path TO " + esquema + ", public");
        pool = new HikariDataSource(configuracion);

        JdbcClient jdbc = JdbcClient.create(pool);
        roles = new RolService(jdbc);
        bitacora = new BitacoraService(jdbc);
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
    @DisplayName("El esquema V1-V8 expone cuatro roles y el catálogo de 19 permisos")
    void catalogo() {
        assertEquals(4, roles.roles().size());
        assertEquals(19, Permisos.VALIDOS.size());
        assertEquals(3, roles.usuarios().size());
        assertTrue(roles.usuarios().stream().anyMatch(u -> u.nombreUsuario().equals("gerente")));
    }

    @Test
    @DisplayName("Cambiar permisos de un rol exige USUARIO_ADMINISTRAR y queda en bitácora")
    void bitacoraRegistraCambioDePermisos() {
        RolDto actualizado = roles.cambiarPermisos(ROL_GERENTE,
                new CambiarPermisosRequest(List.of("RESERVA_CREAR")), ADMIN);

        assertEquals(List.of("RESERVA_CREAR"), actualizado.permisos());
        assertEquals(1, bitacora.listar("rol", ROL_GERENTE, null, null, 50).size());
        BitacoraDto entrada = bitacora.listar("rol", ROL_GERENTE, null, null, 50).get(0);
        assertEquals("PERMISOS", entrada.accion());
        assertEquals("gerente", entrada.usuario());
        assertEquals("permisos", entrada.campo());
        assertTrue(entrada.valorNuevo().contains("RESERVA_CREAR"));

        assertThrows(AccesoDenegadoException.class, () -> roles.cambiarPermisos(ROL_GERENTE,
                new CambiarPermisosRequest(Permisos.VALIDOS), SIN_ADMIN));
        assertThrows(ReglaNegocioException.class, () -> roles.cambiarPermisos(ROL_GERENTE,
                new CambiarPermisosRequest(List.of("NO_EXISTE")), ADMIN));
    }

    @Test
    @DisplayName("La bitácora es append-only a nivel de base de datos")
    void bitacoraInmutable() {
        roles.cambiarPermisos(ROL_GERENTE, new CambiarPermisosRequest(List.of("REPORTE_VER")), ADMIN);
        UUID id = bitacora.listar("rol", ROL_GERENTE, null, null, 10).get(0).id();

        SQLException error = assertThrows(SQLException.class, () -> {
            try (Connection c = pool.getConnection();
                    var ps = c.prepareStatement("UPDATE bitacora SET valor_nuevo = 'x' WHERE id = ?")) {
                ps.setObject(1, id);
                ps.executeUpdate();
            }
        });
        assertTrue(error.getMessage().contains("append-only"), error.getMessage());
    }

    private static String entorno(String nombre, String porDefecto) {
        String valor = System.getenv(nombre);
        return valor == null || valor.isBlank() ? porDefecto : valor;
    }
}

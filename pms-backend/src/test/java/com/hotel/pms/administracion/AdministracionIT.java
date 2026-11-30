package com.hotel.pms.administracion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.OffsetDateTime;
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
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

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
    private static final UUID ROL_RECEPCION = UUID.fromString("00000000-0000-0000-0000-000000000702");
    private static final UUID ROL_LIMPIEZA = UUID.fromString("00000000-0000-0000-0000-000000000704");
    private static final UUID GERENTE = UUID.fromString("00000000-0000-0000-0000-000000000801");

    private static final UsuarioAutenticado ADMIN = new UsuarioAutenticado(GERENTE, "gerente", Permisos.VALIDOS);
    private static final UsuarioAutenticado SIN_ADMIN =
            new UsuarioAutenticado(GERENTE, "recepcion", List.of("RESERVA_CREAR"));

    private static String esquema;
    private static boolean esquemaCreado;
    private static HikariDataSource pool;
    private static RolService roles;
    private static BitacoraService bitacora;
    private static TransactionTemplate transaccion;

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
        transaccion = new TransactionTemplate(new DataSourceTransactionManager(pool));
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
        RolDto actualizado = tx(() -> roles.cambiarPermisos(ROL_RECEPCION,
                new CambiarPermisosRequest(List.of("RESERVA_CREAR")), ADMIN));

        assertEquals(List.of("RESERVA_CREAR"), actualizado.permisos());
        assertEquals(1, bitacora.listar("rol", ROL_RECEPCION, null, null, 50).size());
        BitacoraDto entrada = bitacora.listar("rol", ROL_RECEPCION, null, null, 50).get(0);
        assertEquals("PERMISOS", entrada.accion());
        assertEquals("gerente", entrada.usuario());
        assertEquals("permisos", entrada.campo());
        assertTrue(entrada.valorNuevo().contains("RESERVA_CREAR"));

        assertThrows(AccesoDenegadoException.class, () -> tx(() -> roles.cambiarPermisos(ROL_GERENTE,
                new CambiarPermisosRequest(Permisos.VALIDOS), SIN_ADMIN)));
        assertThrows(ReglaNegocioException.class, () -> tx(() -> roles.cambiarPermisos(ROL_GERENTE,
                new CambiarPermisosRequest(List.of("NO_EXISTE")), ADMIN)));
    }

    @Test
    @DisplayName("La bitácora es append-only a nivel de base de datos")
    void bitacoraInmutable() {
        tx(() -> roles.cambiarPermisos(
                ROL_LIMPIEZA, new CambiarPermisosRequest(List.of("REPORTE_VER")), ADMIN));
        UUID id = bitacora.listar("rol", ROL_LIMPIEZA, null, null, 10).get(0).id();

        SQLException error = assertThrows(SQLException.class, () -> {
            try (Connection c = pool.getConnection();
                    var ps = c.prepareStatement("UPDATE bitacora SET valor_nuevo = 'x' WHERE id = ?")) {
                ps.setObject(1, id);
                ps.executeUpdate();
            }
        });
        assertTrue(error.getMessage().contains("append-only"), error.getMessage());
    }

    @Test
    @DisplayName("HU-27: pagina y filtra por actor/acción con orden estable y redacción")
    void consultaBitacoraPaginadaRedactada() {
        UUID entidad = UUID.randomUUID();
        insertarBitacora(UUID.fromString("ffffffff-ffff-ffff-ffff-fffffffffff1"), entidad,
                "notas", "secreto viejo", "secreto nuevo", "MODIFICAR",
                OffsetDateTime.parse("2026-11-20T10:00:00Z"));
        insertarBitacora(UUID.fromString("ffffffff-ffff-ffff-ffff-fffffffffff2"), entidad,
                "estado", "PENDIENTE", "CONFIRMADA", "MODIFICAR",
                OffsetDateTime.parse("2026-11-20T10:00:00Z"));
        insertarBitacora(UUID.fromString("ffffffff-ffff-ffff-ffff-fffffffffff3"), entidad,
                "estado", "CONFIRMADA", "CANCELADA", "CANCELAR",
                OffsetDateTime.parse("2026-11-21T10:00:00Z"));

        PaginaBitacoraDto primera = bitacora.listar(
                "reserva", entidad, null, null, " GERENTE ", "MODIFICAR", 0, 1);
        PaginaBitacoraDto segunda = bitacora.listar(
                "reserva", entidad, null, null, "gerente", "MODIFICAR", 1, 1);

        assertEquals(2, primera.totalElementos());
        assertEquals(2, primera.totalPaginas());
        assertEquals("estado", primera.contenido().get(0).campo(),
                "a igual fecha debe desempatar por UUID descendente");
        assertEquals("notas", segunda.contenido().get(0).campo());
        assertEquals("[REDACTADO]", segunda.contenido().get(0).valorAnterior());
        assertEquals("[REDACTADO]", segunda.contenido().get(0).valorNuevo());
        assertTrue(primera.primera());
        assertTrue(segunda.ultima());
    }

    private static String entorno(String nombre, String porDefecto) {
        String valor = System.getenv(nombre);
        return valor == null || valor.isBlank() ? porDefecto : valor;
    }

    private static <T> T tx(java.util.function.Supplier<T> accion) {
        return transaccion.execute(estado -> accion.get());
    }

    private static void insertarBitacora(UUID id, UUID entidadId, String campo,
            String anterior, String nuevo, String accion, OffsetDateTime fecha) {
        try (Connection c = pool.getConnection();
                var ps = c.prepareStatement("""
                        INSERT INTO bitacora
                            (id, usuario_id, entidad, entidad_id, campo,
                             valor_anterior, valor_nuevo, accion, fecha)
                        VALUES (?, ?, 'reserva', ?, ?, ?, ?, ?, ?)
                        """)) {
            ps.setObject(1, id);
            ps.setObject(2, GERENTE);
            ps.setObject(3, entidadId);
            ps.setString(4, campo);
            ps.setString(5, anterior);
            ps.setString(6, nuevo);
            ps.setString(7, accion);
            ps.setObject(8, fecha);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }
}

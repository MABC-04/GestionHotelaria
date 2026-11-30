package com.hotel.pms.administracion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;

import com.hotel.pms.comun.AccesoDenegadoException;
import com.hotel.pms.comun.ConflictoOperacionException;
import com.hotel.pms.seguridad.Permisos;
import com.hotel.pms.seguridad.UsuarioAutenticado;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

@DisplayName("Usuarios, secretos y último administrador en PostgreSQL real (S4.1)")
@EnabledIf("postgresDisponible")
class AdministracionUsuariosIT {

    private static final String URL = entorno("PMS_TEST_DB_URL", "jdbc:postgresql://localhost:5432/postgres");
    private static final String USUARIO = entorno("PMS_DB_USER", "postgres");
    private static final String CLAVE = entorno("PMS_DB_PASSWORD", "postgres");
    private static final UUID ROL_GERENTE = UUID.fromString("00000000-0000-0000-0000-000000000701");
    private static final UUID ROL_RECEPCION = UUID.fromString("00000000-0000-0000-0000-000000000702");
    private static final UUID GERENTE = UUID.fromString("00000000-0000-0000-0000-000000000801");
    private static final UUID SISTEMA = UUID.fromString("00000000-0000-0000-0000-000000000803");
    private static final UsuarioAutenticado ADMIN =
            new UsuarioAutenticado(GERENTE, "gerente", Permisos.VALIDOS);

    private static String esquema;
    private static boolean esquemaCreado;
    private static HikariDataSource pool;
    private static JdbcClient jdbc;
    private static UsuarioService usuarios;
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
    static void preparar() {
        esquema = "pms_it_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        try (Connection admin = DriverManager.getConnection(URL, USUARIO, CLAVE);
                Statement s = admin.createStatement()) {
            s.execute("CREATE SCHEMA " + esquema);
            esquemaCreado = true;
        } catch (SQLException e) {
            Assumptions.assumeTrue(false, "PostgreSQL no disponible: " + e.getMessage());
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
        configuracion.setConnectionInitSql("SET search_path TO " + esquema + ", public");
        configuracion.setMaximumPoolSize(6);
        pool = new HikariDataSource(configuracion);
        jdbc = JdbcClient.create(pool);
        usuarios = new UsuarioService(jdbc, new BCryptPasswordEncoder());
        roles = new RolService(jdbc);
        bitacora = new BitacoraService(jdbc);
        transaccion = new TransactionTemplate(new DataSourceTransactionManager(pool));
    }

    @AfterAll
    static void limpiar() {
        if (pool != null) pool.close();
        if (!esquemaCreado) return;
        try (Connection admin = DriverManager.getConnection(URL, USUARIO, CLAVE);
                Statement s = admin.createStatement()) {
            s.execute("DROP SCHEMA IF EXISTS " + esquema + " CASCADE");
        } catch (SQLException e) {
            System.err.println("No se pudo limpiar " + esquema + ": " + e.getMessage());
        }
    }

    /** La carrera del último administrador puede desactivar al gerente seed. */
    @BeforeEach
    void restaurarActorAdministrador() {
        jdbc.sql("UPDATE usuario SET activo = true, rol_id = :rol WHERE id = :id")
                .param("rol", ROL_GERENTE)
                .param("id", GERENTE)
                .update();
    }

    @Test
    @DisplayName("Alta, edición, rol, estado y no-op usan bcrypt y auditan sin PII ni secretos")
    void cicloDeUsuario() {
        String nombre = "qa_" + UUID.randomUUID().toString().substring(0, 8);
        String claveInicial = "Clave-inicial-123!";
        UsuarioDto creado = tx(() -> usuarios.crear(
                new CrearUsuarioRequest(nombre, nombre + "@example.test", ROL_RECEPCION, claveInicial), ADMIN));

        String hash = jdbc.sql("SELECT clave_hash FROM usuario WHERE id = :id")
                .param("id", creado.id()).query(String.class).single();
        assertTrue(hash.startsWith("$2"));
        assertNotEquals(claveInicial, hash);
        assertTrue(new BCryptPasswordEncoder().matches(claveInicial, hash));

        UsuarioDto editado = tx(() -> usuarios.actualizar(creado.id(),
                new ActualizarUsuarioRequest(nombre + "_editado", "nuevo@example.test"), ADMIN));
        assertEquals(nombre + "_editado", editado.nombreUsuario());
        int auditoriasAntesNoOp = auditorias(creado.id());
        tx(() -> usuarios.actualizar(creado.id(),
                new ActualizarUsuarioRequest(nombre + "_editado", "nuevo@example.test"), ADMIN));
        assertEquals(auditoriasAntesNoOp, auditorias(creado.id()));

        UsuarioDto conRol = tx(() -> usuarios.asignarRol(
                creado.id(), new AsignarRolRequest(ROL_GERENTE), ADMIN));
        assertEquals(ROL_GERENTE, conRol.rolId());
        UsuarioDto inactivo = tx(() -> usuarios.cambiarEstado(
                creado.id(), new CambiarEstadoUsuarioRequest(false), ADMIN));
        assertFalse(inactivo.activo());

        List<BitacoraDto> entradas = bitacora.listar("usuario", creado.id(), null, null, 50);
        assertEquals(4, entradas.size());
        for (String accion : List.of("DESACTIVAR", "ASIGNAR_ROL", "MODIFICAR", "CREAR")) {
            assertEquals(1, entradas.stream().filter(e -> accion.equals(e.accion())).count());
        }
        String auditoria = entradas.toString().toLowerCase();
        assertFalse(auditoria.contains(claveInicial.toLowerCase()));
        assertFalse(auditoria.contains("nuevo@example.test"));
        assertFalse(auditoria.contains(nombre.toLowerCase()));
        assertFalse(auditoria.contains("token"));
    }

    @Test
    @DisplayName("Antiescalación y las identidades SISTEMA están protegidas")
    void antiescalacionYSistema() {
        UsuarioAutenticado recepcion = new UsuarioAutenticado(
                UUID.fromString("00000000-0000-0000-0000-000000000802"), "recepcion", List.of());
        assertThrows(AccesoDenegadoException.class, () -> tx(() -> usuarios.crear(
                new CrearUsuarioRequest("intruso", "intruso@example.test", ROL_GERENTE, "Clave-segura-123"),
                recepcion)));
        assertThrows(ConflictoOperacionException.class, () -> tx(() -> usuarios.cambiarEstado(
                SISTEMA, new CambiarEstadoUsuarioRequest(true), ADMIN)));
        assertThrows(ConflictoOperacionException.class, () -> tx(() -> usuarios.asignarRol(
                SISTEMA, new AsignarRolRequest(ROL_RECEPCION), ADMIN)));
        assertThrows(ConflictoOperacionException.class, () -> tx(() -> roles.cambiarPermisos(
                UsuarioService.ROL_SISTEMA, new CambiarPermisosRequest(List.of()), ADMIN)));
    }

    @Test
    @DisplayName("Dos desactivaciones simultáneas no pueden eliminar al último administrador")
    void carreraUltimoAdministrador() throws Exception {
        String nombre = "admin_" + UUID.randomUUID().toString().substring(0, 8);
        UsuarioDto segundo = tx(() -> usuarios.crear(
                new CrearUsuarioRequest(nombre, nombre + "@example.test", ROL_GERENTE, "Clave-segura-123"),
                ADMIN));
        UsuarioAutenticado actorSegundo =
                new UsuarioAutenticado(segundo.id(), segundo.nombreUsuario(), Permisos.VALIDOS);
        CountDownLatch salida = new CountDownLatch(1);

        try (var ejecutor = Executors.newFixedThreadPool(2)) {
            Future<Boolean> uno = ejecutor.submit(() -> intentar(salida,
                    () -> usuarios.cambiarEstado(segundo.id(), new CambiarEstadoUsuarioRequest(false), ADMIN)));
            Future<Boolean> dos = ejecutor.submit(() -> intentar(salida,
                    () -> usuarios.cambiarEstado(GERENTE, new CambiarEstadoUsuarioRequest(false), actorSegundo)));
            salida.countDown();

            int exitos = (uno.get() ? 1 : 0) + (dos.get() ? 1 : 0);
            assertEquals(1, exitos);
        }
        long administradores = jdbc.sql("""
                SELECT count(*) FROM usuario u JOIN rol r ON r.id = u.rol_id
                 WHERE u.activo AND 'USUARIO_ADMINISTRAR' = ANY(r.permisos)
                """).query(Long.class).single();
        assertTrue(administradores >= 1);
    }

    @Test
    @DisplayName("Dos reasignaciones simultáneas conservan un administrador y rechazan una operación")
    void carreraReasignacionDeAdministradores() throws Exception {
        UsuarioDto uno = nuevoAdministrador("reasigna_a_");
        UsuarioDto dos = nuevoAdministrador("reasigna_b_");
        UsuarioAutenticado actorUno = new UsuarioAutenticado(uno.id(), uno.nombreUsuario(), Permisos.VALIDOS);
        UsuarioAutenticado actorDos = new UsuarioAutenticado(dos.id(), dos.nombreUsuario(), Permisos.VALIDOS);
        CountDownLatch salida = new CountDownLatch(1);

        try (var ejecutor = Executors.newFixedThreadPool(2)) {
            Future<Boolean> primera = ejecutor.submit(() -> intentar(salida,
                    () -> usuarios.asignarRol(dos.id(), new AsignarRolRequest(ROL_RECEPCION), actorUno)));
            Future<Boolean> segunda = ejecutor.submit(() -> intentar(salida,
                    () -> usuarios.asignarRol(uno.id(), new AsignarRolRequest(ROL_RECEPCION), actorDos)));
            salida.countDown();
            assertEquals(1, (primera.get() ? 1 : 0) + (segunda.get() ? 1 : 0));
        }
        assertTrue(administradoresActivos() >= 1);
    }

    @Test
    @DisplayName("Dos retiradas simultáneas de permiso conservan un administrador y rechazan una operación")
    void carreraRetiradaDePermiso() throws Exception {
        UUID rolA = UUID.randomUUID();
        UUID rolB = UUID.randomUUID();
        UUID usuarioA = insertarAdministrador(rolA, "rol_qa_a_" + rolA.toString().substring(0, 6));
        UUID usuarioB = insertarAdministrador(rolB, "rol_qa_b_" + rolB.toString().substring(0, 6));
        UsuarioAutenticado actorA = new UsuarioAutenticado(usuarioA, nombre(usuarioA),
                List.of("USUARIO_ADMINISTRAR"));
        UsuarioAutenticado actorB = new UsuarioAutenticado(usuarioB, nombre(usuarioB),
                List.of("USUARIO_ADMINISTRAR"));
        CountDownLatch salida = new CountDownLatch(1);

        try (var ejecutor = Executors.newFixedThreadPool(2)) {
            Future<Boolean> primera = ejecutor.submit(() -> intentar(salida,
                    () -> roles.cambiarPermisos(rolB, new CambiarPermisosRequest(List.of()), actorA)));
            Future<Boolean> segunda = ejecutor.submit(() -> intentar(salida,
                    () -> roles.cambiarPermisos(rolA, new CambiarPermisosRequest(List.of()), actorB)));
            salida.countDown();
            assertEquals(1, (primera.get() ? 1 : 0) + (segunda.get() ? 1 : 0));
        }
        assertTrue(administradoresActivos() >= 1);
    }

    @Test
    @DisplayName("La lectura redacta campos sensibles legados y conserva los operativos")
    void redaccionLegada() {
        UUID entidad = UUID.randomUUID();
        insertarBitacora(entidad, "correo", "antes@example.test", "despues@example.test");
        insertarBitacora(entidad, "token_acceso", "abc", "def");
        insertarBitacora(entidad, "estado", "PENDIENTE", "CONFIRMADA");

        List<BitacoraDto> entradas = bitacora.listar("legado", entidad, null, null, 20);
        BitacoraDto correo = porCampo(entradas, "correo");
        BitacoraDto token = porCampo(entradas, "token_acceso");
        BitacoraDto estado = porCampo(entradas, "estado");
        assertEquals("[REDACTADO]", correo.valorAnterior());
        assertEquals("[REDACTADO]", correo.valorNuevo());
        assertEquals("[REDACTADO]", token.valorAnterior());
        assertEquals("[REDACTADO]", token.valorNuevo());
        assertEquals("PENDIENTE", estado.valorAnterior());
        assertEquals("CONFIRMADA", estado.valorNuevo());
    }

    private static boolean intentar(CountDownLatch salida, Runnable operacion) throws InterruptedException {
        salida.await();
        try {
            transaccion.executeWithoutResult(estado -> operacion.run());
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static <T> T tx(java.util.function.Supplier<T> accion) {
        return transaccion.execute(estado -> accion.get());
    }

    private static int auditorias(UUID id) {
        return jdbc.sql("SELECT count(*) FROM bitacora WHERE entidad = 'usuario' AND entidad_id = :id")
                .param("id", id).query(Long.class).single().intValue();
    }

    private static UsuarioDto nuevoAdministrador(String prefijo) {
        String nombre = prefijo + UUID.randomUUID().toString().substring(0, 8);
        return tx(() -> usuarios.crear(new CrearUsuarioRequest(
                nombre, nombre + "@example.test", ROL_GERENTE, "Clave-segura-123"), ADMIN));
    }

    private static UUID insertarAdministrador(UUID rol, String nombreRol) {
        UUID id = UUID.randomUUID();
        String nombre = "usuario_" + id.toString().substring(0, 8);
        jdbc.sql("INSERT INTO rol (id, nombre, permisos) VALUES (:id, :nombre, ARRAY['USUARIO_ADMINISTRAR'])")
                .param("id", rol).param("nombre", nombreRol).update();
        jdbc.sql("""
                INSERT INTO usuario (id, rol_id, nombre_usuario, correo, activo, clave_hash)
                VALUES (:id, :rol, :nombre, :correo, true, :hash)
                """)
                .param("id", id).param("rol", rol).param("nombre", nombre)
                .param("correo", nombre + "@example.test")
                .param("hash", new BCryptPasswordEncoder().encode("Clave-segura-123")).update();
        return id;
    }

    private static String nombre(UUID usuario) {
        return jdbc.sql("SELECT nombre_usuario FROM usuario WHERE id = :id")
                .param("id", usuario).query(String.class).single();
    }

    private static long administradoresActivos() {
        return jdbc.sql("""
                SELECT count(*) FROM usuario u JOIN rol r ON r.id = u.rol_id
                 WHERE u.activo AND 'USUARIO_ADMINISTRAR' = ANY(r.permisos)
                """).query(Long.class).single();
    }

    private static void insertarBitacora(UUID entidad, String campo, String anterior, String nuevo) {
        jdbc.sql("""
                INSERT INTO bitacora
                    (id, usuario_id, entidad, entidad_id, campo, valor_anterior, valor_nuevo, accion)
                VALUES (:id, :actor, 'legado', :entidad, :campo, :anterior, :nuevo, 'MODIFICAR')
                """)
                .param("id", UUID.randomUUID()).param("actor", GERENTE).param("entidad", entidad)
                .param("campo", campo).param("anterior", anterior).param("nuevo", nuevo).update();
    }

    private static BitacoraDto porCampo(List<BitacoraDto> entradas, String campo) {
        return entradas.stream().filter(e -> campo.equals(e.campo())).findFirst().orElseThrow();
    }

    private static String entorno(String nombre, String porDefecto) {
        String valor = System.getenv(nombre);
        return valor == null || valor.isBlank() ? porDefecto : valor;
    }
}

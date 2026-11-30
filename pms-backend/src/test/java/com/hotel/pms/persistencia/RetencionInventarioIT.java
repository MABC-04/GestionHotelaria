package com.hotel.pms.persistencia;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.postgresql.ds.PGSimpleDataSource;

@DisplayName("D0.1: retenciones por habitación en PostgreSQL")
@EnabledIf("postgresDisponible")
class RetencionInventarioIT {

    private static final String URL = entorno("PMS_TEST_DB_URL", "jdbc:postgresql://localhost:5432/postgres");
    private static final String USUARIO = entorno("PMS_DB_USER", "postgres");
    private static final String CLAVE = entorno("PMS_DB_PASSWORD", "postgres");

    private static final UUID PROPIEDAD = uuid("00000000-0000-0000-0000-000000000001");
    private static final UUID TIPO = uuid("00000000-0000-0000-0000-000000000101");
    private static final UUID HABITACION = uuid("00000000-0000-0000-0000-000000000201");
    private static final UUID POLITICA = uuid("00000000-0000-0000-0000-000000000302");
    private static final UUID TARIFA = uuid("00000000-0000-0000-0000-000000000401");
    private static final UUID CANAL = uuid("00000000-0000-0000-0000-000000000501");
    private static final UUID HUESPED = uuid("00000000-0000-0000-0000-000000000601");

    private static String esquema;
    private static boolean esquemaCreado;
    private static PGSimpleDataSource fuente;

    static boolean postgresDisponible() {
        try (Connection ignored = DriverManager.getConnection(URL, USUARIO, CLAVE)) {
            return true;
        } catch (SQLException e) {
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
            Assumptions.assumeTrue(false, "PostgreSQL no disponible: " + e.getMessage());
            return;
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
                .load()
                .migrate();
    }

    @AfterAll
    static void limpiar() {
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
    @DisplayName("Flyway llega a V11 y PostgreSQL conserva el TTL exacto de diez minutos")
    void creaConTtlExactoEIdempotenciaPorToken() throws SQLException {
        UUID id = UUID.randomUUID();
        String token = "ttl-" + id;
        crearRetencion(id, token, "2035-01-10", "2035-01-12");
        crearRetencion(id, token, "2035-01-10", "2035-01-12");

        try (Connection conexion = fuente.getConnection();
                PreparedStatement ps = conexion.prepareStatement("""
                        SELECT count(*), bool_and(expira_en = creada_en + interval '10 minutes'),
                               bool_and(cantidad = 1), min(estado)
                          FROM retencion_inventario WHERE token_sesion = ?
                        """)) {
            ps.setString(1, token);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                assertEquals(1, rs.getInt(1));
                assertTrue(rs.getBoolean(2));
                assertTrue(rs.getBoolean(3));
                assertEquals("ACTIVA", rs.getString(4));
            }
        }
        assertEquals(11, escalarEntero("SELECT count(*) FROM flyway_schema_history"));
    }

    @Test
    @DisplayName("El token solo es idempotente para el mismo payload y el rechazo es atómico")
    void tokenReutilizadoConOtroPayloadNoMutaLaRetencion() throws SQLException {
        UUID id = UUID.randomUUID();
        String token = "payload-" + id;
        crearRetencion(id, token, "2035-01-20", "2035-01-22");

        SQLException error = assertThrows(SQLException.class,
                () -> crearRetencion(id, token, "2035-01-20", "2035-01-23"));

        assertEquals("23505", error.getSQLState());
        assertEquals(1, escalarEntero("SELECT count(*) FROM retencion_inventario"
                + " WHERE token_sesion = '" + token + "'"));
        assertEquals("2035-01-22", escalarTexto("SELECT fecha_salida::text FROM retencion_inventario"
                + " WHERE token_sesion = '" + token + "'"));
        assertEquals("ACTIVA", estado(id));
    }

    @Test
    @DisplayName("Liberar y consumir son idempotentes; consumir exige línea coherente")
    void liberaYConsumeIdempotentemente() throws SQLException {
        UUID liberada = UUID.randomUUID();
        crearRetencion(liberada, "lib-" + liberada, "2035-02-01", "2035-02-03");
        ejecutar("SELECT liberar_retencion(?, NULL)", liberada);
        ejecutar("SELECT liberar_retencion(?, NULL)", liberada);
        assertEquals("LIBERADA", estado(liberada));

        UUID reserva = crearReserva("PENDIENTE", "2035-03-01", "2035-03-04");
        UUID retencion = UUID.randomUUID();
        crearRetencion(retencion, "con-" + retencion, "2035-03-01", "2035-03-04");
        ejecutar("SELECT vincular_retencion(?, ?)", retencion, reserva);
        crearGarantia(reserva, "TARJETA");
        crearLinea(reserva, "2035-03-01", "2035-03-04");
        ejecutar("SELECT consumir_retencion(?, ?)", retencion, reserva);
        ejecutar("SELECT consumir_retencion(?, ?)", retencion, reserva);
        assertEquals("CONSUMIDA", estado(retencion));
    }

    @Test
    @DisplayName("La primera línea vinculada propia se admite y cualquier bypass ajeno se rechaza")
    void lineaPropiaAdmitidaYBypassIncompatibleRechazado() throws SQLException {
        UUID propia = crearReserva("PENDIENTE", "2035-03-10", "2035-03-12");
        UUID retencion = UUID.randomUUID();
        crearRetencion(retencion, "propia-" + retencion, "2035-03-10", "2035-03-12");
        ejecutar("SELECT vincular_retencion(?, ?)", retencion, propia);
        crearGarantia(propia, "TARJETA");
        crearLinea(propia, "2035-03-10", "2035-03-12");
        assertEquals(1, escalarEntero("SELECT count(*) FROM reserva_habitacion"
                + " WHERE reserva_id = '" + propia + "'::uuid"));

        UUID ajena = crearReserva("PENDIENTE", "2035-03-10", "2035-03-12");
        crearGarantia(ajena, "TARJETA");
        SQLException error = assertThrows(SQLException.class,
                () -> crearLinea(ajena, "2035-03-10", "2035-03-12"));
        assertEquals("23P01", error.getSQLState());
        assertEquals(0, escalarEntero("SELECT count(*) FROM reserva_habitacion"
                + " WHERE reserva_id = '" + ajena + "'::uuid"));
        assertEquals("ACTIVA", estado(retencion));
    }

    @Test
    @DisplayName("SIN_GARANTIA consume al insertar la línea")
    void sinGarantiaConsumeAlCrear() throws SQLException {
        UUID reserva = crearReserva("PENDIENTE", "2035-04-01", "2035-04-02");
        UUID retencion = UUID.randomUUID();
        crearRetencion(retencion, "sg-" + retencion, "2035-04-01", "2035-04-02");
        ejecutar("SELECT vincular_retencion(?, ?)", retencion, reserva);
        crearGarantia(reserva, "SIN_GARANTIA");
        crearLinea(reserva, "2035-04-01", "2035-04-02");
        assertEquals("CONSUMIDA", estado(retencion));
        assertEquals(0, escalarEntero("""
                SELECT count(*) FROM bitacora
                 WHERE entidad_id = '%s'::uuid AND accion = 'EXPIRAR'
                """.formatted(reserva)));
    }

    @Test
    @DisplayName("Confirmar consume y cancelar libera la retención propia")
    void transicionesDeReservaGobiernanRetencion() throws SQLException {
        UUID confirmada = crearReserva("PENDIENTE", "2035-04-10", "2035-04-12");
        UUID retencionConfirmada = UUID.randomUUID();
        crearRetencion(retencionConfirmada, "conf-" + retencionConfirmada,
                "2035-04-10", "2035-04-12");
        ejecutar("SELECT vincular_retencion(?, ?)", retencionConfirmada, confirmada);
        crearGarantia(confirmada, "TARJETA");
        crearLinea(confirmada, "2035-04-10", "2035-04-12");
        ejecutar("UPDATE reserva SET estado = 'CONFIRMADA' WHERE id = ?", confirmada);
        assertEquals("CONSUMIDA", estado(retencionConfirmada));

        UUID cancelada = crearReserva("PENDIENTE", "2035-04-15", "2035-04-17");
        UUID retencionCancelada = UUID.randomUUID();
        crearRetencion(retencionCancelada, "canc-" + retencionCancelada,
                "2035-04-15", "2035-04-17");
        ejecutar("SELECT vincular_retencion(?, ?)", retencionCancelada, cancelada);
        crearGarantia(cancelada, "TARJETA");
        crearLinea(cancelada, "2035-04-15", "2035-04-17");
        ejecutar("UPDATE reserva SET estado = 'CANCELADA' WHERE id = ?", cancelada);
        assertEquals("LIBERADA", estado(retencionCancelada));
    }

    @Test
    @DisplayName("Una activa vencida deja de bloquear y el job expira reserva garantizada")
    void vencimientoEfectivoYJobAtomico() throws SQLException {
        UUID reserva = crearReserva("PENDIENTE", "2035-05-01", "2035-05-03");
        UUID retencion = UUID.randomUUID();
        crearRetencion(retencion, "ven-" + retencion, "2035-05-01", "2035-05-03");
        ejecutar("SELECT vincular_retencion(?, ?)", retencion, reserva);
        crearGarantia(reserva, "TARJETA");
        crearLinea(reserva, "2035-05-01", "2035-05-03");
        envejecer(retencion);

        assertEquals("EXPIRADA", escalarTexto(
                "SELECT estado_efectivo_retencion('" + retencion + "'::uuid)"));
        assertEquals(1, disponibles("2035-05-01", "2035-05-03"),
                "una ACTIVA vencida deja de excluir la habitación aun antes del job");
        SQLException error = assertThrows(SQLException.class,
                () -> ejecutar("SELECT consumir_retencion(?, ?)", retencion, reserva));
        assertEquals("55000", error.getSQLState());
        assertEquals("ACTIVA", estado(retencion),
                "el error de consumo revierte atómicamente la expiración física de esa sentencia");

        assertEquals(1, escalarEntero("SELECT expirar_retenciones(10)"));
        assertEquals("EXPIRADA", estado(retencion));
        assertEquals("EXPIRADA", escalarTexto(
                "SELECT estado FROM reserva WHERE id = '" + reserva + "'::uuid"));
        assertEquals(0, escalarEntero("""
                SELECT count(*) FROM reserva_habitacion
                 WHERE reserva_id = '%s'::uuid AND estado_activo
                """.formatted(reserva)));
        assertAuditoriaExpiracionUnica(reserva);
        assertEquals(0, escalarEntero("SELECT expirar_retenciones(10)"));
        assertAuditoriaExpiracionUnica(reserva);

        crearRetencion(UUID.randomUUID(), "reuso-" + retencion, "2035-05-01", "2035-05-03");
    }

    @Test
    @DisplayName("Confirmar con la retención vencida persiste EXPIRADA y libera la línea")
    void confirmarVencidaExpiraReservaSinConfirmacionParcial() throws SQLException {
        UUID reserva = crearReserva("PENDIENTE", "2035-06-01", "2035-06-03");
        UUID retencion = UUID.randomUUID();
        crearRetencion(retencion, "confirmar-vencida-" + retencion, "2035-06-01", "2035-06-03");
        ejecutar("SELECT vincular_retencion(?, ?)", retencion, reserva);
        crearGarantia(reserva, "TARJETA");
        crearLinea(reserva, "2035-06-01", "2035-06-03");
        envejecer(retencion);

        ejecutar("UPDATE reserva SET estado = 'CONFIRMADA' WHERE id = ?", reserva);

        assertEquals("EXPIRADA", escalarTexto(
                "SELECT estado FROM reserva WHERE id = '" + reserva + "'::uuid"));
        assertEquals("EXPIRADA", estado(retencion));
        assertEquals(0, escalarEntero("SELECT count(*) FROM reserva_habitacion"
                + " WHERE reserva_id = '" + reserva + "'::uuid AND estado_activo"));
        assertAuditoriaExpiracionUnica(reserva);
        assertEquals(0, escalarEntero("SELECT expirar_retenciones(10)"));
        assertAuditoriaExpiracionUnica(reserva);
    }

    @Test
    @DisplayName("Dos retenciones concurrentes: una gana y otra recibe 23P01")
    void carreraRetencionRetencion() throws Exception {
        ResultadoCarrera resultado = competir(
                conexion -> crearRetencion(conexion, UUID.randomUUID(), "rr-a-" + UUID.randomUUID(),
                        "2036-01-01", "2036-01-04"),
                conexion -> crearRetencion(conexion, UUID.randomUUID(), "rr-b-" + UUID.randomUUID(),
                        "2036-01-01", "2036-01-04"));
        assertEquals(1, resultado.exitos());
        assertEquals(1, resultado.conflictos());
    }

    @Test
    @DisplayName("Reserva contra retención se serializa por habitación y conserva 23P01")
    void carreraReservaRetencion() throws Exception {
        UUID reserva = crearReserva("CONFIRMADA", "2036-02-01", "2036-02-05");
        ResultadoCarrera resultado = competir(
                conexion -> crearLinea(conexion, reserva, "2036-02-01", "2036-02-05"),
                conexion -> crearRetencion(conexion, UUID.randomUUID(), "rh-" + UUID.randomUUID(),
                        "2036-02-01", "2036-02-05"));
        assertEquals(1, resultado.exitos());
        assertEquals(1, resultado.conflictos());
    }

    private static ResultadoCarrera competir(Operacion primera, Operacion segunda) throws Exception {
        CyclicBarrier barrera = new CyclicBarrier(2);
        ExecutorService ejecutor = Executors.newFixedThreadPool(2);
        try {
            Future<String> uno = ejecutor.submit(() -> ejecutarConcurrente(primera, barrera));
            Future<String> dos = ejecutor.submit(() -> ejecutarConcurrente(segunda, barrera));
            String a = uno.get(20, TimeUnit.SECONDS);
            String b = dos.get(20, TimeUnit.SECONDS);
            return new ResultadoCarrera(
                    ("OK".equals(a) ? 1 : 0) + ("OK".equals(b) ? 1 : 0),
                    ("23P01".equals(a) ? 1 : 0) + ("23P01".equals(b) ? 1 : 0));
        } finally {
            ejecutor.shutdownNow();
        }
    }

    private static String ejecutarConcurrente(Operacion operacion, CyclicBarrier barrera) throws Exception {
        try (Connection conexion = fuente.getConnection()) {
            conexion.setAutoCommit(false);
            barrera.await(10, TimeUnit.SECONDS);
            try {
                operacion.ejecutar(conexion);
                conexion.commit();
                return "OK";
            } catch (SQLException e) {
                conexion.rollback();
                return e.getSQLState();
            }
        }
    }

    private static UUID crearReserva(String estado, String entrada, String salida) throws SQLException {
        UUID id = UUID.randomUUID();
        try (Connection conexion = fuente.getConnection();
                PreparedStatement ps = conexion.prepareStatement("""
                        INSERT INTO reserva (
                            id, propiedad_id, titular_id, canal_id, politica_cancelacion_id,
                            codigo_confirmacion, fecha_entrada, fecha_salida, adultos, estado, total
                        ) VALUES (?, ?, ?, ?, ?, ?, ?::date, ?::date, 1, ?, 0)
                        """)) {
            ps.setObject(1, id);
            ps.setObject(2, PROPIEDAD);
            ps.setObject(3, HUESPED);
            ps.setObject(4, CANAL);
            ps.setObject(5, POLITICA);
            ps.setString(6, codigo());
            ps.setString(7, entrada);
            ps.setString(8, salida);
            ps.setString(9, estado);
            ps.executeUpdate();
        }
        return id;
    }

    private static void crearGarantia(UUID reserva, String tipo) throws SQLException {
        try (Connection conexion = fuente.getConnection();
                PreparedStatement ps = conexion.prepareStatement("""
                        INSERT INTO garantia (
                            id, reserva_id, tipo, monto, autorizada_en, hora_limite_liberacion
                        ) VALUES (?, ?, ?, 0,
                                  CASE WHEN ? = 'SIN_GARANTIA' THEN NULL ELSE now() END,
                                  CASE WHEN ? = 'SIN_GARANTIA' THEN now() + interval '1 hour' ELSE NULL END)
                        """)) {
            ps.setObject(1, UUID.randomUUID());
            ps.setObject(2, reserva);
            ps.setString(3, tipo);
            ps.setString(4, tipo);
            ps.setString(5, tipo);
            ps.executeUpdate();
        }
    }

    private static void crearLinea(UUID reserva, String entrada, String salida) throws SQLException {
        try (Connection conexion = fuente.getConnection()) {
            crearLinea(conexion, reserva, entrada, salida);
        }
    }

    private static void crearLinea(Connection conexion, UUID reserva, String entrada, String salida)
            throws SQLException {
        try (PreparedStatement ps = conexion.prepareStatement("""
                INSERT INTO reserva_habitacion (
                    id, reserva_id, habitacion_id, tipo_habitacion_id, tarifa_id,
                    fecha_entrada, fecha_salida, precio_total
                ) VALUES (?, ?, ?, ?, ?, ?::date, ?::date, 0)
                """)) {
            ps.setObject(1, UUID.randomUUID());
            ps.setObject(2, reserva);
            ps.setObject(3, HABITACION);
            ps.setObject(4, TIPO);
            ps.setObject(5, TARIFA);
            ps.setString(6, entrada);
            ps.setString(7, salida);
            ps.executeUpdate();
        }
    }

    private static void crearRetencion(UUID id, String token, String entrada, String salida)
            throws SQLException {
        try (Connection conexion = fuente.getConnection()) {
            crearRetencion(conexion, id, token, entrada, salida);
        }
    }

    private static void crearRetencion(Connection conexion, UUID id, String token,
            String entrada, String salida) throws SQLException {
        try (PreparedStatement ps = conexion.prepareStatement(
                "SELECT crear_retencion(?, ?, ?, NULL, ?::date, ?::date, ?)")) {
            ps.setObject(1, id);
            ps.setObject(2, HABITACION);
            ps.setObject(3, TIPO);
            ps.setString(4, entrada);
            ps.setString(5, salida);
            ps.setString(6, token);
            ps.execute();
        }
    }

    private static void envejecer(UUID retencion) throws SQLException {
        try (Connection conexion = fuente.getConnection();
                Statement sentencia = conexion.createStatement()) {
            sentencia.execute("ALTER TABLE retencion_inventario DISABLE TRIGGER USER");
            try (PreparedStatement ps = conexion.prepareStatement("""
                    UPDATE retencion_inventario
                       SET creada_en = now() - interval '11 minutes',
                           expira_en = now() - interval '1 minute'
                     WHERE id = ?
                    """)) {
                ps.setObject(1, retencion);
                ps.executeUpdate();
            } finally {
                sentencia.execute("ALTER TABLE retencion_inventario ENABLE TRIGGER USER");
            }
        }
    }

    private static void ejecutar(String sql, Object... parametros) throws SQLException {
        try (Connection conexion = fuente.getConnection();
                PreparedStatement ps = conexion.prepareStatement(sql)) {
            for (int i = 0; i < parametros.length; i++) {
                ps.setObject(i + 1, parametros[i]);
            }
            ps.execute();
        }
    }

    private static String estado(UUID retencion) throws SQLException {
        return escalarTexto("SELECT estado FROM retencion_inventario WHERE id = '" + retencion + "'::uuid");
    }

    private static void assertAuditoriaExpiracionUnica(UUID reserva) throws SQLException {
        assertEquals(1, escalarEntero("""
                SELECT count(*) FROM bitacora
                 WHERE entidad_id = '%s'::uuid AND accion = 'EXPIRAR'
                """.formatted(reserva)));
        assertEquals(1, escalarEntero("""
                SELECT count(*)
                  FROM bitacora
                 WHERE entidad = 'reserva'
                   AND entidad_id = '%s'::uuid
                   AND campo = 'estado'
                   AND valor_anterior = 'PENDIENTE'
                   AND valor_nuevo = 'EXPIRADA'
                   AND accion = 'EXPIRAR'
                   AND usuario_id = '00000000-0000-0000-0000-000000000803'::uuid
                   AND fecha IS NOT NULL
                """.formatted(reserva)));
    }

    private static int escalarEntero(String sql) throws SQLException {
        try (Connection conexion = fuente.getConnection();
                Statement sentencia = conexion.createStatement();
                ResultSet rs = sentencia.executeQuery(sql)) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private static int disponibles(String entrada, String salida) throws SQLException {
        return escalarEntero("""
                SELECT count(*) FROM habitacion h
                 WHERE h.id = '%s'::uuid
                   AND NOT EXISTS (
                       SELECT 1 FROM retencion_inventario ri
                        WHERE ri.habitacion_id = h.id
                          AND ri.estado = 'ACTIVA'
                          AND ri.expira_en > CURRENT_TIMESTAMP
                          AND daterange(ri.fecha_entrada, ri.fecha_salida, '[)')
                              && daterange(DATE '%s', DATE '%s', '[)')
                   )
                """.formatted(HABITACION, entrada, salida));
    }

    private static String escalarTexto(String sql) throws SQLException {
        try (Connection conexion = fuente.getConnection();
                Statement sentencia = conexion.createStatement();
                ResultSet rs = sentencia.executeQuery(sql)) {
            rs.next();
            return rs.getString(1);
        }
    }

    private static String codigo() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
    }

    private static UUID uuid(String valor) {
        return UUID.fromString(valor);
    }

    private static String entorno(String nombre, String porDefecto) {
        String valor = System.getenv(nombre);
        return valor == null || valor.isBlank() ? porDefecto : valor;
    }

    @FunctionalInterface
    private interface Operacion {
        void ejecutar(Connection conexion) throws SQLException;
    }

    private record ResultadoCarrera(int exitos, int conflictos) {
    }
}

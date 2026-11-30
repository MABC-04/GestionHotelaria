package com.hotel.pms.huesped;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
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

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import com.hotel.pms.comun.AccesoDenegadoException;
import com.hotel.pms.seguridad.UsuarioAutenticado;

/** Perfil e historial del huésped y restricciones RN-15 (S4). */
@DisplayName("Perfil de huésped en PostgreSQL real (S4)")
@EnabledIf("postgresDisponible")
class HuespedIT {

    private static final String URL = entorno("PMS_TEST_DB_URL", "jdbc:postgresql://localhost:5432/postgres");
    private static final String USUARIO = entorno("PMS_DB_USER", "postgres");
    private static final String CLAVE = entorno("PMS_DB_PASSWORD", "postgres");
    private static final UUID HAB_101 = UUID.fromString("00000000-0000-0000-0000-000000000201");
    private static final UUID TITULAR = UUID.fromString("00000000-0000-0000-0000-000000000601");
    private static final UUID GERENTE = UUID.fromString("00000000-0000-0000-0000-000000000801");
    private static final UsuarioAutenticado AUTORIZADO =
            new UsuarioAutenticado(GERENTE, "gerente", List.of("RESERVA_MODIFICAR"));

    private static String esquema;
    private static boolean esquemaCreado;
    private static HikariDataSource pool;
    private static HuespedService servicio;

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
        configuracion.setPoolName("pms-it-huesped");
        configuracion.setConnectionInitSql("SET search_path TO " + esquema + ", public");
        pool = new HikariDataSource(configuracion);
        servicio = new HuespedService(JdbcClient.create(pool));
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
    @DisplayName("HU-09: historial usa estancias reales pasadas, excluye actual y futura sin duplicados")
    void perfilConHistorialReal() {
        ReservaPrueba actual = crearReserva(LocalDate.of(2026, 9, 10), LocalDate.of(2026, 9, 13),
                "FINALIZADA", new BigDecimal("348.00"));
        crearEstancia(actual, "2026-09-10T15:00:00Z", "2026-09-13T12:00:00Z");
        ReservaPrueba pasada = crearReserva(LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 3),
                "FINALIZADA", new BigDecimal("232.00"));
        crearEstancia(pasada, "2026-08-01T15:00:00Z", "2026-08-03T12:00:00Z");
        ReservaPrueba futura = crearReserva(LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 22),
                "FINALIZADA", new BigDecimal("232.00"));
        crearEstancia(futura, "2026-12-20T15:00:00Z", "2026-12-22T12:00:00Z");
        ReservaPrueba enCasa = crearReserva(LocalDate.of(2026, 11, 29), LocalDate.of(2026, 12, 2),
                "EN_CASA", new BigDecimal("348.00"));
        crearEstancia(enCasa, "2026-11-29T15:00:00Z", null);
        ejecutar("UPDATE huesped SET notas = 'Prefiere piso alto' WHERE id = ?", TITULAR);

        HuespedPerfilDto perfil = servicio.perfil(actual.id());

        assertNotNull(perfil);
        assertEquals("Prefiere piso alto", perfil.notas());
        assertEquals(1, perfil.estanciasAnteriores().size());
        assertEquals(pasada.codigo(), perfil.estanciasAnteriores().get(0).codigoConfirmacion());
        assertEquals("101", perfil.estanciasAnteriores().get(0).numeroHabitacion());
        assertEquals(0, new BigDecimal("232.00").compareTo(perfil.estanciasAnteriores().get(0).total()));
    }

    @Test
    @DisplayName("HU-09: actualización autorizada normaliza, audita redactado y no-op no audita")
    void actualizarPerfilAuditaSinDatosSensibles() {
        ReservaPrueba reserva = crearReserva(LocalDate.of(2026, 7, 10), LocalDate.of(2026, 7, 11),
                "FINALIZADA", new BigDecimal("116.00"));

        HuespedPerfilDto actualizado = servicio.actualizar(reserva.id(),
                new ActualizarPerfilHuespedRequest("  Alergia declarada  ", "  Piso alto  "), AUTORIZADO);

        assertEquals("Alergia declarada", actualizado.notas());
        assertEquals("Piso alto", actualizado.preferencias());
        assertEquals(2L, contarAuditoria());
        servicio.actualizar(reserva.id(),
                new ActualizarPerfilHuespedRequest("Alergia declarada", "Piso alto"), AUTORIZADO);
        assertEquals(2L, contarAuditoria(), "un no-op no debe crear entradas");
        List<String> valores = jdbcLista("""
                SELECT valor_anterior || '|' || valor_nuevo
                  FROM bitacora WHERE entidad = 'huesped' ORDER BY campo
                """);
        assertEquals(List.of(
                "[VALOR ANTERIOR]|[VALOR ACTUALIZADO]",
                "[VALOR ANTERIOR]|[VALOR ACTUALIZADO]"), valores);
        assertThrows(AccesoDenegadoException.class, () -> servicio.actualizar(reserva.id(),
                new ActualizarPerfilHuespedRequest("otro", "otro"),
                new UsuarioAutenticado(GERENTE, "gerente", List.of())));
    }

    @Test
    @DisplayName("RN-15: datos personales exigen consentimiento y supresión anonimiza")
    void consentimientoAntesDeTratar() {
        SQLException sinConsentimiento = assertThrows(SQLException.class, () -> insertar(
                UUID.randomUUID(), "sin-consentimiento@hotel.com", false, true, false, false));
        org.junit.jupiter.api.Assertions.assertTrue(sinConsentimiento.getMessage().contains("huesped_consentimiento"));

        SQLException supresionSinAnonimizar = assertThrows(SQLException.class, () -> insertar(
                UUID.randomUUID(), "supresion@hotel.com", true, false, true, false));
        org.junit.jupiter.api.Assertions.assertTrue(supresionSinAnonimizar.getMessage().contains("huesped_supresion"));

        SQLException correoInvalido = assertThrows(SQLException.class, () -> insertar(
                UUID.randomUUID(), "correo-mal", false, false, false, false));
        org.junit.jupiter.api.Assertions.assertTrue(correoInvalido.getMessage().contains("huesped_correo"));
    }

    /** Inserta directamente: el `ReservaService` de V5+ exige una retención previa. */
    private static ReservaPrueba crearReserva(LocalDate entrada, LocalDate salida, String estado, BigDecimal total) {
        UUID id = UUID.randomUUID();
        UUID linea = UUID.randomUUID();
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
        return new ReservaPrueba(id, linea, codigo);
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
                ps.setObject(6, salida == null ? null : OffsetDateTime.parse(salida));
                ps.executeUpdate();
            }
            try (var ps = c.prepareStatement(
                    "INSERT INTO folio (id, estancia_id, estado) VALUES (?, ?, ?)")) {
                ps.setObject(1, UUID.randomUUID());
                ps.setObject(2, estanciaId);
                ps.setString(3, salida == null ? "ABIERTO" : "CERRADO");
                ps.executeUpdate();
            }
            if (salida == null) {
                try (var ps = c.prepareStatement(
                        "UPDATE habitacion SET estado_limpieza = 'OCUPADA' WHERE id = ?")) {
                    ps.setObject(1, HAB_101);
                    ps.executeUpdate();
                }
            }
            c.commit();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static long contarAuditoria() {
        try (Connection c = pool.getConnection();
                var ps = c.prepareStatement("SELECT count(*) FROM bitacora WHERE entidad = 'huesped'");
                var rs = ps.executeQuery()) {
            rs.next();
            return rs.getLong(1);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<String> jdbcLista(String sql) {
        try (Connection c = pool.getConnection();
                var ps = c.prepareStatement(sql);
                var rs = ps.executeQuery()) {
            var resultado = new java.util.ArrayList<String>();
            while (rs.next()) {
                resultado.add(rs.getString(1));
            }
            return resultado;
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void insertar(UUID id, String correo, boolean consentimiento, boolean datosPersonales,
            boolean supresion, boolean anonimizado) throws SQLException {
        try (Connection c = pool.getConnection();
                var ps = c.prepareStatement("""
                        INSERT INTO huesped (id, nombre, correo, consentimiento_datos,
                                             fecha_consentimiento, datos_personales,
                                             solicitud_supresion, datos_anonimizados)
                        VALUES (?, 'Prueba', ?, ?, DATE '2026-01-01', ?, ?, ?)
                        """)) {
            ps.setObject(1, id);
            ps.setString(2, correo);
            ps.setBoolean(3, consentimiento);
            ps.setBoolean(4, datosPersonales);
            ps.setBoolean(5, supresion);
            ps.setBoolean(6, anonimizado);
            ps.executeUpdate();
        }
    }

    private static void ejecutar(String sql, UUID id) {
        try (Connection c = pool.getConnection();
                var ps = c.prepareStatement(sql)) {
            ps.setObject(1, id);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String entorno(String nombre, String porDefecto) {
        String valor = System.getenv(nombre);
        return valor == null || valor.isBlank() ? porDefecto : valor;
    }

    private record ReservaPrueba(UUID id, UUID lineaId, String codigo) {
    }
}

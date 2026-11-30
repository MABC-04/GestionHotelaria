package com.hotel.pms.calendario;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import org.springframework.jdbc.core.simple.JdbcClient;

import com.hotel.pms.seguridad.UsuarioAutenticado;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

@DisplayName("D0.2/HU-17: calendario en PostgreSQL real")
@EnabledIf("postgresDisponible")
class CalendarioIT {

    private static final String URL =
            entorno("PMS_TEST_DB_URL", "jdbc:postgresql://localhost:5432/postgres");
    private static final String USUARIO = entorno("PMS_DB_USER", "postgres");
    private static final String CLAVE = entorno("PMS_DB_PASSWORD", "postgres");
    private static final UUID HAB_101 = uuid("00000000-0000-0000-0000-000000000201");
    private static final UUID HAB_102 = uuid("00000000-0000-0000-0000-000000000202");
    private static final UUID HAB_201 = uuid("00000000-0000-0000-0000-000000000203");
    private static final UUID HAB_202 = uuid("00000000-0000-0000-0000-000000000204");
    private static final UUID TIPO_DOBLE = uuid("00000000-0000-0000-0000-000000000101");
    private static final UUID TIPO_SUITE = uuid("00000000-0000-0000-0000-000000000102");
    private static final UUID TARIFA_DOBLE = uuid("00000000-0000-0000-0000-000000000401");
    private static final UUID TARIFA_SUITE = uuid("00000000-0000-0000-0000-000000000402");
    private static final UsuarioAutenticado AUTORIZADO = new UsuarioAutenticado(
            uuid("00000000-0000-0000-0000-000000000802"),
            "recepcion", List.of("REPORTE_VER"));

    private static String esquema;
    private static boolean esquemaCreado;
    private static HikariDataSource pool;
    private static CalendarioService servicio;
    private static UUID reservaVinculada;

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
        Flyway.configure()
                .dataSource(fuente)
                .locations("classpath:db/migration")
                .schemas(esquema)
                .defaultSchema(esquema)
                .load()
                .migrate();

        HikariConfig configuracion = new HikariConfig();
        configuracion.setDataSource(fuente);
        configuracion.setPoolName("pms-it-calendario");
        configuracion.setConnectionInitSql("SET search_path TO " + esquema + ", public");
        pool = new HikariDataSource(configuracion);
        JdbcClient jdbc = JdbcClient.create(pool);
        servicio = new CalendarioService(jdbc);
        sembrar(jdbc);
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
    @DisplayName("Respeta bordes [), estados visibles y fecha operativa/zona de propiedad")
    void reservasEnRangoSemiabierto() {
        CalendarioDto dto = servicio.consultar(LocalDate.of(2026, 1, 10), 7,
                null, "101", null, AUTORIZADO);
        List<OcupacionCalendarioDto> ocupaciones = dto.habitaciones().get(0).ocupaciones();

        assertEquals(LocalDate.of(2026, 1, 10), dto.desde());
        assertEquals(LocalDate.of(2026, 1, 17), dto.hasta());
        assertEquals(LocalDate.of(2026, 1, 5), dto.fechaOperativa());
        assertEquals("America/Guayaquil", dto.zonaHoraria());
        assertEquals(List.of("PENDIENTE", "CONFIRMADA", "EN_CASA"),
                ocupaciones.stream().map(OcupacionCalendarioDto::estado).toList());
        assertFalse(ocupaciones.stream().anyMatch(o -> o.salida().equals(dto.desde())));
        assertFalse(ocupaciones.stream().anyMatch(o -> o.entrada().equals(dto.hasta())));
        assertFalse(ocupaciones.stream().anyMatch(o -> o.estado().equals("FINALIZADA")));
    }

    @Test
    @DisplayName("Incluye retención activa, excluye vencida y deduplica la vinculada pendiente")
    void retencionesVigentesYDeduplicacion() {
        CalendarioDto dto = servicio.consultar(LocalDate.of(2026, 1, 10), 7,
                null, null, null, AUTORIZADO);

        FilaCalendarioDto doble102 = fila(dto, "102");
        assertEquals(1, doble102.retenciones().size());
        assertEquals(LocalDate.of(2026, 1, 11), doble102.retenciones().get(0).entrada());
        FilaCalendarioDto suite201 = fila(dto, "201");
        assertEquals(1, suite201.ocupaciones().size());
        assertEquals(reservaVinculada, suite201.ocupaciones().get(0).reservaId());
        assertTrue(suite201.retenciones().isEmpty(),
                "La retención propia no debe duplicar la reserva pendiente");
    }

    @Test
    @DisplayName("Filtra por tipo, habitación y estado sin alterar el rango solicitado")
    void filtros() {
        CalendarioDto porTipo = servicio.consultar(LocalDate.of(2026, 1, 10), 14,
                "suite", null, null, AUTORIZADO);
        assertEquals(List.of("201", "202"),
                porTipo.habitaciones().stream().map(FilaCalendarioDto::numero).toList());

        CalendarioDto porPiso = servicio.consultar(LocalDate.of(2026, 1, 10), 14,
                null, 2, null, null, AUTORIZADO);
        assertEquals(List.of("201", "202"),
                porPiso.habitaciones().stream().map(FilaCalendarioDto::numero).toList());

        CalendarioDto porHabitacion = servicio.consultar(LocalDate.of(2026, 1, 10), 7,
                null, HAB_101.toString(), null, AUTORIZADO);
        assertEquals(List.of("101"),
                porHabitacion.habitaciones().stream().map(FilaCalendarioDto::numero).toList());

        CalendarioDto porEstado = servicio.consultar(LocalDate.of(2026, 1, 10), 7,
                null, null, "en_casa", AUTORIZADO);
        assertEquals(1, porEstado.habitaciones().stream()
                .flatMap(f -> f.ocupaciones().stream()).count());
        assertEquals("EN_CASA", porEstado.habitaciones().stream()
                .flatMap(f -> f.ocupaciones().stream()).findFirst().orElseThrow().estado());
    }

    @Test
    @DisplayName("Sin desde usa la fecha operativa de la propiedad")
    void fechaOperativaPorDefecto() {
        CalendarioDto dto = servicio.consultar(null, 14, null, null, null, AUTORIZADO);
        assertEquals(LocalDate.of(2026, 1, 5), dto.desde());
        assertEquals(LocalDate.of(2026, 1, 19), dto.hasta());
    }

    private static FilaCalendarioDto fila(CalendarioDto dto, String numero) {
        return dto.habitaciones().stream()
                .filter(f -> f.numero().equals(numero))
                .findFirst()
                .orElseThrow();
    }

    private static void sembrar(JdbcClient jdbc) {
        insertarReserva(jdbc, HAB_101, TIPO_DOBLE, TARIFA_DOBLE,
                "BORDE01", "CONFIRMADA", "2026-01-08", "2026-01-10");
        insertarReserva(jdbc, HAB_101, TIPO_DOBLE, TARIFA_DOBLE,
                "PEND0001", "PENDIENTE", "2026-01-10", "2026-01-12");
        insertarReserva(jdbc, HAB_101, TIPO_DOBLE, TARIFA_DOBLE,
                "CONF0001", "CONFIRMADA", "2026-01-12", "2026-01-14");
        insertarReserva(jdbc, HAB_101, TIPO_DOBLE, TARIFA_DOBLE,
                "CASA0001", "EN_CASA", "2026-01-14", "2026-01-16");
        insertarReserva(jdbc, HAB_101, TIPO_DOBLE, TARIFA_DOBLE,
                "BORDE02", "CONFIRMADA", "2026-01-17", "2026-01-18");
        insertarReserva(jdbc, HAB_101, TIPO_DOBLE, TARIFA_DOBLE,
                "FINA0001", "FINALIZADA", "2026-01-11", "2026-01-13");

        insertarRetencion(jdbc, UUID.randomUUID(), HAB_102, TIPO_DOBLE, null,
                "2026-01-11", "2026-01-12", "ACTIVA", false);
        insertarRetencion(jdbc, UUID.randomUUID(), HAB_102, TIPO_DOBLE, null,
                "2026-01-13", "2026-01-14", "EXPIRADA", true);

        reservaVinculada = insertarReservaSinLinea(jdbc, "VINC0001", "PENDIENTE",
                "2026-01-15", "2026-01-16");
        insertarRetencion(jdbc, UUID.randomUUID(), HAB_201, TIPO_SUITE,
                reservaVinculada, "2026-01-15", "2026-01-16", "ACTIVA", false);
        insertarGarantia(jdbc, reservaVinculada);
        insertarLinea(jdbc, reservaVinculada, HAB_201, TIPO_SUITE, TARIFA_SUITE,
                "2026-01-15", "2026-01-16");
        insertarRetencion(jdbc, UUID.randomUUID(), HAB_202, TIPO_SUITE, null,
                "2026-01-12", "2026-01-13", "ACTIVA", false);
    }

    private static UUID insertarReserva(JdbcClient jdbc, UUID habitacion, UUID tipo,
            UUID tarifa, String codigo, String estado, String entrada, String salida) {
        UUID reserva = insertarReservaSinLinea(jdbc, codigo, estado, entrada, salida);
        insertarLinea(jdbc, reserva, habitacion, tipo, tarifa, entrada, salida);
        return reserva;
    }

    private static UUID insertarReservaSinLinea(JdbcClient jdbc, String codigo,
            String estado, String entrada, String salida) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO reserva(
                    id, propiedad_id, titular_id, canal_id, politica_cancelacion_id,
                    codigo_confirmacion, fecha_entrada, fecha_salida, adultos, ninos,
                    estado, descuento_porcentaje, total)
                VALUES (:id, '00000000-0000-0000-0000-000000000001',
                    '00000000-0000-0000-0000-000000000601',
                    '00000000-0000-0000-0000-000000000501',
                    '00000000-0000-0000-0000-000000000302',
                    :codigo, CAST(:entrada AS date), CAST(:salida AS date),
                    2, 0, :estado, 0, 100)
                """)
                .param("id", id).param("codigo", codigo).param("entrada", entrada)
                .param("salida", salida).param("estado", estado).update();
        return id;
    }

    private static void insertarLinea(JdbcClient jdbc, UUID reserva, UUID habitacion,
            UUID tipo, UUID tarifa, String entrada, String salida) {
        jdbc.sql("""
                INSERT INTO reserva_habitacion(
                    id, reserva_id, habitacion_id, tipo_habitacion_id, tarifa_id,
                    fecha_entrada, fecha_salida, precio_total)
                VALUES (:id, :reserva, :habitacion, :tipo, :tarifa,
                    CAST(:entrada AS date), CAST(:salida AS date), 100)
                """)
                .param("id", UUID.randomUUID()).param("reserva", reserva)
                .param("habitacion", habitacion).param("tipo", tipo).param("tarifa", tarifa)
                .param("entrada", entrada).param("salida", salida).update();
    }

    private static void insertarGarantia(JdbcClient jdbc, UUID reserva) {
        jdbc.sql("""
                INSERT INTO garantia(
                    id, reserva_id, tipo, monto, referencia, autorizada_en)
                VALUES (:id, :reserva, 'TARJETA', 100, 'CALENDARIO-IT',
                    CURRENT_TIMESTAMP)
                """)
                .param("id", UUID.randomUUID())
                .param("reserva", reserva)
                .update();
    }

    private static void insertarRetencion(JdbcClient jdbc, UUID id, UUID habitacion,
            UUID tipo, UUID reserva, String entrada, String salida, String estado,
            boolean vencida) {
        jdbc.sql("""
                INSERT INTO retencion_inventario(
                    id, habitacion_id, tipo_habitacion_id, reserva_id, cantidad,
                    fecha_entrada, fecha_salida, creada_en, expira_en,
                    token_sesion, estado)
                VALUES (:id, :habitacion, :tipo, :reserva, 1,
                    CAST(:entrada AS date), CAST(:salida AS date),
                    CURRENT_TIMESTAMP + CAST(:desplazamiento AS interval),
                    CURRENT_TIMESTAMP + CAST(:desplazamiento AS interval)
                        + interval '10 minutes',
                    :token, :estado)
                """)
                .param("id", id).param("habitacion", habitacion).param("tipo", tipo)
                .param("reserva", reserva).param("entrada", entrada).param("salida", salida)
                .param("desplazamiento", vencida ? "-20 minutes" : "1 day")
                .param("token", UUID.randomUUID().toString()).param("estado", estado)
                .update();
    }

    private static UUID uuid(String valor) {
        return UUID.fromString(valor);
    }

    private static String entorno(String nombre, String defecto) {
        String valor = System.getenv(nombre);
        return valor == null || valor.isBlank() ? defecto : valor;
    }
}

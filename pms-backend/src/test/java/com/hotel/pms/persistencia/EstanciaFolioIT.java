package com.hotel.pms.persistencia;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.postgresql.ds.PGSimpleDataSource;

/**
 * Contrato SQL de C-07 sobre PostgreSQL real. Cada prueba recibe un esquema
 * recién migrado para no depender del orden de JUnit ni de residuos de otra
 * prueba.
 */
@DisplayName("Estancia, folio y cobros en PostgreSQL real (C-07)")
@EnabledIf("postgresDisponible")
class EstanciaFolioIT {

    private static final String URL = entorno("PMS_TEST_DB_URL", "jdbc:postgresql://localhost:5432/postgres");
    private static final String USUARIO = entorno("PMS_DB_USER", "postgres");
    private static final String CLAVE = entorno("PMS_DB_PASSWORD", "postgres");

    private static final UUID PROPIEDAD = uuid("00000000-0000-0000-0000-000000000001");
    private static final UUID TIPO_DOBLE = uuid("00000000-0000-0000-0000-000000000101");
    private static final UUID HAB_101 = uuid("00000000-0000-0000-0000-000000000201");
    private static final UUID HAB_102 = uuid("00000000-0000-0000-0000-000000000202");
    private static final UUID POLITICA = uuid("00000000-0000-0000-0000-000000000302");
    private static final UUID TARIFA = uuid("00000000-0000-0000-0000-000000000401");
    private static final UUID CANAL = uuid("00000000-0000-0000-0000-000000000501");
    private static final UUID HUESPED = uuid("00000000-0000-0000-0000-000000000601");
    private static final UUID GERENTE = uuid("00000000-0000-0000-0000-000000000801");

    private String esquema;
    private boolean esquemaCreado;
    private PGSimpleDataSource fuente;

    static boolean postgresDisponible() {
        try (Connection ignored = DriverManager.getConnection(URL, USUARIO, CLAVE)) {
            return true;
        } catch (SQLException e) {
            System.err.println("Sin PostgreSQL en " + URL + ": " + e.getMessage());
            return false;
        }
    }

    @BeforeEach
    void preparar() {
        esquema = "pms_it_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        try (Connection admin = DriverManager.getConnection(URL, USUARIO, CLAVE);
                Statement s = admin.createStatement()) {
            s.execute("CREATE SCHEMA " + esquema);
            esquemaCreado = true;
        } catch (SQLException e) {
            Assumptions.assumeTrue(false, "No se pudo crear el esquema IT: " + e.getMessage());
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
                .target("6")
                .load()
                .migrate();
    }

    @AfterEach
    void limpiar() {
        if (!esquemaCreado) {
            return;
        }
        try (Connection admin = DriverManager.getConnection(URL, USUARIO, CLAVE);
                Statement s = admin.createStatement()) {
            s.execute("DROP SCHEMA IF EXISTS " + esquema + " CASCADE");
        } catch (SQLException e) {
            System.err.println("No se pudo limpiar " + esquema + ": " + e.getMessage());
        }
    }

    @Test
    @DisplayName("V1–V6 instala tablas, restricciones e índices operativos")
    void instalacionLimpiaCompleta() throws SQLException {
        try (Connection c = fuente.getConnection()) {
            assertEquals(6, numero(c, "SELECT count(*) FROM flyway_schema_history WHERE success"));
            assertEquals(4, numero(c, """
                    SELECT count(*) FROM information_schema.tables
                     WHERE table_schema = current_schema()
                       AND table_name IN ('estancia','folio','cargo','pago')
                    """));
            assertEquals(9, numero(c, """
                    SELECT count(*) FROM pg_constraint
                     WHERE connamespace = current_schema()::regnamespace
                       AND conname IN (
                         'estancia_reserva_propiedad_fk','estancia_habitacion_propiedad_fk',
                         'estancia_linea_reserva_fk','estancia_fechas',
                         'estancia_reserva_id_key','folio_estancia_id_key','cargo_folio_operacion_uk',
                         'pago_folio_operacion_uk','folio_estado_ck')
                    """));
            assertEquals(5, numero(c, """
                    SELECT count(*) FROM pg_indexes
                     WHERE schemaname = current_schema()
                       AND indexname IN (
                         'estancia_habitacion_activa_uk','estancia_propiedad_llegada_idx',
                         'estancia_linea_idx','cargo_folio_fecha_idx','pago_folio_fecha_idx')
                    """));
        }
    }

    @Test
    @DisplayName("Estancia respeta reserva, línea, propiedad y unicidad activa")
    void pertenenciaYUnicidadDeEstancia() throws Exception {
        Fixture primera = estanciaActiva(HAB_101);

        UUID otraReserva = insertarReserva(HAB_102);
        assertEstado("23503", () -> transaccion(c -> {
            ocupar(c, otraReserva, HAB_102);
            insertarEstancia(c, UUID.randomUUID(), otraReserva, primera.linea(), HAB_102, PROPIEDAD, null);
        }));
        ejecutar("UPDATE reserva SET estado='CANCELADA', fecha_cancelacion=now() WHERE id=?", otraReserva);

        assertEstado("23503", () -> transaccion(c -> {
            UUID reserva = insertarReserva(c, HAB_102);
            ocupar(c, reserva, HAB_102);
            insertarEstancia(c, UUID.randomUUID(), reserva, linea(c, reserva), HAB_102, UUID.randomUUID(), null);
        }));

        assertEstado("23505", () -> transaccion(c -> {
            insertarEstancia(c, UUID.randomUUID(), primera.reserva(), primera.linea(), HAB_101, PROPIEDAD, null);
        }));

        ejecutar("""
                UPDATE reserva_habitacion
                   SET fecha_entrada=DATE '2043-01-01', fecha_salida=DATE '2043-01-03'
                 WHERE id=?
                """, primera.linea());
        ejecutar("""
                UPDATE reserva SET fecha_entrada=DATE '2043-01-01', fecha_salida=DATE '2043-01-03'
                 WHERE id=?
                """, primera.reserva());
        assertEstado("23505", () -> transaccion(c -> {
            UUID reserva = insertarReserva(c, HAB_101);
            ocupar(c, reserva, HAB_101);
            insertarEstancia(c, UUID.randomUUID(), reserva, linea(c, reserva), HAB_101, PROPIEDAD, null);
        }));

        finalizar(primera, false);
        Fixture historicaPosterior = estanciaActiva(HAB_101);
        assertNotNull(historicaPosterior);
        assertEquals(2, consulta("SELECT count(*) FROM estancia WHERE habitacion_id = ?", HAB_101));
        assertEquals(1, consulta("SELECT count(*) FROM estancia WHERE habitacion_id = ? AND salida_real IS NULL",
                HAB_101));
    }

    @Test
    @DisplayName("Fechas, folio único y las tres autorizaciones exigen evidencia completa")
    void fechasFolioYAutorizaciones() throws Exception {
        Fixture f = estanciaActiva(HAB_101);

        assertEstado("23514", () -> ejecutar("""
                UPDATE estancia SET salida_real = llegada_real - interval '1 second' WHERE id = ?
                """, f.estancia()));
        assertEstado("23505", () -> ejecutar("INSERT INTO folio(id, estancia_id) VALUES (?, ?)",
                UUID.randomUUID(), f.estancia()));
        UUID sinFolio = insertarReserva(HAB_102);
        assertEstado("23514", () -> transaccion(c -> {
            ocupar(c, sinFolio, HAB_102);
            insertarEstancia(c, UUID.randomUUID(), sinFolio, linea(c, sinFolio),
                    HAB_102, PROPIEDAD, null);
        }));
        ejecutar("UPDATE reserva SET estado='CANCELADA', fecha_cancelacion=now() WHERE id=?", sinFolio);

        for (String nombre : List.of("supervisor", "habitacion", "salida_tardia")) {
            assertEstado("23514", () -> ejecutar(
                    "UPDATE estancia SET autorizacion_" + nombre + " = true WHERE id = ?", f.estancia()));
            assertEstado("23514", () -> ejecutar("""
                    UPDATE estancia
                       SET autorizacion_%1$s = true,
                           autorizacion_%1$s_por = ?,
                           autorizacion_%1$s_en = now(),
                           motivo_autorizacion_%1$s = ' '
                     WHERE id = ?
                    """.formatted(nombre), GERENTE, f.estancia()));
            ejecutar("""
                    UPDATE estancia
                       SET autorizacion_%1$s = true,
                           autorizacion_%1$s_por = ?,
                           autorizacion_%1$s_en = now(),
                           motivo_autorizacion_%1$s = 'Excepción documentada'
                     WHERE id = ?
                    """.formatted(nombre), GERENTE, f.estancia());
        }
    }

    @Test
    @DisplayName("La coherencia activa y final se valida de forma diferida al COMMIT")
    void coherenciaDiferidaActivaYFinal() throws Exception {
        UUID reserva = insertarReserva(HAB_101);
        UUID estancia = UUID.randomUUID();
        assertEstado("23514", () -> transaccion(c -> {
            insertarEstancia(c, estancia, reserva, linea(c, reserva), HAB_101, PROPIEDAD, null);
            insertarFolio(c, estancia);
        }));
        ejecutar("UPDATE reserva SET estado='CANCELADA', fecha_cancelacion=now() WHERE id=?", reserva);

        Fixture f = estanciaActiva(HAB_101);
        assertEstado("23514", () -> transaccion(c -> {
            ejecutar(c, "UPDATE reserva SET estado = 'FINALIZADA' WHERE id = ?", f.reserva());
            ejecutar(c, "UPDATE estancia SET salida_real = now() WHERE id = ?", f.estancia());
            // Falta SUCIA: el error solo aparece al confirmar la transacción.
        }));

        finalizar(f, false);
        assertEquals("FINALIZADA/SUCIA/CERRADO/0.00", texto("""
                SELECT r.estado || '/' || h.estado_limpieza || '/' || f.estado || '/' || f.saldo
                  FROM estancia e
                  JOIN reserva r ON r.id=e.reserva_id
                  JOIN habitacion h ON h.id=e.habitacion_id
                  JOIN folio f ON f.estancia_id=e.id
                 WHERE e.id=?
                """, f.estancia()));

        Fixture pendiente = estanciaActiva(HAB_102);
        cargo(pendiente.folio(), new BigDecimal("25.00"), UUID.randomUUID(), "Minibar");
        finalizar(pendiente, true);
        assertEquals("SALDO_PENDIENTE/25.00", texto(
                "SELECT estado || '/' || saldo FROM folio WHERE id=?", pendiente.folio()));
    }

    @Test
    @DisplayName("Montos, concepto, método, saldo y estados financieros quedan protegidos")
    void reglasFinancieras() throws Exception {
        Fixture f = estanciaActiva(HAB_101);
        for (String monto : List.of("0", "-1")) {
            assertEstado("23514", () -> cargo(f.folio(), new BigDecimal(monto), UUID.randomUUID(), "Cena"));
            assertEstado("23514", () -> pagoConBitacora(f.folio(), new BigDecimal(monto), UUID.randomUUID(), true));
        }
        assertEstado("23514", () -> cargo(f.folio(), BigDecimal.ONE, UUID.randomUUID(), " "));
        assertEstado("23514", () -> ejecutar("""
                INSERT INTO pago(id,folio_id,operacion_id,metodo,monto,fecha)
                VALUES (?,?,?,?,?,now())
                """, UUID.randomUUID(), f.folio(), UUID.randomUUID(), "CHEQUE", BigDecimal.ONE));

        cargo(f.folio(), new BigDecimal("100.00"), UUID.randomUUID(), "Alojamiento");
        assertEquals("100.00", texto("SELECT saldo FROM folio WHERE id=?", f.folio()));
        pagoConBitacora(f.folio(), new BigDecimal("40.00"), UUID.randomUUID(), true);
        assertEquals("60.00", texto("SELECT saldo FROM folio WHERE id=?", f.folio()));
        assertEstado("23514",
                () -> pagoConBitacora(f.folio(), new BigDecimal("60.01"), UUID.randomUUID(), true));
        assertEstado("23514", () -> transaccion(c ->
                ejecutar(c, "UPDATE folio SET estado='CERRADO' WHERE id=?", f.folio())));
        assertEstado("23514", () -> transaccion(c ->
                ejecutar(c, "UPDATE folio SET estado='SALDO_PENDIENTE' WHERE id=?", f.folio())));

        finalizar(f, true);
        assertEquals("SALDO_PENDIENTE", texto("SELECT estado FROM folio WHERE id=?", f.folio()));
        assertEstado("23514", () -> transaccion(c ->
                ejecutar(c, "UPDATE folio SET estado='CERRADO' WHERE id=?", f.folio())));
        assertEstado("23514", () -> cargo(f.folio(), BigDecimal.ONE, UUID.randomUUID(), "Posterior"));
        pagoConBitacora(f.folio(), new BigDecimal("60.00"), UUID.randomUUID(), true);
        assertEquals("CERRADO/0.00", texto("SELECT estado || '/' || saldo FROM folio WHERE id=?", f.folio()));
        assertEstado("23514", () -> transaccion(c ->
                ejecutar(c, "UPDATE folio SET estado='SALDO_PENDIENTE' WHERE id=?", f.folio())));
    }

    @Test
    @DisplayName("Dos pagos concurrentes serializan: uno confirma y el otro recibe 23514")
    void sobrepagoConcurrente() throws Exception {
        Fixture f = estanciaActiva(HAB_101);
        cargo(f.folio(), new BigDecimal("100.00"), UUID.randomUUID(), "Alojamiento");

        CountDownLatch preparados = new CountDownLatch(2);
        CountDownLatch salida = new CountDownLatch(1);
        ExecutorService ejecutor = Executors.newFixedThreadPool(2);
        List<Future<String>> futuros = new ArrayList<>();
        try {
            for (int i = 0; i < 2; i++) {
                futuros.add(ejecutor.submit(() -> {
                    preparados.countDown();
                    if (!salida.await(15, TimeUnit.SECONDS)) {
                        return "TIMEOUT";
                    }
                    try {
                        pagoConBitacora(f.folio(), new BigDecimal("60.00"), UUID.randomUUID(), true);
                        return "OK";
                    } catch (Throwable e) {
                        String estado = estadoSql(e);
                        return estado == null ? "ERROR:" + e : estado;
                    }
                }));
            }
            assertTrue(preparados.await(15, TimeUnit.SECONDS), "ambos pagos deben quedar preparados");
            salida.countDown();
            List<String> resultados = List.of(
                    futuros.get(0).get(30, TimeUnit.SECONDS),
                    futuros.get(1).get(30, TimeUnit.SECONDS));
            assertEquals(1, resultados.stream().filter("OK"::equals).count(), resultados.toString());
            assertEquals(1, resultados.stream().filter("23514"::equals).count(), resultados.toString());
            assertEquals("40.00", texto("SELECT saldo FROM folio WHERE id=?", f.folio()));
        } finally {
            salida.countDown();
            ejecutor.shutdownNow();
        }
    }

    @Test
    @DisplayName("operacion_id tiene scope folio/tipo y los movimientos son append-only")
    void idempotenciaEInmutabilidad() throws Exception {
        Fixture f = estanciaActiva(HAB_101);
        UUID operacion = UUID.randomUUID();
        UUID cargo = cargo(f.folio(), new BigDecimal("30.00"), operacion, "Cena");
        assertEstado("23505", () -> cargo(f.folio(), BigDecimal.ONE, operacion, "Duplicado"));

        UUID pago = pagoConBitacora(f.folio(), new BigDecimal("10.00"), operacion, true);
        assertEstado("23505", () -> pagoConBitacora(f.folio(), BigDecimal.ONE, operacion, true));
        assertEstado("55000", () -> ejecutar("UPDATE cargo SET concepto='Otro' WHERE id=?", cargo));
        assertEstado("55000", () -> ejecutar("DELETE FROM cargo WHERE id=?", cargo));
        assertEstado("55000", () -> ejecutar("UPDATE pago SET referencia='Otra' WHERE id=?", pago));
        assertEstado("55000", () -> ejecutar("DELETE FROM pago WHERE id=?", pago));
    }

    @Test
    @DisplayName("Todo pago exige bitácora correlacionada y admite ambos órdenes en la transacción")
    void bitacoraDePagoDiferida() throws Exception {
        Fixture f = estanciaActiva(HAB_101);
        cargo(f.folio(), new BigDecimal("100.00"), UUID.randomUUID(), "Alojamiento");

        assertEstado("23514", () -> transaccion(c -> insertarPago(c, f.folio(),
                new BigDecimal("10.00"), UUID.randomUUID(), UUID.randomUUID())));
        pagoConBitacora(f.folio(), new BigDecimal("15.00"), UUID.randomUUID(), true);
        pagoConBitacora(f.folio(), new BigDecimal("20.00"), UUID.randomUUID(), false);
        assertEquals(2, consulta("""
                SELECT count(*) FROM pago p JOIN bitacora b
                  ON b.entidad='pago' AND b.entidad_id=p.id
                 AND b.accion='REGISTRAR' AND b.campo='monto'
                 AND (b.valor_anterior IS NULL OR b.valor_anterior='')
                 AND b.valor_nuevo=p.monto::numeric(12,2)::text
                """));
    }

    @Test
    @DisplayName("V6 asigna permisos exactos por rol y no crea usuario de LIMPIEZA")
    void permisosV6() throws SQLException {
        assertEquals(1, consulta("""
                SELECT count(*) FROM rol
                 WHERE nombre='GERENTE'
                   AND permisos @> ARRAY['ESTANCIA_LEER','FOLIO_LEER',
                                         'ESTANCIA_EXCEPCION_AUTORIZAR',
                                         'RESERVA_CREAR','RESERVA_MODIFICAR','RESERVA_CANCELAR',
                                         'DESCUENTO_APLICAR','DESCUENTO_APROBAR',
                                         'CHECKIN_REALIZAR','CHECKOUT_REALIZAR','FOLIO_MODIFICAR',
                                         'HABITACION_ESTADO_CAMBIAR','TARIFA_MODIFICAR',
                                         'CIERRE_EJECUTAR','EXCEPCION_CIERRE',
                                         'USUARIO_ADMINISTRAR','REPORTE_VER',
                                         'OVERBOOKING_HABILITAR','RESERVA_CONFIRMAR']::text[]
                   AND cardinality(permisos)=19
                """));
        assertEquals(1, consulta("""
                SELECT count(*) FROM rol
                 WHERE nombre='RECEPCION'
                   AND permisos @> ARRAY['ESTANCIA_LEER','FOLIO_LEER',
                                         'FOLIO_MODIFICAR','RESERVA_CONFIRMAR',
                                         'RESERVA_CREAR','RESERVA_MODIFICAR',
                                         'RESERVA_CANCELAR','CHECKIN_REALIZAR',
                                         'CHECKOUT_REALIZAR','REPORTE_VER']::text[]
                   AND NOT ('ESTANCIA_EXCEPCION_AUTORIZAR'=ANY(permisos))
                   AND cardinality(permisos)=10
                """));
        assertEquals(1, consulta("""
                SELECT count(*) FROM rol
                 WHERE nombre='LIMPIEZA'
                   AND permisos=ARRAY['HABITACION_ESTADO_CAMBIAR']::text[]
                """));
        assertEquals(1, consulta("SELECT count(*) FROM rol WHERE nombre='SISTEMA' AND cardinality(permisos)=0"));
        assertEquals(0, consulta("""
                SELECT count(*) FROM usuario u JOIN rol r ON r.id=u.rol_id WHERE r.nombre='LIMPIEZA'
                """));
    }

    // ---------------------------------------------------------------- ayudas

    private Fixture estanciaActiva(UUID habitacion) throws Exception {
        UUID reserva = insertarReserva(habitacion);
        UUID estancia = UUID.randomUUID();
        UUID folio = UUID.randomUUID();
        transaccion(c -> {
            ocupar(c, reserva, habitacion);
            insertarEstancia(c, estancia, reserva, linea(c, reserva), habitacion, PROPIEDAD, null);
            insertarFolio(c, folio, estancia);
        });
        return new Fixture(reserva, linea(reserva), estancia, folio);
    }

    private void finalizar(Fixture f, boolean conSaldo) throws Exception {
        transaccion(c -> {
            ejecutar(c, "UPDATE reserva SET estado='FINALIZADA' WHERE id=?", f.reserva());
            ejecutar(c, "UPDATE habitacion SET estado_limpieza='SUCIA' WHERE id=?", f.habitacion(fuente));
            ejecutar(c, "UPDATE estancia SET salida_real=now() WHERE id=?", f.estancia());
        });
        assertEquals(conSaldo ? "SALDO_PENDIENTE" : "CERRADO",
                texto("SELECT estado FROM folio WHERE id=?", f.folio()));
    }

    private UUID insertarReserva(UUID habitacion) throws SQLException {
        try (Connection c = fuente.getConnection()) {
            return insertarReserva(c, habitacion);
        }
    }

    private UUID insertarReserva(Connection c, UUID habitacion) throws SQLException {
        UUID reserva = UUID.randomUUID();
        ejecutar(c, """
                INSERT INTO reserva(id,propiedad_id,titular_id,canal_id,politica_cancelacion_id,
                                    codigo_confirmacion,fecha_entrada,fecha_salida,adultos,ninos,
                                    estado,descuento_porcentaje,total)
                VALUES (?,?,?,?,?,?,DATE '2042-01-01',DATE '2042-01-03',2,0,'CONFIRMADA',0,0)
                """, reserva, PROPIEDAD, HUESPED, CANAL, POLITICA, codigo());
        ejecutar(c, """
                INSERT INTO reserva_habitacion(id,reserva_id,habitacion_id,tipo_habitacion_id,
                                               tarifa_id,fecha_entrada,fecha_salida,precio_total)
                VALUES (?,?,?,?,?,DATE '2042-01-01',DATE '2042-01-03',0)
                """, UUID.randomUUID(), reserva, habitacion, TIPO_DOBLE, TARIFA);
        return reserva;
    }

    private void ocupar(Connection c, UUID reserva, UUID habitacion) throws SQLException {
        ejecutar(c, "UPDATE reserva SET estado='EN_CASA' WHERE id=?", reserva);
        ejecutar(c, "UPDATE habitacion SET estado_limpieza='OCUPADA' WHERE id=?", habitacion);
    }

    private void insertarEstancia(Connection c, UUID estancia, UUID reserva, UUID linea,
            UUID habitacion, UUID propiedad, OffsetDateTime salida) throws SQLException {
        ejecutar(c, """
                INSERT INTO estancia(id,reserva_id,reserva_habitacion_id,habitacion_id,
                                     propiedad_id,llegada_real,salida_real)
                VALUES (?,?,?,?,?,now(),?)
                """, estancia, reserva, linea, habitacion, propiedad, salida);
    }

    private void insertarFolio(Connection c, UUID estancia) throws SQLException {
        insertarFolio(c, UUID.randomUUID(), estancia);
    }

    private void insertarFolio(Connection c, UUID folio, UUID estancia) throws SQLException {
        ejecutar(c, "INSERT INTO folio(id,estancia_id) VALUES (?,?)", folio, estancia);
    }

    private UUID cargo(UUID folio, BigDecimal monto, UUID operacion, String concepto) throws SQLException {
        UUID id = UUID.randomUUID();
        ejecutar("""
                INSERT INTO cargo(id,folio_id,operacion_id,concepto,monto,fecha)
                VALUES (?,?,?,?,?,now())
                """, id, folio, operacion, concepto, monto);
        return id;
    }

    private UUID pagoConBitacora(UUID folio, BigDecimal monto, UUID operacion, boolean pagoPrimero)
            throws Exception {
        UUID pago = UUID.randomUUID();
        transaccion(c -> {
            if (pagoPrimero) {
                insertarPago(c, folio, monto, operacion, pago);
                insertarBitacora(c, pago, monto);
            } else {
                insertarBitacora(c, pago, monto);
                insertarPago(c, folio, monto, operacion, pago);
            }
        });
        return pago;
    }

    private void insertarPago(Connection c, UUID folio, BigDecimal monto, UUID operacion, UUID pago)
            throws SQLException {
        ejecutar(c, """
                INSERT INTO pago(id,folio_id,operacion_id,metodo,monto,fecha)
                VALUES (?,?,?,'TARJETA',?,now())
                """, pago, folio, operacion, monto);
    }

    private void insertarBitacora(Connection c, UUID pago, BigDecimal monto) throws SQLException {
        ejecutar(c, """
                INSERT INTO bitacora(id,usuario_id,entidad,entidad_id,campo,valor_anterior,
                                     valor_nuevo,accion)
                VALUES (?,?, 'pago',?,'monto',NULL,?,'REGISTRAR')
                """, UUID.randomUUID(), GERENTE, pago, monto.setScale(2).toPlainString());
    }

    private UUID linea(UUID reserva) throws SQLException {
        try (Connection c = fuente.getConnection()) {
            return linea(c, reserva);
        }
    }

    private UUID linea(Connection c, UUID reserva) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT id FROM reserva_habitacion WHERE reserva_id=?")) {
            ps.setObject(1, reserva);
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next());
                return rs.getObject(1, UUID.class);
            }
        }
    }

    private long consulta(String sql, Object... parametros) throws SQLException {
        try (Connection c = fuente.getConnection();
                PreparedStatement ps = preparar(c, sql, parametros);
                ResultSet rs = ps.executeQuery()) {
            assertTrue(rs.next());
            return rs.getLong(1);
        }
    }

    private String texto(String sql, Object... parametros) throws SQLException {
        try (Connection c = fuente.getConnection();
                PreparedStatement ps = preparar(c, sql, parametros);
                ResultSet rs = ps.executeQuery()) {
            assertTrue(rs.next());
            return rs.getString(1);
        }
    }

    private void ejecutar(String sql, Object... parametros) throws SQLException {
        try (Connection c = fuente.getConnection()) {
            ejecutar(c, sql, parametros);
        }
    }

    private static void ejecutar(Connection c, String sql, Object... parametros) throws SQLException {
        try (PreparedStatement ps = preparar(c, sql, parametros)) {
            ps.executeUpdate();
        }
    }

    private static PreparedStatement preparar(Connection c, String sql, Object... parametros) throws SQLException {
        PreparedStatement ps = c.prepareStatement(sql);
        for (int i = 0; i < parametros.length; i++) {
            ps.setObject(i + 1, parametros[i]);
        }
        return ps;
    }

    private void transaccion(Trabajo trabajo) throws Exception {
        try (Connection c = fuente.getConnection()) {
            c.setAutoCommit(false);
            try {
                trabajo.ejecutar(c);
                c.commit();
            } catch (Exception e) {
                try {
                    c.rollback();
                } catch (SQLException rollback) {
                    e.addSuppressed(rollback);
                }
                throw e;
            }
        }
    }

    private static long numero(Connection c, String sql) throws SQLException {
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private static void assertEstado(String esperado, Lanzable accion) {
        try {
            accion.ejecutar();
            fail("Se esperaba SQLState " + esperado);
        } catch (Throwable e) {
            assertEquals(esperado, estadoSql(e),
                    () -> "Cadena de causas sin SQLState esperado: " + e);
        }
    }

    private static String estadoSql(Throwable error) {
        Throwable actual = error;
        while (actual != null) {
            if (actual instanceof SQLException sql && sql.getSQLState() != null) {
                return sql.getSQLState();
            }
            actual = actual.getCause();
        }
        return null;
    }

    private static UUID uuid(String valor) {
        return UUID.fromString(valor);
    }

    private static String codigo() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
    }

    private static String entorno(String nombre, String defecto) {
        String valor = System.getenv(nombre);
        return valor == null || valor.isBlank() ? defecto : valor;
    }

    /*
     * operacion_id se prueba dentro del mismo folio. El DDL declara UNIQUE
     * (folio_id, operacion_id) por separado en cargo y pago: por eso el mismo
     * UUID entre ambos tipos está permitido y se verifica expresamente.
     */
    private record Fixture(UUID reserva, UUID linea, UUID estancia, UUID folio) {
        UUID habitacion(DataSource fuente) throws SQLException {
            try (Connection c = fuente.getConnection();
                    PreparedStatement ps = c.prepareStatement("SELECT habitacion_id FROM estancia WHERE id=?")) {
                ps.setObject(1, estancia);
                try (ResultSet rs = ps.executeQuery()) {
                    assertTrue(rs.next());
                    return rs.getObject(1, UUID.class);
                }
            }
        }
    }

    @FunctionalInterface
    private interface Trabajo {
        void ejecutar(Connection c) throws Exception;
    }

    @FunctionalInterface
    private interface Lanzable {
        void ejecutar() throws Exception;
    }

}

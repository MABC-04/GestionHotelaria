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

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.postgresql.ds.PGSimpleDataSource;

@DisplayName("S5.1: pagos públicos, outbox y no-show en PostgreSQL")
@EnabledIf("postgresDisponible")
class PagosPublicosNoShowIT {

    private static final String URL = System.getenv("PMS_TEST_DB_URL");
    private static final String USUARIO = System.getenv("PMS_DB_USER");
    private static final String CLAVE = System.getenv("PMS_DB_PASSWORD");
    private static final UUID PROPIEDAD = uuid("00000000-0000-0000-0000-000000000001");
    private static final UUID HUESPED = uuid("00000000-0000-0000-0000-000000000601");
    private static final UUID CANAL = uuid("00000000-0000-0000-0000-000000000501");
    private static final UUID POLITICA = uuid("00000000-0000-0000-0000-000000000302");
    private static final UUID POLITICA_NO_REEMBOLSABLE =
            uuid("00000000-0000-0000-0000-000000000303");
    private static final UUID TIPO = uuid("00000000-0000-0000-0000-000000000101");
    private static final UUID TARIFA = uuid("00000000-0000-0000-0000-000000000401");
    private static final UUID HABITACION = uuid("00000000-0000-0000-0000-000000000201");
    private static final UUID SISTEMA = uuid("00000000-0000-0000-0000-000000000803");
    private static final UUID GERENTE = uuid("00000000-0000-0000-0000-000000000801");

    private static String esquema;
    private static boolean esquemaCreado;
    private static PGSimpleDataSource fuente;

    static boolean postgresDisponible() {
        if (URL == null || URL.isBlank() || USUARIO == null || USUARIO.isBlank() || CLAVE == null) {
            System.err.println("S5.1 requiere PMS_TEST_DB_URL, PMS_DB_USER y PMS_DB_PASSWORD");
            return false;
        }
        try (Connection ignored = DriverManager.getConnection(URL, USUARIO, CLAVE)) {
            return true;
        } catch (SQLException e) {
            System.err.println("PostgreSQL de IT no disponible: " + e.getMessage());
            return false;
        }
    }

    @BeforeAll
    static void preparar() throws SQLException {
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
                .load()
                .migrate();
    }

    @AfterAll
    static void limpiar() {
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
    @DisplayName("V10/V11 instalan el contrato sin alterar RN-01 ni la moneda de propiedad")
    void instalaContratoCompleto() throws SQLException {
        assertEquals("11", texto("""
                SELECT version FROM flyway_schema_history
                 WHERE success ORDER BY installed_rank DESC LIMIT 1
                """));
        assertEquals("USD", texto("SELECT moneda FROM propiedad WHERE id=?", PROPIEDAD).trim());
        assertEquals(0, entero("""
                SELECT cierre_salida_dias FROM tarifa
                 WHERE id='00000000-0000-0000-0000-000000000401'
                """));
        assertEquals(1, entero("""
                SELECT count(*) FROM pg_constraint
                 WHERE connamespace=current_schema()::regnamespace
                   AND conname='rh_sin_solape' AND contype='x'
                """));
        assertEquals(0, entero("""
                SELECT count(*) FROM information_schema.columns
                 WHERE table_schema=current_schema()
                   AND table_name='credencial_publica'
                   AND column_name IN ('token','token_plano','secreto')
                """));
        assertEquals(0, entero("""
                SELECT count(*) FROM information_schema.columns
                 WHERE table_schema=current_schema()
                   AND table_name='notificacion_smtp_outbox'
                   AND column_name IN (
                       'destino','correo_destino','contenido','asunto','cuerpo'
                   )
                """));

        UUID reserva = insertarReserva("CONFIRMADA", "2026-01-10", "2026-01-12", "PAGO");
        UUID pago = UUID.randomUUID();
        UUID operacionPago = UUID.randomUUID();
        UUID obtenido = uuid(texto("""
                SELECT (crear_transaccion_pago(?,?,?,?,?,?,?,?,?)).id::text
                """, pago, PROPIEDAD, reserva, operacionPago, "CREAR_CHECKOUT", "cliente:pago",
                "a".repeat(64), 100, "USD"));
        UUID repetido = uuid(texto("""
                SELECT (crear_transaccion_pago(?,?,?,?,?,?,?,?,?)).id::text
                """, UUID.randomUUID(), PROPIEDAD, reserva, operacionPago, "CREAR_CHECKOUT", "cliente:pago",
                "a".repeat(64), 100, "USD"));
        assertEquals(obtenido, repetido);
        assertEquals(1, entero("SELECT count(*) FROM transaccion_pago WHERE identidad_idempotente='cliente:pago'"));

        SQLException conflicto = assertThrows(SQLException.class, () -> texto("""
                SELECT (crear_transaccion_pago(?,?,?,?,?,?,?,?,?)).id::text
                """, UUID.randomUUID(), PROPIEDAD, reserva, operacionPago, "CREAR_CHECKOUT", "cliente:pago",
                "b".repeat(64), 100, "USD"));
        assertEquals("23505", conflicto.getSQLState());

        SQLException otraIdentidad = assertThrows(SQLException.class, () -> texto("""
                SELECT (crear_transaccion_pago(?,?,?,?,?,?,?,?,?)).id::text
                """, UUID.randomUUID(), PROPIEDAD, reserva, operacionPago, "CREAR_CHECKOUT", "intruso",
                "a".repeat(64), 100, "USD"));
        assertEquals("23505", otraIdentidad.getSQLState());

        SQLException moneda = assertThrows(SQLException.class, () -> texto("""
                SELECT (crear_transaccion_pago(?,?,?,?,?,?,?,?,?)).id::text
                """, UUID.randomUUID(), PROPIEDAD, reserva, UUID.randomUUID(),
                "CREAR_CHECKOUT", "cliente:mxn",
                "c".repeat(64), 100, "MXN"));
        assertEquals("23514", moneda.getSQLState());
    }

    @Test
    @DisplayName("Eventos duplicados y fuera de orden se admiten sin doble efecto")
    void eventosIdempotentesYFueraDeOrden() throws SQLException {
        UUID reserva = insertarReserva("CONFIRMADA", "2026-02-10", "2026-02-12", "EVTO");
        UUID pago = UUID.randomUUID();
        texto("SELECT (crear_transaccion_pago(?,?,?,?,?,?,?,?,?)).id::text",
                pago, PROPIEDAD, reserva, UUID.randomUUID(), "CREAR_CHECKOUT", "cliente:eventos",
                "d".repeat(64), 80, "USD");

        UUID reembolso = registrarEvento(pago, "evt-reembolso", 2, "REEMBOLSADO", "e".repeat(64));
        ejecutar("SELECT aplicar_evento_proveedor_pago(?)", reembolso);
        assertEquals("PENDIENTE", texto("SELECT estado FROM transaccion_pago WHERE id=?", pago));
        assertEquals("PENDIENTE", texto(
                "SELECT estado_procesamiento FROM evento_proveedor_pago WHERE id=?", reembolso));

        UUID duplicado = uuid(texto("""
                SELECT (registrar_evento_proveedor_pago(?,?,?,?,?,?,CURRENT_TIMESTAMP)).id::text
                """, UUID.randomUUID(), pago, "evt-reembolso", 2, "REEMBOLSADO", "e".repeat(64)));
        assertEquals(reembolso, duplicado);
        assertEquals(1, entero(
                "SELECT count(*) FROM evento_proveedor_pago WHERE referencia_evento='evt-reembolso'"));

        UUID aprobado = registrarEvento(pago, "evt-aprobado", 1, "APROBADO", "f".repeat(64));
        ejecutar("SELECT aplicar_evento_proveedor_pago(?)", aprobado);
        ejecutar("SELECT aplicar_evento_proveedor_pago(?)", reembolso);
        ejecutar("SELECT aplicar_evento_proveedor_pago(?)", reembolso);
        assertEquals("REEMBOLSADO", texto("SELECT estado FROM transaccion_pago WHERE id=?", pago));
        assertEquals("80.00", texto("SELECT importe_reembolsado::text FROM transaccion_pago WHERE id=?", pago));

        UUID anterior = registrarEvento(pago, "evt-anterior", 0, "RECHAZADO", "1".repeat(64));
        ejecutar("SELECT aplicar_evento_proveedor_pago(?)", anterior);
        assertEquals("IGNORADO", texto(
                "SELECT estado_procesamiento FROM evento_proveedor_pago WHERE id=?", anterior));
        assertEquals("REEMBOLSADO", texto("SELECT estado FROM transaccion_pago WHERE id=?", pago));

        SQLException fechas = assertThrows(SQLException.class, () -> texto("""
                SELECT (registrar_evento_proveedor_pago(
                    ?,?,?,?,?,?,CURRENT_TIMESTAMP + interval '1 day')).id::text
                """, UUID.randomUUID(), pago, "evt-futuro", 3, "REEMBOLSADO", "2".repeat(64)));
        assertEquals("23514", fechas.getSQLState());
    }

    @Test
    @DisplayName("Pre-registro, outbox, compensación y no-show conservan integridad")
    void integridadPublicaYNoShow() throws SQLException {
        UUID reserva = insertarReserva("CONFIRMADA", "2026-01-04", "2026-01-07", "NSHW");
        UUID retencion = UUID.randomUUID();
        ejecutar("""
                INSERT INTO retencion_inventario(
                    id,tipo_habitacion_id,reserva_id,cantidad,fecha_entrada,
                    fecha_salida,creada_en,expira_en,token_sesion,estado,habitacion_id)
                VALUES (?,?,NULL,1,CURRENT_DATE + 30,CURRENT_DATE + 31,
                        CURRENT_TIMESTAMP,CURRENT_TIMESTAMP + interval '10 minutes',
                        ?,'ACTIVA',?)
                """, retencion, TIPO, "sesion-" + retencion, HABITACION);
        ejecutar("""
                INSERT INTO credencial_publica(
                    id,propiedad_id,retencion_id,proposito,token_hash,alcance,expira_en)
                VALUES (?,?,?,'SESION_RESERVA',?,
                        ARRAY['RESERVA:CREAR','RETENCION:LEER'],
                        CURRENT_TIMESTAMP + interval '10 minutes')
                """, UUID.randomUUID(), PROPIEDAD, retencion, "e".repeat(64));
        UUID consulta = UUID.randomUUID();
        ejecutar("""
                INSERT INTO credencial_publica(
                    id,propiedad_id,reserva_id,proposito,token_hash,alcance,expira_en)
                VALUES (?,?,?,'CONSULTA_RESERVA',?,ARRAY['RESERVA:LEER'],
                        CURRENT_TIMESTAMP + interval '1 day')
                """, consulta, PROPIEDAD, reserva, "f".repeat(64));
        SQLException sesionConReserva = assertThrows(SQLException.class, () -> ejecutar("""
                INSERT INTO credencial_publica(
                    id,propiedad_id,reserva_id,proposito,token_hash,alcance,expira_en)
                VALUES (?,?,?,'SESION_RESERVA',?,ARRAY['RESERVA:CREAR'],
                        CURRENT_TIMESTAMP + interval '1 day')
                """, UUID.randomUUID(), PROPIEDAD, reserva, "1".repeat(64)));
        assertEquals("23514", sesionConReserva.getSQLState());
        UUID credencial = UUID.randomUUID();
        ejecutar("""
                INSERT INTO credencial_publica(
                    id, propiedad_id, reserva_id, proposito, token_hash, alcance, expira_en)
                VALUES (?, ?, ?, 'PRE_REGISTRO', ?, ARRAY['PRE_REGISTRO:ESCRIBIR'],
                        CURRENT_TIMESTAMP + interval '1 day')
                """, credencial, PROPIEDAD, reserva, "2".repeat(64));
        UUID otraReserva = insertarReserva("CONFIRMADA", "2026-03-01", "2026-03-02", "CRED");
        UUID otraPropiedad = UUID.randomUUID();
        ejecutar("""
                INSERT INTO propiedad(id,nombre,fecha_operativa)
                VALUES (?,'Hotel de prueba cruzada',DATE '2026-01-05')
                """, otraPropiedad);
        SQLException crucePropiedad = assertThrows(SQLException.class, () -> ejecutar("""
                INSERT INTO credencial_publica(
                    id,propiedad_id,reserva_id,proposito,token_hash,alcance,expira_en)
                VALUES (?,?,?,'CONSULTA_RESERVA',?,ARRAY['RESERVA:LEER'],
                        CURRENT_TIMESTAMP + interval '1 day')
                """, UUID.randomUUID(), otraPropiedad, reserva, "9".repeat(64)));
        assertEquals("23514", crucePropiedad.getSQLState());
        SQLException cruceReserva = assertThrows(SQLException.class, () -> ejecutar("""
                INSERT INTO pre_registro(id,reserva_id,credencial_publica_id)
                VALUES (?,?,?)
                """, UUID.randomUUID(), otraReserva, credencial));
        assertEquals("23514", cruceReserva.getSQLState());
        UUID credencialPago = UUID.randomUUID();
        ejecutar("""
                INSERT INTO credencial_publica(
                    id,propiedad_id,reserva_id,proposito,token_hash,alcance,expira_en)
                VALUES (?,?,?,'PAGO_RESERVA',?,ARRAY['PAGO:CREAR'],
                        CURRENT_TIMESTAMP + interval '1 day')
                """, credencialPago, PROPIEDAD, reserva, "0".repeat(64));
        SQLException cruceProposito = assertThrows(SQLException.class, () -> ejecutar("""
                INSERT INTO pre_registro(id,reserva_id,credencial_publica_id)
                VALUES (?,?,?)
                """, UUID.randomUUID(), reserva, credencialPago));
        assertEquals("23514", cruceProposito.getSQLState());
        SQLException mutacionCredencial = assertThrows(SQLException.class,
                () -> ejecutar("UPDATE credencial_publica SET reserva_id=? WHERE id=?",
                        otraReserva, credencial));
        assertEquals("55000", mutacionCredencial.getSQLState());
        ejecutar("""
                INSERT INTO pre_registro(
                    id, reserva_id, credencial_publica_id)
                VALUES (?, ?, ?)
                """, credencial, reserva, credencial);
        texto("""
                SELECT (completar_pre_registro(
                    ?,?,'2026-01',TIME '16:00',CURRENT_TIMESTAMP + interval '30 days')).id::text
                """, credencial, "7".repeat(64));
        UUID repeticionPreRegistro = uuid(texto("""
                SELECT (completar_pre_registro(
                    ?,?,'2026-01',TIME '16:00',CURRENT_TIMESTAMP + interval '30 days')).id::text
                """, credencial, "7".repeat(64)));
        assertEquals(credencial, repeticionPreRegistro);
        SQLException payloadDistinto = assertThrows(SQLException.class, () -> texto("""
                SELECT (completar_pre_registro(
                    ?,?,'2026-01',TIME '16:00',CURRENT_TIMESTAMP + interval '30 days')).id::text
                """, credencial, "8".repeat(64)));
        assertEquals("23505", payloadDistinto.getSQLState());
        assertEquals(1, entero("SELECT cantidad_usos FROM credencial_publica WHERE id=?", credencial));
        SQLException segundo = assertThrows(SQLException.class, () -> ejecutar("""
                INSERT INTO pre_registro(id,reserva_id,credencial_publica_id)
                VALUES (?,?,?)
                """, UUID.randomUUID(), reserva, credencial));
        assertEquals("23505", segundo.getSQLState());

        ejecutar("""
                INSERT INTO notificacion_smtp_outbox(
                    id,reserva_id,tipo,plantilla,clave_deduplicacion,
                    programada_en,proximo_intento_en)
                VALUES (?,?,'RECORDATORIO_72H','recordatorio-72h',?,
                        CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)
                """, UUID.randomUUID(), reserva, "reserva:" + reserva + ":72h");
        ejecutar("""
                INSERT INTO notificacion_smtp_outbox(
                    id,reserva_id,tipo,plantilla,clave_deduplicacion,
                    programada_en,proximo_intento_en)
                VALUES (?,?,'RECORDATORIO_24H','recordatorio-24h',?,
                        CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)
                """, UUID.randomUUID(), reserva, "reserva:" + reserva + ":24h");
        SQLException duplicada = assertThrows(SQLException.class, () -> ejecutar("""
                INSERT INTO notificacion_smtp_outbox(
                    id,reserva_id,tipo,plantilla,clave_deduplicacion,
                    programada_en,proximo_intento_en)
                VALUES (?,?,'RECORDATORIO_72H','recordatorio-72h',?,
                        CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)
                """, UUID.randomUUID(), reserva, "otra-clave"));
        assertEquals("23505", duplicada.getSQLState());
        SQLException plantillaVacia = assertThrows(SQLException.class, () -> ejecutar("""
                INSERT INTO notificacion_smtp_outbox(
                    id,reserva_id,tipo,plantilla,clave_deduplicacion,
                    programada_en,proximo_intento_en)
                VALUES (?,?,'CONFIRMACION','   ',?,
                        CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)
                """, UUID.randomUUID(), reserva, "plantilla-vacia-" + reserva));
        assertEquals("23514", plantillaVacia.getSQLState());

        UUID operacion = UUID.randomUUID();
        ejecutar("""
                INSERT INTO operacion_pago(
                    id,propiedad_id,tipo,clave_idempotencia,payload_hash)
                VALUES (?,?,'RECONCILIAR','reconciliar:1',?)
                """, operacion, PROPIEDAD, "3".repeat(64));
        ejecutar("UPDATE operacion_pago SET estado='EN_PROCESO',intentos=1 WHERE id=?", operacion);
        ejecutar("""
                UPDATE operacion_pago
                   SET estado='FALLIDA',ultimo_error='temporal',
                       proximo_intento_en=CURRENT_TIMESTAMP + interval '1 minute'
                 WHERE id=?
                """, operacion);
        ejecutar("UPDATE operacion_pago SET estado='PENDIENTE' WHERE id=?", operacion);
        SQLException salto = assertThrows(SQLException.class,
                () -> ejecutar("UPDATE operacion_pago SET estado='COMPLETADA',completada_en=now() WHERE id=?",
                        operacion));
        assertEquals("55000", salto.getSQLState());

        UUID pago = UUID.randomUUID();
        texto("SELECT (crear_transaccion_pago(?,?,?,?,?,?,?,?,?)).id::text",
                pago, PROPIEDAD, reserva, UUID.randomUUID(), "COBRAR", "cliente:no-show",
                "4".repeat(64), 60, "USD");
        ejecutar("""
                INSERT INTO operacion_pago(
                    id,propiedad_id,transaccion_pago_id,tipo,clave_idempotencia,payload_hash)
                VALUES (?,?,?,'CREAR_CHECKOUT','crear:1',?)
                """, UUID.randomUUID(), PROPIEDAD, pago, "8".repeat(64));
        ejecutar("""
                INSERT INTO operacion_pago(
                    id,propiedad_id,transaccion_pago_id,tipo,clave_idempotencia,payload_hash)
                VALUES (?,?,?,'EXPIRAR_CHECKOUT','expirar:1',?)
                """, UUID.randomUUID(), PROPIEDAD, pago, "9".repeat(64));
        ejecutar("""
                INSERT INTO operacion_pago(
                    id,propiedad_id,transaccion_pago_id,tipo,clave_idempotencia,payload_hash)
                VALUES (?,?,?,'REEMBOLSAR','reembolsar:1',?)
                """, UUID.randomUUID(), PROPIEDAD, pago, "a".repeat(64));
        assertEquals(4, entero("SELECT count(*) FROM operacion_pago"));
        UUID aprobado = registrarEvento(pago, "evt-ns-aprobado", 1, "APROBADO", "5".repeat(64));
        ejecutar("SELECT aplicar_evento_proveedor_pago(?)", aprobado);
        ejecutar("""
                INSERT INTO reserva_habitacion(
                    id,reserva_id,habitacion_id,tipo_habitacion_id,tarifa_id,
                    fecha_entrada,fecha_salida,precio_total)
                VALUES (?,?,NULL,?,?,DATE '2026-01-04',DATE '2026-01-07',300)
                """, UUID.randomUUID(), reserva, TIPO, TARIFA);
        UUID operacionNoShow = UUID.randomUUID();
        UUID registroNoShow = uuid(texto("""
                SELECT (registrar_no_show(?,?,?,?,?,?)).id::text
                """, UUID.randomUUID(), reserva, operacionNoShow,
                "b".repeat(64), "AUTOMATICO", SISTEMA));
        UUID repetidoNoShow = uuid(texto("""
                SELECT (registrar_no_show(?,?,?,?,?,?)).id::text
                """, UUID.randomUUID(), reserva, operacionNoShow,
                "b".repeat(64), "AUTOMATICO", SISTEMA));
        assertEquals(registroNoShow, repetidoNoShow);
        SQLException noShowDistinto = assertThrows(SQLException.class, () -> texto("""
                SELECT (registrar_no_show(?,?,?,?,?,?)).id::text
                """, UUID.randomUUID(), reserva, operacionNoShow,
                "c".repeat(64), "AUTOMATICO", SISTEMA));
        assertEquals("23505", noShowDistinto.getSQLState());
        assertEquals("NO_SHOW", texto("SELECT estado FROM reserva WHERE id=?", reserva));
        assertEquals("40.00", texto("SELECT cargo_no_show::text FROM reserva WHERE id=?", reserva));
        assertEquals("100.00", texto("""
                SELECT cargo_segun_politica::text
                  FROM registro_no_show WHERE reserva_id=?
                """, reserva));
        SQLException mutacionNoShow = assertThrows(SQLException.class,
                () -> ejecutar("UPDATE registro_no_show SET cargo_neto=0 WHERE id=?", registroNoShow));
        assertEquals("55000", mutacionNoShow.getSQLState());

        UUID reembolso = registrarEvento(pago, "evt-ns-reembolso", 2, "REEMBOLSADO", "6".repeat(64));
        ejecutar("SELECT aplicar_evento_proveedor_pago(?)", reembolso);
        assertEquals("100.00", texto("SELECT cargo_neto::text FROM registro_no_show WHERE reserva_id=?", reserva));
        assertEquals("100.00", texto("SELECT cargo_no_show::text FROM reserva WHERE id=?", reserva));

        UUID reservaManual = insertarReserva(
                "CONFIRMADA", "2026-01-05", "2026-01-06", "MANU",
                POLITICA_NO_REEMBOLSABLE, 200);
        UUID operacionManual = UUID.randomUUID();
        UUID registroManual = uuid(texto("SELECT (registrar_no_show(?,?,?,?,?,?)).id::text",
                UUID.randomUUID(), reservaManual, operacionManual,
                "d".repeat(64), "MANUAL", GERENTE));
        UUID repetidoManual = uuid(texto("SELECT (registrar_no_show(?,?,?,?,?,?)).id::text",
                UUID.randomUUID(), reservaManual, operacionManual,
                "d".repeat(64), "MANUAL", GERENTE));
        assertEquals(registroManual, repetidoManual);
        assertEquals("200.00", texto("""
                SELECT cargo_segun_politica::text
                  FROM registro_no_show WHERE reserva_id=?
                """, reservaManual));
        assertEquals("NO_SHOW", texto("SELECT estado FROM reserva WHERE id=?", reservaManual));

        assertTrue(entero("""
                SELECT count(*) FROM rol
                 WHERE nombre='GERENTE'
                   AND permisos @> ARRAY['TARIFA_MODIFICAR','RESERVA_MODIFICAR',
                                          'ESTANCIA_LEER','REPORTE_VER']::text[]
                """) == 1);
    }

    private static UUID insertarReserva(String estado, String entrada, String salida, String prefijo)
            throws SQLException {
        return insertarReserva(estado, entrada, salida, prefijo, POLITICA, 100);
    }

    private static UUID insertarReserva(
            String estado, String entrada, String salida, String prefijo,
            UUID politica, int total) throws SQLException {
        UUID id = UUID.randomUUID();
        ejecutar("""
                INSERT INTO reserva(
                    id,propiedad_id,titular_id,canal_id,politica_cancelacion_id,
                    codigo_confirmacion,fecha_entrada,fecha_salida,adultos,ninos,
                    estado,descuento_porcentaje,total)
                VALUES (?,?,?,?,?,?,?::date,?::date,2,0,?,0,?)
                """, id, PROPIEDAD, HUESPED, CANAL, politica,
                (prefijo + UUID.randomUUID().toString().replace("-", "")).substring(0, 8).toUpperCase(),
                entrada, salida, estado, total);
        return id;
    }

    private static UUID registrarEvento(
            UUID pago, String referencia, long secuencia, String estado, String hash) throws SQLException {
        return uuid(texto("""
                SELECT (registrar_evento_proveedor_pago(
                    ?,?,?,?,?,?,CURRENT_TIMESTAMP)).id::text
                """, UUID.randomUUID(), pago, referencia, secuencia, estado, hash));
    }

    private static void ejecutar(String sql, Object... parametros) throws SQLException {
        try (Connection c = fuente.getConnection();
                PreparedStatement ps = preparar(c, sql, parametros)) {
            ps.execute();
        }
    }

    private static int entero(String sql, Object... parametros) throws SQLException {
        try (Connection c = fuente.getConnection();
                PreparedStatement ps = preparar(c, sql, parametros);
                ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private static String texto(String sql, Object... parametros) throws SQLException {
        try (Connection c = fuente.getConnection();
                PreparedStatement ps = preparar(c, sql, parametros);
                ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getString(1);
        }
    }

    private static PreparedStatement preparar(Connection c, String sql, Object... parametros)
            throws SQLException {
        PreparedStatement ps = c.prepareStatement(sql);
        for (int i = 0; i < parametros.length; i++) {
            ps.setObject(i + 1, parametros[i]);
        }
        return ps;
    }

    private static UUID uuid(String valor) {
        return UUID.fromString(valor);
    }
}

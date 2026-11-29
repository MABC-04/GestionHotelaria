package com.hotel.pms.operacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Phaser;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.hotel.pms.comun.AccesoDenegadoException;
import com.hotel.pms.comun.ConflictoOperacionException;
import com.hotel.pms.comun.RecursoNoEncontradoException;
import com.hotel.pms.estancia.CheckInRequest;
import com.hotel.pms.estancia.CheckOutRequest;
import com.hotel.pms.estancia.EstanciaDto;
import com.hotel.pms.estancia.EstanciaService;
import com.hotel.pms.folio.CargoRequest;
import com.hotel.pms.folio.ComprobanteDto;
import com.hotel.pms.folio.FolioService;
import com.hotel.pms.folio.MetodoPago;
import com.hotel.pms.folio.PagoRequest;
import com.hotel.pms.folio.ResultadoMovimiento;
import com.hotel.pms.limpieza.CambiarEstadoLimpiezaRequest;
import com.hotel.pms.limpieza.EstadoLimpieza;
import com.hotel.pms.limpieza.LimpiezaService;
import com.hotel.pms.limpieza.TareaLimpiezaDto;
import com.hotel.pms.seguridad.UsuarioAutenticado;

/**
 * Pruebas de servicio sobre PostgreSQL real para C-08–C-13. El DDL puro se
 * prueba en {@code EstanciaFolioIT}; aquí se cubren orquestación, autorización,
 * atomicidad, idempotencia y concurrencia.
 */
@DisplayName("Operación hotelera C-08–C-13 sobre PostgreSQL real")
@EnabledIf("postgresDisponible")
class OperacionHotelIT {

    private static final String URL = entorno("PMS_TEST_DB_URL", "jdbc:postgresql://localhost:5432/postgres");
    private static final String USUARIO_DB = entorno("PMS_DB_USER", "postgres");
    private static final String CLAVE_DB = entorno("PMS_DB_PASSWORD", "postgres");

    private static final UUID PROPIEDAD = id("00000000-0000-0000-0000-000000000001");
    private static final UUID TIPO_DOBLE = id("00000000-0000-0000-0000-000000000101");
    private static final UUID HAB_101 = id("00000000-0000-0000-0000-000000000201");
    private static final UUID HAB_102 = id("00000000-0000-0000-0000-000000000202");
    private static final UUID HAB_201 = id("00000000-0000-0000-0000-000000000203");
    private static final UUID HAB_202 = id("00000000-0000-0000-0000-000000000204");
    private static final UUID POLITICA = id("00000000-0000-0000-0000-000000000302");
    private static final UUID TARIFA = id("00000000-0000-0000-0000-000000000401");
    private static final UUID CANAL = id("00000000-0000-0000-0000-000000000501");
    private static final UUID HUESPED = id("00000000-0000-0000-0000-000000000601");
    private static final UUID GERENTE_ID = id("00000000-0000-0000-0000-000000000801");
    private static final UUID RECEPCION_ID = id("00000000-0000-0000-0000-000000000802");

    /** 15:30 en America/Guayaquil, fecha operativa 2026-01-05. */
    private static final Clock RELOJ_NORMAL =
            Clock.fixed(Instant.parse("2026-01-05T20:30:00Z"), ZoneOffset.UTC);
    private static final Clock RELOJ_ANTICIPADO =
            Clock.fixed(Instant.parse("2026-01-05T19:00:00Z"), ZoneOffset.UTC);
    private static final Clock RELOJ_SALIDA_NORMAL =
            Clock.fixed(Instant.parse("2026-01-06T16:00:00Z"), ZoneOffset.UTC);
    private static final Clock RELOJ_SALIDA_TARDIA =
            Clock.fixed(Instant.parse("2026-01-06T18:00:00Z"), ZoneOffset.UTC);

    private static final UsuarioAutenticado GERENTE = new UsuarioAutenticado(
            GERENTE_ID, "gerente", List.of("CHECKIN_REALIZAR", "CHECKOUT_REALIZAR",
                    "ESTANCIA_LEER", "FOLIO_LEER", "FOLIO_MODIFICAR",
                    "HABITACION_ESTADO_CAMBIAR", "ESTANCIA_EXCEPCION_AUTORIZAR"));
    private static final UsuarioAutenticado RECEPCION = new UsuarioAutenticado(
            RECEPCION_ID, "recepcion", List.of("CHECKIN_REALIZAR", "CHECKOUT_REALIZAR",
                    "ESTANCIA_LEER", "FOLIO_LEER", "FOLIO_MODIFICAR"));
    private static final UsuarioAutenticado LIMPIEZA = new UsuarioAutenticado(
            GERENTE_ID, "limpieza", List.of("HABITACION_ESTADO_CAMBIAR"));

    private String esquema;
    private boolean esquemaCreado;
    private PGSimpleDataSource fuente;
    private JdbcClient jdbc;
    private TransactionTemplate transaccion;

    static boolean postgresDisponible() {
        try (Connection ignored = DriverManager.getConnection(URL, USUARIO_DB, CLAVE_DB)) {
            return true;
        } catch (SQLException e) {
            System.err.println("Sin PostgreSQL en " + URL + ": " + e.getMessage());
            return false;
        }
    }

    @BeforeEach
    void preparar() {
        esquema = "pms_it_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        try (Connection admin = DriverManager.getConnection(URL, USUARIO_DB, CLAVE_DB);
                Statement sentencia = admin.createStatement()) {
            sentencia.execute("CREATE SCHEMA " + esquema);
            esquemaCreado = true;
        } catch (SQLException e) {
            Assumptions.assumeTrue(false, "No se pudo crear el esquema IT: " + e.getMessage());
        }
        fuente = new PGSimpleDataSource();
        fuente.setUrl(URL);
        fuente.setUser(USUARIO_DB);
        fuente.setPassword(CLAVE_DB);
        fuente.setCurrentSchema(esquema + ",public");
        Flyway.configure().dataSource(fuente).locations("classpath:db/migration")
                .schemas(esquema).defaultSchema(esquema).load().migrate();
        jdbc = JdbcClient.create(fuente);
        transaccion = new TransactionTemplate(new DataSourceTransactionManager(fuente));
    }

    @AfterEach
    void limpiar() {
        if (!esquemaCreado) {
            return;
        }
        try (Connection admin = DriverManager.getConnection(URL, USUARIO_DB, CLAVE_DB);
                Statement sentencia = admin.createStatement()) {
            sentencia.execute("DROP SCHEMA IF EXISTS " + esquema + " CASCADE");
        } catch (SQLException e) {
            System.err.println("No se pudo limpiar " + esquema + ": " + e.getMessage());
        }
    }

    @Test
    @DisplayName("check-in feliz crea agregado completo; repetirlo es conflicto sin mutación")
    void checkInFelizYDuplicadoAtomico() {
        UUID reserva = reserva(HAB_101, "CONFIRMADA", "2026-01-05", new BigDecimal("232.00"));
        EstanciaDto estancia = enTx(() -> estancia(RELOJ_NORMAL).checkIn(
                reserva, new CheckInRequest(null, null), RECEPCION));

        assertEquals(reserva, estancia.reserva().id());
        assertEquals("EN_CASA", estancia.reserva().estado());
        assertEquals("OCUPADA", estancia.habitacion().estadoLimpieza());
        assertEquals(new BigDecimal("232.00"), estancia.saldo());
        assertEquals(1, estancia.movimientos().size());
        assertEquals("CARGO", estancia.movimientos().get(0).tipo());
        assertEquals("EN_CASA/OCUPADA/ABIERTO/232.00", texto("""
                SELECT r.estado || '/' || h.estado_limpieza || '/' || f.estado || '/' || f.saldo
                  FROM estancia e JOIN reserva r ON r.id=e.reserva_id
                  JOIN habitacion h ON h.id=e.habitacion_id
                  JOIN folio f ON f.estancia_id=e.id WHERE e.id=:id
                """, "id", estancia.id()));
        assertEquals(3, numero("SELECT count(*) FROM bitacora WHERE entidad_id IN (:r,:e,:c)",
                "r", reserva, "e", estancia.id(), "c", estancia.movimientos().get(0).id()));

        UUID reservaInspeccionada = reserva(
                HAB_202, "CONFIRMADA", "2026-01-05", new BigDecimal("150.00"));
        EstanciaDto desdeInspeccionada = enTx(() -> estancia(RELOJ_NORMAL).checkIn(
                reservaInspeccionada, new CheckInRequest(null, null), RECEPCION));
        assertEquals("OCUPADA", desdeInspeccionada.habitacion().estadoLimpieza());

        assertThrows(ConflictoOperacionException.class, () -> enTx(() ->
                estancia(RELOJ_NORMAL).checkIn(reserva, new CheckInRequest(null, null), RECEPCION)));
        assertEquals(1, numero("SELECT count(*) FROM estancia WHERE reserva_id=:id", "id", reserva));
        assertEquals(1, numero("SELECT count(*) FROM cargo WHERE folio_id=:id", "id", estancia.folioId()));
    }

    @Test
    @DisplayName("estado, fecha y cardinalidad inválidos rechazan sin efectos parciales")
    void checkInPrecondicionesAtomicas() {
        UUID sinLineas = reserva(HAB_202, "CONFIRMADA", "2026-01-05", new BigDecimal("100.00"));
        jdbc.sql("DELETE FROM reserva_habitacion WHERE reserva_id=:id")
                .param("id", sinLineas).update();
        UUID estado = reserva(HAB_101, "PENDIENTE", "2026-01-05", new BigDecimal("100.00"));
        UUID fecha = reserva(HAB_102, "CONFIRMADA", "2026-01-06", new BigDecimal("100.00"));
        UUID lineas = reserva(HAB_201, "CONFIRMADA", "2026-01-05", new BigDecimal("100.00"));
        agregarLinea(lineas, HAB_202);

        for (UUID reserva : List.of(sinLineas, estado, fecha, lineas)) {
            assertThrows(ConflictoOperacionException.class, () -> enTx(() ->
                    estancia(RELOJ_NORMAL).checkIn(reserva, new CheckInRequest(null, null), RECEPCION)));
            assertEquals(0, numero("SELECT count(*) FROM estancia WHERE reserva_id=:id", "id", reserva));
        }
        assertEquals(0, numero("SELECT count(*) FROM folio"));
        assertEquals(0, numero("SELECT count(*) FROM cargo"));
    }

    @Test
    @DisplayName("RN-02/RN-07 exige motivo y permiso y conserva evidencia de ambas excepciones")
    void checkInExcepcionalConEvidenciaY403() {
        UUID sinMotivo = reserva(HAB_101, "CONFIRMADA", "2026-01-05", new BigDecimal("100.00"));
        actualizarHabitacion(HAB_101, "SUCIA", false);
        assertThrows(ConflictoOperacionException.class, () -> enTx(() ->
                estancia(RELOJ_ANTICIPADO).checkIn(sinMotivo, new CheckInRequest(null, null), GERENTE)));
        assertSinEstancia(sinMotivo);

        assertThrows(AccesoDenegadoException.class, () -> enTx(() ->
                estancia(RELOJ_ANTICIPADO).checkIn(sinMotivo,
                        new CheckInRequest("Llegó en vuelo nocturno", "Liberada por supervisión"), RECEPCION)));
        assertSinEstancia(sinMotivo);

        EstanciaDto creada = enTx(() -> estancia(RELOJ_ANTICIPADO).checkIn(sinMotivo,
                new CheckInRequest(" Llegó en vuelo nocturno ", " Liberada por supervisión "), GERENTE));
        assertEquals(1, numero("""
                SELECT count(*) FROM estancia
                 WHERE id=:id AND autorizacion_supervisor
                   AND autorizacion_supervisor_por=:actor AND autorizacion_supervisor_en IS NOT NULL
                   AND motivo_autorizacion_supervisor='Llegó en vuelo nocturno'
                   AND autorizacion_habitacion AND autorizacion_habitacion_por=:actor
                   AND autorizacion_habitacion_en IS NOT NULL
                   AND motivo_autorizacion_habitacion='Liberada por supervisión'
                """, "id", creada.id(), "actor", GERENTE_ID));
    }

    @Test
    @DisplayName("habitacionNoBloqueada rechaza fuera de servicio incluso con autorización")
    void checkInNuncaAdmiteHabitacionFueraDeServicio() {
        UUID bloqueadaPorBandera = reserva(
                HAB_101, "CONFIRMADA", "2026-01-05", new BigDecimal("100.00"));
        UUID bloqueadaPorEstado = reserva(
                HAB_102, "CONFIRMADA", "2026-01-05", new BigDecimal("100.00"));
        actualizarHabitacion(HAB_101, "LIMPIA", true);
        actualizarHabitacion(HAB_102, "FUERA_DE_SERVICIO", false);

        assertAll(
                () -> {
                    assertThrows(ConflictoOperacionException.class, () -> enTx(() ->
                            estancia(RELOJ_NORMAL).checkIn(bloqueadaPorBandera,
                                    new CheckInRequest(null, null), GERENTE)));
                    assertSinEstancia(bloqueadaPorBandera);
                    assertEquals("LIMPIA/true", texto("""
                            SELECT estado_limpieza || '/' || fuera_de_servicio
                              FROM habitacion WHERE id=:id
                            """, "id", HAB_101));
                },
                () -> {
                    assertThrows(ConflictoOperacionException.class, () -> enTx(() ->
                            estancia(RELOJ_NORMAL).checkIn(bloqueadaPorEstado,
                                    new CheckInRequest(null, "No debe bastar una excepción"), GERENTE)));
                    assertSinEstancia(bloqueadaPorEstado);
                    assertEquals("FUERA_DE_SERVICIO/false", texto("""
                            SELECT estado_limpieza || '/' || fuera_de_servicio
                              FROM habitacion WHERE id=:id
                            """, "id", HAB_102));
                });
    }

    @Test
    @DisplayName("consultas exigen permisos, devuelven DTO/movimientos y distinguen no encontrado")
    void consultasDeEstanciaYFolio() {
        UUID reserva = reserva(HAB_101, "CONFIRMADA", "2026-01-05", new BigDecimal("100.00"));
        EstanciaDto creada = enTx(() -> estancia(RELOJ_NORMAL).checkIn(
                reserva, new CheckInRequest(null, null), RECEPCION));
        UsuarioAutenticado ninguno = new UsuarioAutenticado(RECEPCION_ID, "sin-permisos", List.of());

        assertThrows(AccesoDenegadoException.class, () -> estancia(RELOJ_NORMAL).listar(ninguno));
        assertThrows(AccesoDenegadoException.class, () -> folio(RELOJ_NORMAL).comprobante(creada.folioId(), ninguno));
        assertThrows(RecursoNoEncontradoException.class,
                () -> estancia(RELOJ_NORMAL).obtener(UUID.randomUUID(), RECEPCION));
        assertThrows(RecursoNoEncontradoException.class,
                () -> folio(RELOJ_NORMAL).comprobante(UUID.randomUUID(), RECEPCION));

        EstanciaDto obtenida = estancia(RELOJ_NORMAL).obtener(creada.id(), RECEPCION);
        ComprobanteDto comprobante = folio(RELOJ_NORMAL).comprobante(creada.folioId(), RECEPCION);
        assertEquals(1, estancia(RELOJ_NORMAL).listar(RECEPCION).size());
        assertEquals("101", obtenida.habitacion().numero());
        assertEquals(creada.id(), comprobante.estanciaId());
        assertFalse(comprobante.fiscal());
        assertEquals(1, comprobante.movimientos().size());
    }

    @Test
    @DisplayName("cargo/pago son idempotentes, auditados y sobrepago revierte como conflicto de dominio")
    void movimientosIdempotentesYAtomicos() {
        EstanciaDto estancia = checkIn(HAB_101, new BigDecimal("100.00"), RELOJ_NORMAL);
        FolioService folios = folio(RELOJ_NORMAL);
        UUID operacionCargo = UUID.randomUUID();
        CargoRequest cargo = new CargoRequest(operacionCargo, " Minibar ", new BigDecimal("25.00"));
        ResultadoMovimiento primero = enTx(() -> folios.registrarCargo(estancia.folioId(), cargo, RECEPCION));
        ResultadoMovimiento repetido = enTx(() -> folios.registrarCargo(estancia.folioId(),
                new CargoRequest(operacionCargo, "Minibar", new BigDecimal("25.0")), RECEPCION));
        assertTrue(primero.creado());
        assertFalse(repetido.creado());
        assertEquals(primero.movimiento().id(), repetido.movimiento().id());
        assertEquals(1, numero("SELECT count(*) FROM cargo WHERE operacion_id=:id", "id", operacionCargo));
        assertEquals(1, numero("SELECT count(*) FROM bitacora WHERE entidad_id=:id", "id", primero.movimiento().id()));
        assertThrows(ConflictoOperacionException.class, () -> enTx(() -> folios.registrarCargo(
                estancia.folioId(), new CargoRequest(operacionCargo, "Cena", new BigDecimal("25.00")), RECEPCION)));

        UUID operacionPago = UUID.randomUUID();
        ResultadoMovimiento pago = enTx(() -> folios.registrarPago(estancia.folioId(),
                new PagoRequest(operacionPago, MetodoPago.TARJETA, new BigDecimal("20.00"), "  POS-9  "), RECEPCION));
        ResultadoMovimiento pagoRepetido = enTx(() -> folios.registrarPago(estancia.folioId(),
                new PagoRequest(operacionPago, MetodoPago.TARJETA, new BigDecimal("20.0"), "POS-9"), RECEPCION));
        assertFalse(pagoRepetido.creado());
        assertEquals(pago.movimiento().id(), pagoRepetido.movimiento().id());
        assertEquals(1, numero("SELECT count(*) FROM pago WHERE operacion_id=:id", "id", operacionPago));
        assertEquals(1, numero("SELECT count(*) FROM bitacora WHERE entidad_id=:id",
                "id", pago.movimiento().id()));
        assertThrows(ConflictoOperacionException.class, () -> enTx(() -> folios.registrarPago(
                estancia.folioId(), new PagoRequest(operacionPago, MetodoPago.EFECTIVO,
                        new BigDecimal("20.00"), "POS-9"), RECEPCION)));
        assertEquals("20.00", texto("""
                SELECT valor_nuevo FROM bitacora
                 WHERE entidad='pago' AND entidad_id=:id AND accion='REGISTRAR' AND campo='monto'
                """, "id", pago.movimiento().id()));
        assertEquals("POS-9", texto("SELECT referencia FROM pago WHERE id=:id", "id", pago.movimiento().id()));

        BigDecimal saldoAntes = decimal("SELECT saldo FROM folio WHERE id=:id", "id", estancia.folioId());
        long pagosAntes = numero("SELECT count(*) FROM pago WHERE folio_id=:id", "id", estancia.folioId());
        assertThrows(ConflictoOperacionException.class, () -> enTx(() -> folios.registrarPago(
                estancia.folioId(), new PagoRequest(UUID.randomUUID(), MetodoPago.EFECTIVO,
                        saldoAntes.add(BigDecimal.ONE), null), RECEPCION)));
        assertEquals(saldoAntes, decimal("SELECT saldo FROM folio WHERE id=:id", "id", estancia.folioId()));
        assertEquals(pagosAntes, numero("SELECT count(*) FROM pago WHERE folio_id=:id", "id", estancia.folioId()));
    }

    @Test
    @DisplayName("carrera idempotente equivalente crea un movimiento y devuelve uno existente")
    void carreraMismoOperacionId() throws Exception {
        EstanciaDto estancia = checkIn(HAB_101, new BigDecimal("100.00"), RELOJ_NORMAL);
        UUID operacion = UUID.randomUUID();
        CargoRequest solicitud = new CargoRequest(operacion, "Lavandería", new BigDecimal("17.00"));
        Phaser inicio = new Phaser(3);
        ExecutorService ejecutor = Executors.newFixedThreadPool(2);
        try {
            List<Future<ResultadoMovimiento>> resultados = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                resultados.add(ejecutor.submit(() -> {
                    inicio.arriveAndAwaitAdvance();
                    return enTx(() -> folio(RELOJ_NORMAL)
                            .registrarCargo(estancia.folioId(), solicitud, RECEPCION));
                }));
            }
            inicio.arriveAndAwaitAdvance();
            ResultadoMovimiento uno = resultados.get(0).get();
            ResultadoMovimiento dos = resultados.get(1).get();
            assertEquals(1, List.of(uno, dos).stream().filter(ResultadoMovimiento::creado).count());
            assertEquals(uno.movimiento().id(), dos.movimiento().id());
            assertEquals(1, numero("SELECT count(*) FROM cargo WHERE operacion_id=:id", "id", operacion));
            assertEquals(new BigDecimal("117.00"),
                    decimal("SELECT saldo FROM folio WHERE id=:id", "id", estancia.folioId()));
            assertEquals(1, numero("SELECT count(*) FROM bitacora WHERE entidad_id=:id",
                    "id", uno.movimiento().id()));
        } finally {
            ejecutor.shutdownNow();
        }
    }

    @Test
    @DisplayName("check-out normal y excepcional preservan autorización, estados y comprobante no fiscal")
    void checkOutNormalSaldoPendienteYTardio() {
        EstanciaDto normal = checkIn(HAB_101, new BigDecimal("40.00"), RELOJ_NORMAL);
        enTx(() -> folio(RELOJ_SALIDA_NORMAL).registrarPago(normal.folioId(),
                new PagoRequest(UUID.randomUUID(), MetodoPago.EFECTIVO, new BigDecimal("40.00"), null), RECEPCION));
        EstanciaDto finalizada = enTx(() -> estancia(RELOJ_SALIDA_NORMAL).checkOut(
                normal.id(), new CheckOutRequest(null, null), RECEPCION));
        assertEquals("FINALIZADA", finalizada.reserva().estado());
        assertEquals("SUCIA", finalizada.habitacion().estadoLimpieza());
        assertEquals("CERRADO", finalizada.estadoFolio());
        assertFalse(folio(RELOJ_SALIDA_NORMAL).comprobante(normal.folioId(), RECEPCION).fiscal());

        EstanciaDto excepcional = checkIn(HAB_102, new BigDecimal("60.00"), RELOJ_NORMAL);
        assertThrows(AccesoDenegadoException.class, () -> enTx(() -> estancia(RELOJ_SALIDA_TARDIA).checkOut(
                excepcional.id(), new CheckOutRequest("Demora médica", "Convenio corporativo"), RECEPCION)));
        assertEquals("EN_CASA/OCUPADA/ABIERTO", texto("""
                SELECT r.estado || '/' || h.estado_limpieza || '/' || f.estado
                  FROM estancia e JOIN reserva r ON r.id=e.reserva_id
                  JOIN habitacion h ON h.id=e.habitacion_id
                  JOIN folio f ON f.estancia_id=e.id WHERE e.id=:id
                """, "id", excepcional.id()));
        assertNull(estancia(RELOJ_NORMAL).obtener(excepcional.id(), GERENTE).salidaReal());

        EstanciaDto salida = enTx(() -> estancia(RELOJ_SALIDA_TARDIA).checkOut(excepcional.id(),
                new CheckOutRequest(" Demora médica ", " Convenio corporativo "), GERENTE));
        assertEquals("SALDO_PENDIENTE", salida.estadoFolio());
        assertEquals(1, numero("""
                SELECT count(*) FROM estancia WHERE id=:id
                  AND autorizacion_salida_tardia
                  AND autorizacion_salida_tardia_por=:actor
                  AND autorizacion_salida_tardia_en IS NOT NULL
                  AND motivo_autorizacion_salida_tardia='Demora médica'
                """, "id", salida.id(), "actor", GERENTE_ID));
        assertEquals(1, numero("""
                SELECT count(*) FROM bitacora WHERE entidad='estancia' AND entidad_id=:id
                  AND usuario_id=:actor AND accion='AUTORIZAR' AND campo='saldo_pendiente'
                  AND valor_nuevo='Convenio corporativo' AND fecha IS NOT NULL
                """, "id", salida.id(), "actor", GERENTE_ID));
    }

    @Test
    @DisplayName("housekeeping deriva prioridad, obliga la cadena y serializa intentos iguales")
    void housekeepingCadenaBitacoraYConcurrencia() throws Exception {
        actualizarHabitacion(HAB_101, "SUCIA", false);
        actualizarHabitacion(HAB_102, "SUCIA", false);
        reserva(HAB_102, "CONFIRMADA", "2026-01-05", new BigDecimal("10.00"));
        List<TareaLimpiezaDto> tareas = limpieza(RELOJ_NORMAL).listar(LIMPIEZA);
        assertEquals(HAB_102, tareas.get(0).habitacionId());

        LimpiezaService servicio = limpieza(RELOJ_NORMAL);
        assertEquals(EstadoLimpieza.EN_LIMPIEZA, enTx(() -> servicio.cambiarEstado(HAB_101,
                new CambiarEstadoLimpiezaRequest(EstadoLimpieza.EN_LIMPIEZA), LIMPIEZA)).estado());
        assertEquals(EstadoLimpieza.LIMPIA, enTx(() -> servicio.cambiarEstado(HAB_101,
                new CambiarEstadoLimpiezaRequest(EstadoLimpieza.LIMPIA), LIMPIEZA)).estado());
        assertEquals(EstadoLimpieza.INSPECCIONADA, enTx(() -> servicio.cambiarEstado(HAB_101,
                new CambiarEstadoLimpiezaRequest(EstadoLimpieza.INSPECCIONADA), LIMPIEZA)).estado());
        assertEquals(3, numero("""
                SELECT count(*) FROM bitacora WHERE entidad='habitacion' AND entidad_id=:id
                  AND accion='CAMBIAR_ESTADO' AND campo='estado_limpieza'
                """, "id", HAB_101));
        assertThrows(ConflictoOperacionException.class, () -> enTx(() -> servicio.cambiarEstado(HAB_101,
                new CambiarEstadoLimpiezaRequest(EstadoLimpieza.INSPECCIONADA), LIMPIEZA)));
        actualizarHabitacion(HAB_201, "OCUPADA", false);
        assertThrows(ConflictoOperacionException.class, () -> enTx(() -> servicio.cambiarEstado(HAB_201,
                new CambiarEstadoLimpiezaRequest(EstadoLimpieza.SUCIA), LIMPIEZA)));
        actualizarHabitacion(HAB_202, "FUERA_DE_SERVICIO", true);
        assertThrows(ConflictoOperacionException.class, () -> enTx(() -> servicio.cambiarEstado(HAB_202,
                new CambiarEstadoLimpiezaRequest(EstadoLimpieza.SUCIA), LIMPIEZA)));
        assertThrows(ConflictoOperacionException.class, () -> enTx(() -> servicio.cambiarEstado(HAB_102,
                new CambiarEstadoLimpiezaRequest(EstadoLimpieza.LIMPIA), LIMPIEZA)));

        Phaser inicio = new Phaser(3);
        ExecutorService ejecutor = Executors.newFixedThreadPool(2);
        try {
            List<Future<String>> resultados = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                resultados.add(ejecutor.submit(() -> {
                    inicio.arriveAndAwaitAdvance();
                    try {
                        enTx(() -> limpieza(RELOJ_NORMAL).cambiarEstado(HAB_102,
                                new CambiarEstadoLimpiezaRequest(EstadoLimpieza.EN_LIMPIEZA), LIMPIEZA));
                        return "OK";
                    } catch (ConflictoOperacionException e) {
                        return "CONFLICTO";
                    }
                }));
            }
            inicio.arriveAndAwaitAdvance();
            List<String> valores = List.of(resultados.get(0).get(), resultados.get(1).get());
            assertEquals(1, valores.stream().filter("OK"::equals).count(), valores.toString());
            assertEquals(1, valores.stream().filter("CONFLICTO"::equals).count(), valores.toString());
        } finally {
            ejecutor.shutdownNow();
        }
    }

    private EstanciaDto checkIn(UUID habitacion, BigDecimal total, Clock reloj) {
        UUID reserva = reserva(habitacion, "CONFIRMADA", "2026-01-05", total);
        return enTx(() -> estancia(reloj).checkIn(reserva, new CheckInRequest(null, null), RECEPCION));
    }

    private EstanciaService estancia(Clock reloj) {
        FolioService folios = folio(reloj);
        return new EstanciaService(jdbc, reloj, folios);
    }

    private FolioService folio(Clock reloj) {
        return new FolioService(jdbc, reloj);
    }

    private LimpiezaService limpieza(Clock reloj) {
        return new LimpiezaService(jdbc, reloj);
    }

    private UUID reserva(UUID habitacion, String estado, String entrada, BigDecimal total) {
        UUID reserva = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO reserva(id,propiedad_id,titular_id,canal_id,politica_cancelacion_id,
                                    codigo_confirmacion,fecha_entrada,fecha_salida,adultos,ninos,
                                    estado,descuento_porcentaje,total)
                VALUES (:id,:propiedad,:huesped,:canal,:politica,:codigo,
                        CAST(:entrada AS date),CAST(:entrada AS date)+1,2,0,:estado,0,:total)
                """)
                .param("id", reserva).param("propiedad", PROPIEDAD).param("huesped", HUESPED)
                .param("canal", CANAL).param("politica", POLITICA).param("codigo", codigo())
                .param("entrada", entrada).param("estado", estado).param("total", total).update();
        agregarLinea(reserva, habitacion);
        return reserva;
    }

    private void agregarLinea(UUID reserva, UUID habitacion) {
        UUID tipo = habitacion.equals(HAB_101) || habitacion.equals(HAB_102) ? TIPO_DOBLE
                : id("00000000-0000-0000-0000-000000000102");
        UUID tarifa = tipo.equals(TIPO_DOBLE) ? TARIFA
                : id("00000000-0000-0000-0000-000000000402");
        jdbc.sql("""
                INSERT INTO reserva_habitacion(id,reserva_id,habitacion_id,tipo_habitacion_id,
                                               tarifa_id,fecha_entrada,fecha_salida,precio_total)
                SELECT :id,r.id,:habitacion,:tipo,:tarifa,r.fecha_entrada,r.fecha_salida,r.total
                  FROM reserva r WHERE r.id=:reserva
                """)
                .param("id", UUID.randomUUID()).param("habitacion", habitacion).param("tipo", tipo)
                .param("tarifa", tarifa).param("reserva", reserva).update();
    }

    private void actualizarHabitacion(UUID id, String estado, boolean fueraServicio) {
        jdbc.sql("UPDATE habitacion SET estado_limpieza=:estado, fuera_de_servicio=:fuera WHERE id=:id")
                .param("estado", estado).param("fuera", fueraServicio).param("id", id).update();
    }

    private void assertSinEstancia(UUID reserva) {
        assertEquals(0, numero("SELECT count(*) FROM estancia WHERE reserva_id=:id", "id", reserva));
        assertEquals("CONFIRMADA", texto("SELECT estado FROM reserva WHERE id=:id", "id", reserva));
    }

    private <T> T enTx(Operacion<T> operacion) {
        return transaccion.execute(estado -> operacion.ejecutar());
    }

    private long numero(String sql, Object... parametros) {
        return consulta(sql, Long.class, parametros);
    }

    private String texto(String sql, Object... parametros) {
        return consulta(sql, String.class, parametros);
    }

    private BigDecimal decimal(String sql, Object... parametros) {
        return consulta(sql, BigDecimal.class, parametros);
    }

    private <T> T consulta(String sql, Class<T> tipo, Object... parametros) {
        JdbcClient.StatementSpec sentencia = jdbc.sql(sql);
        for (int i = 0; i < parametros.length; i += 2) {
            sentencia = sentencia.param((String) parametros[i], parametros[i + 1]);
        }
        return sentencia.query(tipo).single();
    }

    private static UUID id(String valor) {
        return UUID.fromString(valor);
    }

    private static String codigo() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
    }

    private static String entorno(String nombre, String defecto) {
        String valor = System.getenv(nombre);
        return valor == null || valor.isBlank() ? defecto : valor;
    }

    @FunctionalInterface
    private interface Operacion<T> {
        T ejecutar();
    }
}

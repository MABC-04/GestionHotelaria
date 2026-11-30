-- Datos deterministas de aceptación S4.3. Solo se aplica sobre la base aislada.
-- No contiene usuarios ni credenciales.

INSERT INTO reserva (
    id, propiedad_id, titular_id, canal_id, politica_cancelacion_id,
    codigo_confirmacion, fecha_entrada, fecha_salida, adultos, ninos,
    estado, descuento_porcentaje, total
) VALUES (
    '40000000-0000-0000-0000-000000000101',
    '00000000-0000-0000-0000-000000000001',
    '00000000-0000-0000-0000-000000000601',
    '00000000-0000-0000-0000-000000000501',
    '00000000-0000-0000-0000-000000000302',
    'S4HIST01', DATE '2026-09-01', DATE '2026-09-03', 2, 0,
    'FINALIZADA', 10, 180
);

INSERT INTO reserva_habitacion (
    id, reserva_id, habitacion_id, tipo_habitacion_id, tarifa_id,
    fecha_entrada, fecha_salida, precio_total
) VALUES (
    '40000000-0000-0000-0000-000000000201',
    '40000000-0000-0000-0000-000000000101',
    '00000000-0000-0000-0000-000000000201',
    '00000000-0000-0000-0000-000000000101',
    '00000000-0000-0000-0000-000000000401',
    DATE '2026-09-01', DATE '2026-09-03', 200
);

BEGIN;

INSERT INTO estancia (
    id, reserva_id, reserva_habitacion_id, habitacion_id, propiedad_id,
    llegada_real, salida_real
) VALUES (
    '40000000-0000-0000-0000-000000000301',
    '40000000-0000-0000-0000-000000000101',
    '40000000-0000-0000-0000-000000000201',
    '00000000-0000-0000-0000-000000000201',
    '00000000-0000-0000-0000-000000000001',
    TIMESTAMPTZ '2026-09-01 15:00:00-05',
    TIMESTAMPTZ '2026-09-03 11:00:00-05'
);

INSERT INTO folio (id, estancia_id, estado, saldo) VALUES (
    '40000000-0000-0000-0000-000000000401',
    '40000000-0000-0000-0000-000000000301',
    'CERRADO',
    0
);

COMMIT;

INSERT INTO reserva (
    id, propiedad_id, titular_id, canal_id, politica_cancelacion_id,
    codigo_confirmacion, fecha_entrada, fecha_salida, adultos, ninos,
    estado, descuento_porcentaje, total
) VALUES (
    '40000000-0000-0000-0000-000000000102',
    '00000000-0000-0000-0000-000000000001',
    '00000000-0000-0000-0000-000000000601',
    '00000000-0000-0000-0000-000000000501',
    '00000000-0000-0000-0000-000000000302',
    'S4CURR01', DATE '2026-09-02', DATE '2026-09-04', 2, 0,
    'CONFIRMADA', 0, 200
);

INSERT INTO reserva_habitacion (
    id, reserva_id, habitacion_id, tipo_habitacion_id, tarifa_id,
    fecha_entrada, fecha_salida, precio_total
) VALUES (
    '40000000-0000-0000-0000-000000000202',
    '40000000-0000-0000-0000-000000000102',
    '00000000-0000-0000-0000-000000000202',
    '00000000-0000-0000-0000-000000000101',
    '00000000-0000-0000-0000-000000000401',
    DATE '2026-09-02', DATE '2026-09-04', 200
);

INSERT INTO reserva (
    id, propiedad_id, titular_id, canal_id, politica_cancelacion_id,
    codigo_confirmacion, fecha_entrada, fecha_salida, adultos, ninos,
    estado, total, fecha_cancelacion, motivo_cancelacion
) VALUES (
    '40000000-0000-0000-0000-000000000103',
    '00000000-0000-0000-0000-000000000001',
    '00000000-0000-0000-0000-000000000602',
    '00000000-0000-0000-0000-000000000503',
    '00000000-0000-0000-0000-000000000302',
    'S4CANC01', DATE '2026-09-20', DATE '2026-09-21', 1, 0,
    'CANCELADA', 100, TIMESTAMPTZ '2026-09-02 10:00:00-05',
    'Cancelación controlada S4.3'
);

INSERT INTO bitacora (
    id, usuario_id, entidad, entidad_id, campo,
    valor_anterior, valor_nuevo, accion, fecha
)
SELECT
    md5('s4-bitacora-' || n)::uuid,
    '00000000-0000-0000-0000-000000000801',
    'huesped',
    '00000000-0000-0000-0000-000000000601',
    'estado_preferencia',
    'anterior-' || n,
    'nuevo-' || n,
    'MODIFICAR',
    TIMESTAMPTZ '2026-11-29 12:00:00-05' + n * INTERVAL '1 minute'
FROM generate_series(1, 12) AS n;

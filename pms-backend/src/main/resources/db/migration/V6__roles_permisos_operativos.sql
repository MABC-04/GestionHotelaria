-- ============================================================================
-- V6 — Roles y permisos operativos de estancia/folio (C-06)
-- No crea usuarios ni credenciales.
-- ============================================================================

ALTER TABLE rol DROP CONSTRAINT rol_permisos_validos;

ALTER TABLE rol
    ADD CONSTRAINT rol_permisos_validos CHECK (permisos <@ ARRAY[
        'RESERVA_CREAR','RESERVA_MODIFICAR','RESERVA_CANCELAR',
        'DESCUENTO_APLICAR','DESCUENTO_APROBAR',
        'CHECKIN_REALIZAR','CHECKOUT_REALIZAR','FOLIO_MODIFICAR',
        'HABITACION_ESTADO_CAMBIAR','TARIFA_MODIFICAR',
        'CIERRE_EJECUTAR','EXCEPCION_CIERRE',
        'USUARIO_ADMINISTRAR','REPORTE_VER','OVERBOOKING_HABILITAR',
        'RESERVA_CONFIRMAR',
        'ESTANCIA_LEER','FOLIO_LEER','ESTANCIA_EXCEPCION_AUTORIZAR'
    ]::text[]);

-- Se conserva el conjunto previo y cada permiso nuevo se agrega una sola vez.
UPDATE rol
   SET permisos = array_append(permisos, 'ESTANCIA_LEER')
 WHERE nombre IN ('GERENTE', 'RECEPCION')
   AND NOT ('ESTANCIA_LEER' = ANY (permisos));

UPDATE rol
   SET permisos = array_append(permisos, 'FOLIO_LEER')
 WHERE nombre IN ('GERENTE', 'RECEPCION')
   AND NOT ('FOLIO_LEER' = ANY (permisos));

UPDATE rol
   SET permisos = array_append(permisos, 'ESTANCIA_EXCEPCION_AUTORIZAR')
 WHERE nombre = 'GERENTE'
   AND NOT ('ESTANCIA_EXCEPCION_AUTORIZAR' = ANY (permisos));

UPDATE rol
   SET permisos = array_append(permisos, 'FOLIO_MODIFICAR')
 WHERE nombre = 'RECEPCION'
   AND NOT ('FOLIO_MODIFICAR' = ANY (permisos));

-- UUID reservado para el nuevo rol; SISTEMA no se modifica y conserva {}.
INSERT INTO rol (id, nombre, permisos) VALUES (
    '00000000-0000-0000-0000-000000000704',
    'LIMPIEZA',
    ARRAY['HABITACION_ESTADO_CAMBIAR']::text[]
);

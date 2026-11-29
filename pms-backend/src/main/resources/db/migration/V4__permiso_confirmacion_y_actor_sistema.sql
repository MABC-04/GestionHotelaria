-- ============================================================================
-- V4 — Permiso de confirmación y actor técnico para trabajos automáticos
--
-- Dependencia técnica mínima de C-01/C-02. No incorpora retenciones, estancia,
-- folio ni usuarios operativos.
-- ============================================================================

-- El cambio de restricción y los datos se aplican en la misma transacción de
-- Flyway, por lo que ningún estado intermedio queda visible.
ALTER TABLE rol DROP CONSTRAINT rol_permisos_validos;

ALTER TABLE rol
    ADD CONSTRAINT rol_permisos_validos CHECK (permisos <@ ARRAY[
        'RESERVA_CREAR','RESERVA_MODIFICAR','RESERVA_CANCELAR',
        'DESCUENTO_APLICAR','DESCUENTO_APROBAR',
        'CHECKIN_REALIZAR','CHECKOUT_REALIZAR','FOLIO_MODIFICAR',
        'HABITACION_ESTADO_CAMBIAR','TARIFA_MODIFICAR',
        'CIERRE_EJECUTAR','EXCEPCION_CIERRE',
        'USUARIO_ADMINISTRAR','REPORTE_VER','OVERBOOKING_HABILITAR',
        'RESERVA_CONFIRMAR'
    ]::text[]);

-- array_append conserva el orden previo y la condición evita duplicados.
UPDATE rol
   SET permisos = array_append(permisos, 'RESERVA_CONFIRMAR')
 WHERE nombre IN ('GERENTE', 'RECEPCION')
   AND NOT ('RESERVA_CONFIRMAR' = ANY (permisos));

-- Actor no operativo para satisfacer la FK de bitácora del job de RN-06.
-- El marcador no es un hash de contraseña utilizable y la cuenta queda inactiva.
INSERT INTO rol (id, nombre, permisos) VALUES
    ('00000000-0000-0000-0000-000000000703', 'SISTEMA', ARRAY[]::text[]);

INSERT INTO usuario (
    id, rol_id, nombre_usuario, correo, activo, clave_hash
) VALUES (
    '00000000-0000-0000-0000-000000000803',
    '00000000-0000-0000-0000-000000000703',
    'sistema_job',
    'sistema@pms.invalid',
    false,
    '!CUENTA_BLOQUEADA_SIN_CREDENCIAL!'
);

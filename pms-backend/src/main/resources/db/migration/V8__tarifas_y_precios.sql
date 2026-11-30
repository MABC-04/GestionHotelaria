-- D0.2 / HU-18: administración concurrente de tarifas y precios nocturnos.
-- Las vigencias de tarifa son inclusivas en ambos extremos.

ALTER TABLE tarifa
    ADD CONSTRAINT tarifa_activa_sin_solape
    EXCLUDE USING gist (
        tipo_habitacion_id WITH =,
        plan WITH =,
        daterange(vigencia_inicio, vigencia_fin, '[]') WITH &&
    ) WHERE (activa);

-- V1 admitía importes cero. Se conservan esos datos legados, pero PostgreSQL
-- aplica el nuevo contrato a toda inserción o modificación desde V8.
ALTER TABLE precio_noche
    ADD CONSTRAINT precio_noche_monto_positivo
    CHECK (monto > 0) NOT VALID;

CREATE OR REPLACE FUNCTION validar_precio_noche_en_vigencia()
RETURNS trigger AS $$
DECLARE
    v_inicio date;
    v_fin date;
BEGIN
    -- El bloqueo compartido serializa la comprobación con cambios de vigencia.
    SELECT vigencia_inicio, vigencia_fin
      INTO v_inicio, v_fin
      FROM tarifa
     WHERE id = NEW.tarifa_id
     FOR SHARE;

    -- Si la tarifa no existe, la FK conserva su SQLState 23503.
    IF FOUND AND NEW.fecha NOT BETWEEN v_inicio AND v_fin THEN
        RAISE EXCEPTION
            'la fecha del precio nocturno está fuera de la vigencia de la tarifa'
            USING ERRCODE = '23514',
                  CONSTRAINT = 'precio_noche_en_vigencia',
                  TABLE = 'precio_noche';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_precio_noche_en_vigencia
    BEFORE INSERT OR UPDATE OF tarifa_id, fecha ON precio_noche
    FOR EACH ROW EXECUTE FUNCTION validar_precio_noche_en_vigencia();

CREATE OR REPLACE FUNCTION validar_precios_al_cambiar_vigencia()
RETURNS trigger AS $$
BEGIN
    IF EXISTS (
        SELECT 1
          FROM precio_noche
         WHERE tarifa_id = NEW.id
           AND fecha NOT BETWEEN NEW.vigencia_inicio AND NEW.vigencia_fin
    ) THEN
        RAISE EXCEPTION
            'la nueva vigencia deja precios nocturnos fuera de rango'
            USING ERRCODE = '23514',
                  CONSTRAINT = 'precio_noche_en_vigencia',
                  TABLE = 'tarifa';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_tarifa_validar_precios_vigencia
    BEFORE UPDATE OF vigencia_inicio, vigencia_fin ON tarifa
    FOR EACH ROW
    WHEN (
        OLD.vigencia_inicio IS DISTINCT FROM NEW.vigencia_inicio
        OR OLD.vigencia_fin IS DISTINCT FROM NEW.vigencia_fin
    )
    EXECUTE FUNCTION validar_precios_al_cambiar_vigencia();

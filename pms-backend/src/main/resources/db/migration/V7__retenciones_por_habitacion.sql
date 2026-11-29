-- D0.1: retención autoritativa de una habitación concreta.
-- Todas las comparaciones temporales usan el reloj de PostgreSQL y los rangos
-- hoteleros son semiabiertos [entrada, salida).

ALTER TABLE habitacion
    ADD CONSTRAINT habitacion_id_tipo_unicos UNIQUE (id, tipo_habitacion_id);

ALTER TABLE retencion_inventario ADD COLUMN habitacion_id uuid;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM retencion_inventario WHERE habitacion_id IS NULL) THEN
        RAISE EXCEPTION
            'V7 no puede inferir la habitación de retenciones anteriores; deben migrarse explícitamente'
            USING ERRCODE = '23502';
    END IF;
END;
$$;

ALTER TABLE retencion_inventario
    ALTER COLUMN habitacion_id SET NOT NULL,
    ADD CONSTRAINT retencion_habitacion_tipo_fk
        FOREIGN KEY (habitacion_id, tipo_habitacion_id)
        REFERENCES habitacion (id, tipo_habitacion_id),
    ADD CONSTRAINT retencion_cantidad_unitaria CHECK (cantidad = 1),
    ADD CONSTRAINT retencion_consumo_estado CHECK (
        (estado = 'CONSUMIDA'
         AND reserva_id IS NOT NULL
         AND consumida_en IS NOT NULL
         AND consumida_en >= creada_en
         AND consumida_en < expira_en)
        OR
        (estado <> 'CONSUMIDA' AND consumida_en IS NULL)
    ),
    ADD CONSTRAINT retencion_token_unico UNIQUE (token_sesion);

CREATE INDEX retencion_habitacion_rango_idx
    ON retencion_inventario (habitacion_id, fecha_entrada, fecha_salida);

-- Da el mismo SQLState que rh_sin_solape a todos los conflictos de ocupación.
CREATE OR REPLACE FUNCTION conflicto_ocupacion(p_detalle text) RETURNS void AS $$
BEGIN
    RAISE EXCEPTION 'conflicto de ocupación de habitación'
        USING ERRCODE = '23P01',
              CONSTRAINT = 'ocupacion_habitacion_sin_solape',
              DETAIL = p_detalle;
END;
$$ LANGUAGE plpgsql;

CREATE OR REPLACE FUNCTION auditar_expiracion_retencion_ttl(
    p_reserva_id uuid,
    p_fecha timestamptz
) RETURNS void AS $$
BEGIN
    -- El UUID determinista hace idempotente la auditoría incluso si dos caminos
    -- intentasen registrar la misma transición. El actor existe desde V4.
    INSERT INTO bitacora (
        id, usuario_id, entidad, entidad_id, campo,
        valor_anterior, valor_nuevo, accion, fecha
    ) VALUES (
        md5(p_reserva_id::text || ':retencion-ttl:EXPIRAR')::uuid,
        '00000000-0000-0000-0000-000000000803'::uuid,
        'reserva', p_reserva_id, 'estado',
        'PENDIENTE', 'EXPIRADA', 'EXPIRAR', p_fecha
    )
    ON CONFLICT (id) DO NOTHING;
END;
$$ LANGUAGE plpgsql;

CREATE OR REPLACE FUNCTION expirar_retenciones_habitacion(
    p_habitacion_id uuid,
    p_instante timestamptz,
    p_omitir_reserva uuid DEFAULT NULL
) RETURNS integer AS $$
DECLARE
    v_reservas uuid[];
    v_reservas_expiradas uuid[];
    v_reserva_expirada uuid;
    v_cantidad integer;
BEGIN
    -- El llamador debe poseer el bloqueo de la fila de habitacion.
    SELECT array_agg(DISTINCT reserva_id) FILTER (WHERE reserva_id IS NOT NULL)
      INTO v_reservas
      FROM retencion_inventario
     WHERE habitacion_id = p_habitacion_id
       AND estado = 'ACTIVA'
       AND expira_en <= p_instante;

    UPDATE retencion_inventario
       SET estado = 'EXPIRADA', consumida_en = NULL
     WHERE habitacion_id = p_habitacion_id
       AND estado = 'ACTIVA'
       AND expira_en <= p_instante;
    GET DIAGNOSTICS v_cantidad = ROW_COUNT;

    IF v_reservas IS NOT NULL THEN
        WITH transicionadas AS (
            UPDATE reserva r
               SET estado = 'EXPIRADA',
                   modificada_en = p_instante,
                   modificada_por =
                       '00000000-0000-0000-0000-000000000803'::uuid
             WHERE r.id = ANY (v_reservas)
               AND r.id IS DISTINCT FROM p_omitir_reserva
               AND r.estado = 'PENDIENTE'
               AND EXISTS (
                   SELECT 1 FROM garantia g
                    WHERE g.reserva_id = r.id
                      AND g.tipo <> 'SIN_GARANTIA'
               )
             RETURNING r.id
        )
        SELECT array_agg(id) INTO v_reservas_expiradas FROM transicionadas;

        FOREACH v_reserva_expirada IN ARRAY
            coalesce(v_reservas_expiradas, ARRAY[]::uuid[])
        LOOP
            PERFORM auditar_expiracion_retencion_ttl(
                v_reserva_expirada, p_instante);
        END LOOP;
    END IF;
    RETURN v_cantidad;
END;
$$ LANGUAGE plpgsql;

CREATE OR REPLACE FUNCTION validar_retencion_inventario() RETURNS trigger AS $$
DECLARE
    v_estado_reserva varchar(12);
BEGIN
    IF TG_OP = 'UPDATE'
       AND OLD.estado <> 'ACTIVA'
       AND NEW IS DISTINCT FROM OLD THEN
        RAISE EXCEPTION 'una retención terminal es inmutable'
            USING ERRCODE = '55000';
    END IF;
    IF TG_OP = 'UPDATE'
       AND OLD.reserva_id IS NOT NULL
       AND NEW.reserva_id IS DISTINCT FROM OLD.reserva_id THEN
        RAISE EXCEPTION 'no se puede reasignar una retención vinculada'
            USING ERRCODE = '55000';
    END IF;

    -- Una retención nunca cambia de identidad ni de intervalo.
    IF TG_OP = 'UPDATE' AND
       (NEW.id, NEW.habitacion_id, NEW.tipo_habitacion_id, NEW.fecha_entrada,
        NEW.fecha_salida, NEW.creada_en, NEW.expira_en, NEW.token_sesion,
        NEW.cantidad)
       IS DISTINCT FROM
       (OLD.id, OLD.habitacion_id, OLD.tipo_habitacion_id, OLD.fecha_entrada,
        OLD.fecha_salida, OLD.creada_en, OLD.expira_en, OLD.token_sesion,
        OLD.cantidad) THEN
        RAISE EXCEPTION 'la identidad y el rango de una retención son inmutables'
            USING ERRCODE = '55000';
    END IF;

    IF TG_OP = 'UPDATE'
       AND OLD.estado <> NEW.estado
       AND NOT (OLD.estado = 'ACTIVA'
                AND NEW.estado IN ('CONSUMIDA','EXPIRADA','LIBERADA')) THEN
        RAISE EXCEPTION 'transición de retención no permitida: % -> %',
            OLD.estado, NEW.estado USING ERRCODE = '55000';
    END IF;

    PERFORM 1 FROM habitacion WHERE id = NEW.habitacion_id FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'habitación inexistente' USING ERRCODE = '23503';
    END IF;

    IF NEW.estado = 'ACTIVA' THEN
        IF NEW.expira_en <= CURRENT_TIMESTAMP THEN
            RAISE EXCEPTION 'no se puede persistir una retención activa vencida'
                USING ERRCODE = '55000';
        END IF;

        IF EXISTS (
            SELECT 1
              FROM retencion_inventario ri
             WHERE ri.habitacion_id = NEW.habitacion_id
               AND ri.id <> NEW.id
               AND ri.estado = 'ACTIVA'
               AND ri.expira_en > CURRENT_TIMESTAMP
               AND daterange(ri.fecha_entrada, ri.fecha_salida, '[)')
                   && daterange(NEW.fecha_entrada, NEW.fecha_salida, '[)')
        ) THEN
            PERFORM conflicto_ocupacion('otra retención activa ocupa el rango');
        END IF;

        IF EXISTS (
            SELECT 1
              FROM reserva_habitacion rh
              JOIN reserva r ON r.id = rh.reserva_id
             WHERE rh.habitacion_id = NEW.habitacion_id
               AND rh.estado_activo
               AND daterange(rh.fecha_entrada, rh.fecha_salida, '[)')
                   && daterange(NEW.fecha_entrada, NEW.fecha_salida, '[)')
               AND NOT (
                   NEW.reserva_id = rh.reserva_id
                   AND r.estado = 'PENDIENTE'
                   AND EXISTS (SELECT 1 FROM garantia g
                                WHERE g.reserva_id = r.id)
               )
        ) THEN
            PERFORM conflicto_ocupacion('una reserva activa ocupa el rango');
        END IF;
    END IF;

    IF NEW.estado = 'CONSUMIDA' THEN
        SELECT estado INTO v_estado_reserva FROM reserva WHERE id = NEW.reserva_id;
        IF NOT EXISTS (
            SELECT 1 FROM reserva_habitacion rh
             WHERE rh.reserva_id = NEW.reserva_id
               AND rh.habitacion_id = NEW.habitacion_id
               AND rh.tipo_habitacion_id = NEW.tipo_habitacion_id
               AND rh.fecha_entrada = NEW.fecha_entrada
               AND rh.fecha_salida = NEW.fecha_salida
        ) THEN
            RAISE EXCEPTION 'el consumo exige una línea de la misma habitación y rango'
                USING ERRCODE = '23514',
                      CONSTRAINT = 'retencion_consumo_linea_coherente';
        END IF;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_retencion_validar
    BEFORE INSERT OR UPDATE ON retencion_inventario
    FOR EACH ROW EXECUTE FUNCTION validar_retencion_inventario();

CREATE OR REPLACE FUNCTION proteger_linea_con_retenciones() RETURNS trigger AS $$
DECLARE
    v_estado varchar(12);
BEGIN
    IF NEW.habitacion_id IS NULL OR NOT NEW.estado_activo THEN
        RETURN NEW;
    END IF;

    PERFORM 1 FROM habitacion WHERE id = NEW.habitacion_id FOR UPDATE;
    PERFORM expirar_retenciones_habitacion(NEW.habitacion_id, CURRENT_TIMESTAMP);

    SELECT estado INTO v_estado FROM reserva WHERE id = NEW.reserva_id;
    IF EXISTS (
        SELECT 1
          FROM retencion_inventario ri
         WHERE ri.habitacion_id = NEW.habitacion_id
           AND ri.estado = 'ACTIVA'
           AND ri.expira_en > CURRENT_TIMESTAMP
           AND daterange(ri.fecha_entrada, ri.fecha_salida, '[)')
               && daterange(NEW.fecha_entrada, NEW.fecha_salida, '[)')
           AND NOT (
               ri.reserva_id = NEW.reserva_id
               AND v_estado = 'PENDIENTE'
               AND EXISTS (SELECT 1 FROM garantia g
                            WHERE g.reserva_id = NEW.reserva_id)
           )
    ) THEN
        PERFORM conflicto_ocupacion('una retención activa ocupa el rango');
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

-- El prefijo 00 hace que el bloqueo preceda a trg_linea_estado_activo.
CREATE TRIGGER trg_00_linea_proteger_retenciones
    BEFORE INSERT OR UPDATE OF habitacion_id, fecha_entrada, fecha_salida,
                               reserva_id, estado_activo
    ON reserva_habitacion
    FOR EACH ROW EXECUTE FUNCTION proteger_linea_con_retenciones();

CREATE OR REPLACE FUNCTION consumir_sin_garantia_al_crear_linea() RETURNS trigger AS $$
DECLARE
    v_retencion uuid;
BEGIN
    IF NEW.habitacion_id IS NULL THEN
        RETURN NEW;
    END IF;
    SELECT ri.id INTO v_retencion
      FROM retencion_inventario ri
      JOIN garantia g ON g.reserva_id = NEW.reserva_id
     WHERE ri.reserva_id = NEW.reserva_id
       AND ri.habitacion_id = NEW.habitacion_id
       AND ri.fecha_entrada = NEW.fecha_entrada
       AND ri.fecha_salida = NEW.fecha_salida
       AND ri.estado = 'ACTIVA'
       AND ri.expira_en > CURRENT_TIMESTAMP
       AND g.tipo = 'SIN_GARANTIA'
     FOR UPDATE OF ri;
    IF v_retencion IS NOT NULL THEN
        UPDATE retencion_inventario
           SET estado = 'CONSUMIDA', consumida_en = CURRENT_TIMESTAMP
         WHERE id = v_retencion;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_linea_consumir_sin_garantia
    AFTER INSERT ON reserva_habitacion
    FOR EACH ROW EXECUTE FUNCTION consumir_sin_garantia_al_crear_linea();

CREATE OR REPLACE FUNCTION crear_retencion(
    p_id uuid,
    p_habitacion_id uuid,
    p_tipo_habitacion_id uuid,
    p_reserva_id uuid,
    p_fecha_entrada date,
    p_fecha_salida date,
    p_token_sesion varchar
) RETURNS retencion_inventario AS $$
DECLARE
    v_existente retencion_inventario;
    v_ahora timestamptz := CURRENT_TIMESTAMP;
BEGIN
    PERFORM 1 FROM habitacion WHERE id = p_habitacion_id FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'habitación inexistente' USING ERRCODE = '23503';
    END IF;
    PERFORM expirar_retenciones_habitacion(p_habitacion_id, v_ahora);

    SELECT * INTO v_existente
      FROM retencion_inventario
     WHERE token_sesion = p_token_sesion
     FOR UPDATE;
    IF FOUND THEN
        IF (v_existente.id, v_existente.habitacion_id,
            v_existente.tipo_habitacion_id, v_existente.reserva_id,
            v_existente.fecha_entrada, v_existente.fecha_salida)
           IS DISTINCT FROM
           (p_id, p_habitacion_id, p_tipo_habitacion_id, p_reserva_id,
            p_fecha_entrada, p_fecha_salida) THEN
            RAISE EXCEPTION 'token de retención reutilizado con otros datos'
                USING ERRCODE = '23505',
                      CONSTRAINT = 'retencion_token_unico';
        END IF;
        RETURN v_existente;
    END IF;

    INSERT INTO retencion_inventario (
        id, habitacion_id, tipo_habitacion_id, reserva_id, cantidad,
        fecha_entrada, fecha_salida, creada_en, expira_en, token_sesion, estado
    ) VALUES (
        p_id, p_habitacion_id, p_tipo_habitacion_id, p_reserva_id, 1,
        p_fecha_entrada, p_fecha_salida, v_ahora,
        v_ahora + interval '10 minutes', p_token_sesion, 'ACTIVA'
    ) RETURNING * INTO v_existente;
    RETURN v_existente;
END;
$$ LANGUAGE plpgsql;

CREATE OR REPLACE FUNCTION vincular_retencion(
    p_id uuid,
    p_reserva_id uuid
) RETURNS retencion_inventario AS $$
DECLARE
    v_habitacion uuid;
    v_resultado retencion_inventario;
BEGIN
    SELECT habitacion_id INTO v_habitacion FROM retencion_inventario WHERE id = p_id;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'retención inexistente' USING ERRCODE = 'P0002';
    END IF;
    PERFORM 1 FROM habitacion WHERE id = v_habitacion FOR UPDATE;
    PERFORM expirar_retenciones_habitacion(v_habitacion, CURRENT_TIMESTAMP);
    SELECT * INTO v_resultado FROM retencion_inventario WHERE id = p_id FOR UPDATE;

    IF v_resultado.estado <> 'ACTIVA' THEN
        RAISE EXCEPTION 'la retención ya no está activa' USING ERRCODE = '55000';
    END IF;
    IF v_resultado.reserva_id IS NOT NULL
       AND v_resultado.reserva_id <> p_reserva_id THEN
        RAISE EXCEPTION 'la retención pertenece a otra reserva' USING ERRCODE = '55000';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM reserva
                    WHERE id = p_reserva_id AND estado = 'PENDIENTE') THEN
        RAISE EXCEPTION 'solo se puede vincular una reserva pendiente'
            USING ERRCODE = '55000';
    END IF;
    UPDATE retencion_inventario SET reserva_id = p_reserva_id WHERE id = p_id
        RETURNING * INTO v_resultado;
    RETURN v_resultado;
END;
$$ LANGUAGE plpgsql;

CREATE OR REPLACE FUNCTION consumir_retencion(
    p_id uuid,
    p_reserva_id uuid
) RETURNS retencion_inventario AS $$
DECLARE
    v_habitacion uuid;
    v_resultado retencion_inventario;
    v_ahora timestamptz := CURRENT_TIMESTAMP;
BEGIN
    SELECT habitacion_id INTO v_habitacion FROM retencion_inventario WHERE id = p_id;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'retención inexistente' USING ERRCODE = 'P0002';
    END IF;
    PERFORM 1 FROM habitacion WHERE id = v_habitacion FOR UPDATE;
    PERFORM expirar_retenciones_habitacion(v_habitacion, v_ahora);
    SELECT * INTO v_resultado FROM retencion_inventario WHERE id = p_id FOR UPDATE;

    IF v_resultado.estado = 'CONSUMIDA'
       AND v_resultado.reserva_id = p_reserva_id THEN
        RETURN v_resultado;
    END IF;
    IF v_resultado.estado <> 'ACTIVA' OR v_resultado.expira_en <= v_ahora THEN
        RAISE EXCEPTION 'la retención está vencida o no activa'
            USING ERRCODE = '55000';
    END IF;
    IF v_resultado.reserva_id IS NOT NULL
       AND v_resultado.reserva_id <> p_reserva_id THEN
        RAISE EXCEPTION 'la retención pertenece a otra reserva' USING ERRCODE = '55000';
    END IF;
    UPDATE retencion_inventario
       SET reserva_id = p_reserva_id, estado = 'CONSUMIDA', consumida_en = v_ahora
     WHERE id = p_id
     RETURNING * INTO v_resultado;
    RETURN v_resultado;
END;
$$ LANGUAGE plpgsql;

CREATE OR REPLACE FUNCTION liberar_retencion(
    p_id uuid,
    p_reserva_id uuid DEFAULT NULL
) RETURNS retencion_inventario AS $$
DECLARE
    v_habitacion uuid;
    v_resultado retencion_inventario;
BEGIN
    SELECT habitacion_id INTO v_habitacion FROM retencion_inventario WHERE id = p_id;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'retención inexistente' USING ERRCODE = 'P0002';
    END IF;
    PERFORM 1 FROM habitacion WHERE id = v_habitacion FOR UPDATE;
    PERFORM expirar_retenciones_habitacion(v_habitacion, CURRENT_TIMESTAMP);
    SELECT * INTO v_resultado FROM retencion_inventario WHERE id = p_id FOR UPDATE;

    IF v_resultado.estado = 'LIBERADA' THEN
        RETURN v_resultado;
    END IF;
    IF v_resultado.estado <> 'ACTIVA' THEN
        RETURN v_resultado;
    END IF;
    IF v_resultado.reserva_id IS NOT NULL
       AND v_resultado.reserva_id IS DISTINCT FROM p_reserva_id THEN
        RAISE EXCEPTION 'la retención pertenece a otra reserva' USING ERRCODE = '55000';
    END IF;
    UPDATE retencion_inventario
       SET estado = 'LIBERADA', consumida_en = NULL
     WHERE id = p_id RETURNING * INTO v_resultado;
    RETURN v_resultado;
END;
$$ LANGUAGE plpgsql;

CREATE OR REPLACE FUNCTION estado_efectivo_retencion(p_id uuid)
RETURNS varchar AS $$
    SELECT CASE
             WHEN estado = 'ACTIVA' AND expira_en <= CURRENT_TIMESTAMP
               THEN 'EXPIRADA'
             ELSE estado
           END
      FROM retencion_inventario
     WHERE id = p_id
$$ LANGUAGE sql STABLE;

CREATE OR REPLACE FUNCTION expirar_retenciones(p_limite integer DEFAULT 100)
RETURNS integer AS $$
DECLARE
    v_habitacion record;
    v_total integer := 0;
BEGIN
    IF p_limite < 1 THEN
        RETURN 0;
    END IF;
    FOR v_habitacion IN
        SELECT h.id
          FROM habitacion h
         WHERE EXISTS (
             SELECT 1 FROM retencion_inventario ri
              WHERE ri.habitacion_id = h.id
                AND ri.estado = 'ACTIVA'
                AND ri.expira_en <= CURRENT_TIMESTAMP
         )
         ORDER BY h.id
         FOR UPDATE OF h SKIP LOCKED
         LIMIT p_limite
    LOOP
        v_total := v_total
            + expirar_retenciones_habitacion(v_habitacion.id, CURRENT_TIMESTAMP);
    END LOOP;
    RETURN v_total;
END;
$$ LANGUAGE plpgsql;

CREATE OR REPLACE FUNCTION transicionar_reserva_retencion() RETURNS trigger AS $$
DECLARE
    v_habitacion record;
    v_ahora timestamptz := CURRENT_TIMESTAMP;
BEGIN
    IF OLD.estado = 'PENDIENTE'
       AND NEW.estado IN ('CONFIRMADA','CANCELADA','EXPIRADA') THEN
        FOR v_habitacion IN
            SELECT h.id
              FROM habitacion h
             WHERE EXISTS (
                 SELECT 1 FROM reserva_habitacion rh
                  WHERE rh.reserva_id = NEW.id
                    AND rh.habitacion_id = h.id
             )
             ORDER BY h.id
             FOR UPDATE OF h
        LOOP
            PERFORM expirar_retenciones_habitacion(
                v_habitacion.id, v_ahora, NEW.id);
        END LOOP;

        IF NEW.estado = 'CONFIRMADA' AND EXISTS (
            SELECT 1 FROM retencion_inventario
             WHERE reserva_id = NEW.id
               AND estado = 'EXPIRADA'
        ) AND EXISTS (
            SELECT 1 FROM garantia
             WHERE reserva_id = NEW.id
               AND tipo <> 'SIN_GARANTIA'
        ) THEN
            NEW.estado := 'EXPIRADA';
            NEW.modificada_en := v_ahora;
            NEW.modificada_por :=
                '00000000-0000-0000-0000-000000000803'::uuid;
            PERFORM auditar_expiracion_retencion_ttl(NEW.id, v_ahora);
            RETURN NEW;
        END IF;

        IF NEW.estado = 'CONFIRMADA' THEN
            UPDATE retencion_inventario
               SET estado = 'CONSUMIDA', consumida_en = v_ahora
             WHERE reserva_id = NEW.id AND estado = 'ACTIVA';
        ELSE
            UPDATE retencion_inventario
               SET estado = 'LIBERADA', consumida_en = NULL
             WHERE reserva_id = NEW.id AND estado = 'ACTIVA';
        END IF;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_00_reserva_transicionar_retencion
    BEFORE UPDATE OF estado ON reserva
    FOR EACH ROW EXECUTE FUNCTION transicionar_reserva_retencion();

-- ============================================================================
-- V5 — Estancia, folio y movimientos de cobro (C-05)
--
-- Contrato futuro del backend:
-- * operacion_id repetido se resuelve por semántica del payload: si coincide,
--   éxito idempotente; si difiere, HTTP 409. PostgreSQL solo garantiza el
--   rechazo UNIQUE y no sustituye esa comparación de payload.
-- * los permisos del JWT autorizan la operación antes de llegar a estas tablas;
--   las FK de actores prueban identidad, no autorización.
-- * una transacción que afecte varios folios debe bloquearlos en orden UUID
--   estable. En check-in/out, el backend debe mantener también un orden estable
--   entre reserva, habitación y folio para evitar interbloqueos.
-- ============================================================================

-- Claves candidatas necesarias para expresar la propiedad y pertenencia con FK
-- compuestas. No cambian rh_sin_solape ni su daterange semiabierto '[)'.
ALTER TABLE reserva
    ADD CONSTRAINT reserva_id_propiedad_uk UNIQUE (id, propiedad_id);

ALTER TABLE habitacion
    ADD CONSTRAINT habitacion_id_propiedad_uk UNIQUE (id, propiedad_id);

ALTER TABLE reserva_habitacion
    ADD CONSTRAINT rh_id_reserva_habitacion_uk
    UNIQUE (id, reserva_id, habitacion_id);

CREATE TABLE estancia (
    id                                  uuid PRIMARY KEY,
    reserva_id                          uuid NOT NULL UNIQUE,
    reserva_habitacion_id               uuid NOT NULL,
    habitacion_id                       uuid NOT NULL,
    propiedad_id                        uuid NOT NULL,
    llegada_real                        timestamptz NOT NULL,
    salida_real                         timestamptz,

    autorizacion_supervisor             boolean NOT NULL DEFAULT false,
    autorizacion_supervisor_por         uuid REFERENCES usuario(id),
    autorizacion_supervisor_en          timestamptz,
    motivo_autorizacion_supervisor      text,

    autorizacion_habitacion             boolean NOT NULL DEFAULT false,
    autorizacion_habitacion_por         uuid REFERENCES usuario(id),
    autorizacion_habitacion_en          timestamptz,
    motivo_autorizacion_habitacion      text,

    autorizacion_salida_tardia          boolean NOT NULL DEFAULT false,
    autorizacion_salida_tardia_por      uuid REFERENCES usuario(id),
    autorizacion_salida_tardia_en       timestamptz,
    motivo_autorizacion_salida_tardia   text,

    CONSTRAINT estancia_reserva_propiedad_fk
        FOREIGN KEY (reserva_id, propiedad_id)
        REFERENCES reserva (id, propiedad_id),
    CONSTRAINT estancia_habitacion_propiedad_fk
        FOREIGN KEY (habitacion_id, propiedad_id)
        REFERENCES habitacion (id, propiedad_id),
    CONSTRAINT estancia_linea_reserva_fk
        FOREIGN KEY (reserva_habitacion_id, reserva_id, habitacion_id)
        REFERENCES reserva_habitacion (id, reserva_id, habitacion_id),

    CONSTRAINT estancia_fechas CHECK (
        salida_real IS NULL OR salida_real >= llegada_real
    ),
    CONSTRAINT estancia_autorizacion_supervisor_ck CHECK (
        (autorizacion_supervisor
         AND autorizacion_supervisor_por IS NOT NULL
         AND autorizacion_supervisor_en IS NOT NULL
         AND motivo_autorizacion_supervisor IS NOT NULL
         AND btrim(motivo_autorizacion_supervisor) <> '')
        OR
        (NOT autorizacion_supervisor
         AND autorizacion_supervisor_por IS NULL
         AND autorizacion_supervisor_en IS NULL
         AND motivo_autorizacion_supervisor IS NULL)
    ),
    CONSTRAINT estancia_autorizacion_habitacion_ck CHECK (
        (autorizacion_habitacion
         AND autorizacion_habitacion_por IS NOT NULL
         AND autorizacion_habitacion_en IS NOT NULL
         AND motivo_autorizacion_habitacion IS NOT NULL
         AND btrim(motivo_autorizacion_habitacion) <> '')
        OR
        (NOT autorizacion_habitacion
         AND autorizacion_habitacion_por IS NULL
         AND autorizacion_habitacion_en IS NULL
         AND motivo_autorizacion_habitacion IS NULL)
    ),
    CONSTRAINT estancia_autorizacion_salida_tardia_ck CHECK (
        (autorizacion_salida_tardia
         AND autorizacion_salida_tardia_por IS NOT NULL
         AND autorizacion_salida_tardia_en IS NOT NULL
         AND motivo_autorizacion_salida_tardia IS NOT NULL
         AND btrim(motivo_autorizacion_salida_tardia) <> '')
        OR
        (NOT autorizacion_salida_tardia
         AND autorizacion_salida_tardia_por IS NULL
         AND autorizacion_salida_tardia_en IS NULL
         AND motivo_autorizacion_salida_tardia IS NULL)
    )
);

-- La unicidad solo cubre estancias activas; una habitación puede tener
-- estancias históricas finalizadas.
CREATE UNIQUE INDEX estancia_habitacion_activa_uk
    ON estancia (habitacion_id)
    WHERE salida_real IS NULL;

CREATE INDEX estancia_propiedad_llegada_idx
    ON estancia (propiedad_id, llegada_real DESC);

CREATE INDEX estancia_linea_idx
    ON estancia (reserva_habitacion_id);

CREATE INDEX estancia_habitacion_idx
    ON estancia (habitacion_id);

CREATE INDEX estancia_autorizacion_supervisor_por_idx
    ON estancia (autorizacion_supervisor_por)
    WHERE autorizacion_supervisor_por IS NOT NULL;

CREATE INDEX estancia_autorizacion_habitacion_por_idx
    ON estancia (autorizacion_habitacion_por)
    WHERE autorizacion_habitacion_por IS NOT NULL;

CREATE INDEX estancia_autorizacion_salida_tardia_por_idx
    ON estancia (autorizacion_salida_tardia_por)
    WHERE autorizacion_salida_tardia_por IS NOT NULL;

CREATE TABLE folio (
    id           uuid PRIMARY KEY,
    estancia_id  uuid NOT NULL UNIQUE REFERENCES estancia(id),
    estado       varchar(20) NOT NULL DEFAULT 'ABIERTO',
    saldo        numeric(12,2) NOT NULL DEFAULT 0,
    CONSTRAINT folio_estado_ck CHECK (
        estado IN ('ABIERTO', 'CERRADO', 'SALDO_PENDIENTE')
    ),
    CONSTRAINT folio_saldo_no_negativo_ck CHECK (saldo >= 0)
);

CREATE TABLE cargo (
    id            uuid PRIMARY KEY,
    folio_id      uuid NOT NULL REFERENCES folio(id),
    operacion_id  uuid NOT NULL,
    concepto      text NOT NULL,
    monto         numeric(12,2) NOT NULL,
    fecha         timestamptz NOT NULL,
    CONSTRAINT cargo_monto_positivo_ck CHECK (monto > 0),
    CONSTRAINT cargo_concepto_no_vacio_ck CHECK (btrim(concepto) <> ''),
    CONSTRAINT cargo_folio_operacion_uk UNIQUE (folio_id, operacion_id)
);

CREATE TABLE pago (
    id            uuid PRIMARY KEY,
    folio_id      uuid NOT NULL REFERENCES folio(id),
    operacion_id  uuid NOT NULL,
    metodo        varchar(20) NOT NULL,
    monto         numeric(12,2) NOT NULL,
    referencia    text,
    fecha         timestamptz NOT NULL,
    CONSTRAINT pago_metodo_ck CHECK (
        metodo IN ('EFECTIVO', 'TARJETA', 'TRANSFERENCIA', 'DEPOSITO')
    ),
    CONSTRAINT pago_monto_positivo_ck CHECK (monto > 0),
    CONSTRAINT pago_folio_operacion_uk UNIQUE (folio_id, operacion_id)
);

CREATE INDEX cargo_folio_fecha_idx ON cargo (folio_id, fecha, id);
CREATE INDEX pago_folio_fecha_idx ON pago (folio_id, fecha, id);

-- saldo empieza en cero y después solo puede cambiar desde los triggers de
-- movimientos. Los movimientos son inmutables, por lo que el saldo incremental
-- sigue siendo equivalente a sum(cargos)-sum(pagos).
CREATE OR REPLACE FUNCTION proteger_saldo_folio() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'INSERT' AND NEW.saldo <> 0 THEN
        RAISE EXCEPTION USING
            ERRCODE = '23514',
            MESSAGE = 'Un folio debe iniciar con saldo cero';
    END IF;

    IF TG_OP = 'UPDATE'
       AND OLD.saldo IS DISTINCT FROM NEW.saldo
       AND pg_trigger_depth() < 2 THEN
        RAISE EXCEPTION USING
            ERRCODE = '23514',
            MESSAGE = 'El saldo del folio solo cambia mediante cargos y pagos';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_folio_proteger_saldo
    BEFORE INSERT OR UPDATE OF saldo ON folio
    FOR EACH ROW EXECUTE FUNCTION proteger_saldo_folio();

CREATE OR REPLACE FUNCTION registrar_cargo_en_folio() RETURNS trigger AS $$
DECLARE
    v_estado folio.estado%TYPE;
BEGIN
    -- El lock serializa todos los movimientos del mismo folio.
    SELECT estado
      INTO v_estado
      FROM folio
     WHERE id = NEW.folio_id
     FOR UPDATE;

    IF v_estado <> 'ABIERTO' THEN
        RAISE EXCEPTION USING
            ERRCODE = '23514',
            MESSAGE = 'Los cargos solo se registran en folios ABIERTOS';
    END IF;

    UPDATE folio
       SET saldo = saldo + NEW.monto
     WHERE id = NEW.folio_id;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_cargo_actualizar_folio
    BEFORE INSERT ON cargo
    FOR EACH ROW EXECUTE FUNCTION registrar_cargo_en_folio();

CREATE OR REPLACE FUNCTION registrar_pago_en_folio() RETURNS trigger AS $$
DECLARE
    v_estado       folio.estado%TYPE;
    v_saldo        folio.saldo%TYPE;
    v_finalizada   boolean;
BEGIN
    -- El mismo lock convierte la comprobación y la resta en una operación
    -- atómica incluso con pagos concurrentes.
    SELECT f.estado, f.saldo, e.salida_real IS NOT NULL
      INTO v_estado, v_saldo, v_finalizada
      FROM folio f
      JOIN estancia e ON e.id = f.estancia_id
     WHERE f.id = NEW.folio_id
     FOR UPDATE OF f;

    IF v_estado NOT IN ('ABIERTO', 'SALDO_PENDIENTE') THEN
        RAISE EXCEPTION USING
            ERRCODE = '23514',
            MESSAGE = 'El folio no admite pagos en su estado actual';
    END IF;

    IF NEW.monto > v_saldo THEN
        RAISE EXCEPTION USING
            ERRCODE = '23514',
            MESSAGE = 'El pago excede el saldo del folio';
    END IF;

    UPDATE folio
       SET saldo = v_saldo - NEW.monto,
           estado = CASE
               WHEN v_finalizada AND v_saldo - NEW.monto = 0
                   THEN 'CERRADO'
               ELSE estado
           END
     WHERE id = NEW.folio_id;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_pago_actualizar_folio
    BEFORE INSERT ON pago
    FOR EACH ROW EXECUTE FUNCTION registrar_pago_en_folio();

CREATE OR REPLACE FUNCTION movimiento_append_only() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION USING
        ERRCODE = '55000',
        MESSAGE = format('%s es append-only', TG_TABLE_NAME);
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_cargo_inmutable
    BEFORE UPDATE OR DELETE ON cargo
    FOR EACH ROW EXECUTE FUNCTION movimiento_append_only();

CREATE TRIGGER trg_pago_inmutable
    BEFORE UPDATE OR DELETE ON pago
    FOR EACH ROW EXECUTE FUNCTION movimiento_append_only();

-- Al registrar la salida, el estado financiero se deriva bajo el lock de la
-- fila folio. Si el último pago ocurre después, su trigger completa el cierre.
CREATE OR REPLACE FUNCTION sincronizar_folio_con_salida() RETURNS trigger AS $$
BEGIN
    IF NEW.salida_real IS DISTINCT FROM OLD.salida_real THEN
        UPDATE folio
           SET estado = CASE
               WHEN NEW.salida_real IS NULL THEN 'ABIERTO'
               WHEN saldo = 0 THEN 'CERRADO'
               ELSE 'SALDO_PENDIENTE'
           END
         WHERE estancia_id = NEW.id;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_estancia_sincronizar_folio
    AFTER UPDATE OF salida_real ON estancia
    FOR EACH ROW EXECUTE FUNCTION sincronizar_folio_con_salida();

-- La coherencia cruza cuatro agregados que un check-in/out modifica dentro de
-- una transacción. Se valida al COMMIT para permitir cualquier orden interno.
CREATE OR REPLACE FUNCTION validar_coherencia_estancia(
    p_estancia_id uuid
) RETURNS void AS $$
DECLARE
    v_estancia estancia%ROWTYPE;
    v_estado_reserva reserva.estado%TYPE;
    v_estado_habitacion habitacion.estado_limpieza%TYPE;
    v_estado_folio folio.estado%TYPE;
    v_saldo folio.saldo%TYPE;
BEGIN
    SELECT *
      INTO v_estancia
      FROM estancia
     WHERE id = p_estancia_id;

    IF NOT FOUND THEN
        RETURN;
    END IF;

    SELECT estado INTO v_estado_reserva
      FROM reserva WHERE id = v_estancia.reserva_id;
    SELECT estado_limpieza INTO v_estado_habitacion
      FROM habitacion WHERE id = v_estancia.habitacion_id;
    SELECT estado, saldo INTO v_estado_folio, v_saldo
      FROM folio WHERE estancia_id = v_estancia.id;

    IF NOT FOUND THEN
        RAISE EXCEPTION USING
            ERRCODE = '23514',
            MESSAGE = 'Toda estancia debe tener exactamente un folio';
    END IF;

    IF v_estancia.salida_real IS NULL THEN
        IF v_estado_reserva <> 'EN_CASA'
           OR v_estado_habitacion <> 'OCUPADA'
           OR v_estado_folio <> 'ABIERTO' THEN
            RAISE EXCEPTION USING
                ERRCODE = '23514',
                MESSAGE = 'Estado incoherente para una estancia activa';
        END IF;
    ELSE
        IF v_estado_reserva <> 'FINALIZADA'
           OR NOT (
               (v_estado_folio = 'CERRADO' AND v_saldo = 0)
               OR
               (v_estado_folio = 'SALDO_PENDIENTE' AND v_saldo > 0)
           ) THEN
            RAISE EXCEPTION USING
                ERRCODE = '23514',
                MESSAGE = 'Estado incoherente para una estancia finalizada';
        END IF;
    END IF;
END;
$$ LANGUAGE plpgsql;

-- SUCIA es una postcondición del check-out, no un estado que deba conservar
-- para siempre una estancia histórica. Este evento se genera exclusivamente
-- para la transición activa -> finalizada y se comprueba con el estado visible
-- al COMMIT.
CREATE OR REPLACE FUNCTION comprobar_habitacion_sucia_en_checkout()
RETURNS trigger AS $$
DECLARE
    v_estado_habitacion habitacion.estado_limpieza%TYPE;
    v_salida_real estancia.salida_real%TYPE;
BEGIN
    IF OLD.salida_real IS NULL AND NEW.salida_real IS NOT NULL THEN
        SELECT e.salida_real, h.estado_limpieza
          INTO v_salida_real, v_estado_habitacion
          FROM estancia e
          JOIN habitacion h ON h.id = e.habitacion_id
         WHERE e.id = NEW.id;

        -- Si la transición fue revertida dentro de la misma transacción, no
        -- existe un check-out confirmado que deba imponer la postcondición.
        IF FOUND
           AND v_salida_real IS NOT NULL
           AND v_estado_habitacion <> 'SUCIA' THEN
            RAISE EXCEPTION USING
                ERRCODE = '23514',
                MESSAGE = 'La habitación debe quedar SUCIA al finalizar la estancia';
        END IF;
    END IF;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE CONSTRAINT TRIGGER ctr_checkout_habitacion_sucia
    AFTER UPDATE ON estancia
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION comprobar_habitacion_sucia_en_checkout();

CREATE OR REPLACE FUNCTION comprobar_estancia_diferida() RETURNS trigger AS $$
BEGIN
    PERFORM validar_coherencia_estancia(
        CASE WHEN TG_OP = 'DELETE' THEN OLD.id ELSE NEW.id END
    );
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE CONSTRAINT TRIGGER ctr_estancia_coherencia
    AFTER INSERT OR UPDATE OR DELETE ON estancia
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION comprobar_estancia_diferida();

CREATE OR REPLACE FUNCTION comprobar_folio_diferido() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        PERFORM validar_coherencia_estancia(NEW.estancia_id);
    ELSIF TG_OP = 'DELETE' THEN
        PERFORM validar_coherencia_estancia(OLD.estancia_id);
    ELSE
        PERFORM validar_coherencia_estancia(OLD.estancia_id);
        IF NEW.estancia_id IS DISTINCT FROM OLD.estancia_id THEN
            PERFORM validar_coherencia_estancia(NEW.estancia_id);
        END IF;
    END IF;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE CONSTRAINT TRIGGER ctr_folio_coherencia
    AFTER INSERT OR UPDATE OR DELETE ON folio
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION comprobar_folio_diferido();

CREATE OR REPLACE FUNCTION comprobar_reserva_diferida() RETURNS trigger AS $$
DECLARE
    v_id uuid;
BEGIN
    FOR v_id IN
        SELECT id FROM estancia
         WHERE reserva_id = CASE WHEN TG_OP = 'DELETE' THEN OLD.id ELSE NEW.id END
    LOOP
        PERFORM validar_coherencia_estancia(v_id);
    END LOOP;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE CONSTRAINT TRIGGER ctr_reserva_estancia_coherencia
    AFTER INSERT OR UPDATE OR DELETE ON reserva
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION comprobar_reserva_diferida();

CREATE OR REPLACE FUNCTION comprobar_habitacion_diferida() RETURNS trigger AS $$
DECLARE
    v_id uuid;
BEGIN
    FOR v_id IN
        SELECT id FROM estancia
         WHERE habitacion_id = CASE WHEN TG_OP = 'DELETE' THEN OLD.id ELSE NEW.id END
    LOOP
        PERFORM validar_coherencia_estancia(v_id);
    END LOOP;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE CONSTRAINT TRIGGER ctr_habitacion_estancia_coherencia
    AFTER INSERT OR UPDATE OR DELETE ON habitacion
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION comprobar_habitacion_diferida();

-- Un pago no puede confirmar sin su asiento de bitácora correlacionado. Al ser
-- diferible, pago y bitácora se pueden insertar en cualquier orden.
CREATE OR REPLACE FUNCTION exigir_bitacora_pago() RETURNS trigger AS $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
          FROM bitacora b
         WHERE b.entidad = 'pago'
           AND b.entidad_id = NEW.id
           AND b.accion = 'REGISTRAR'
           AND b.campo = 'monto'
           AND (b.valor_anterior IS NULL OR b.valor_anterior = '')
           AND b.valor_nuevo = NEW.monto::numeric(12,2)::text
    ) THEN
        RAISE EXCEPTION USING
            ERRCODE = '23514',
            MESSAGE = 'El pago exige una bitácora correlacionada';
    END IF;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE CONSTRAINT TRIGGER ctr_pago_bitacora
    AFTER INSERT ON pago
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION exigir_bitacora_pago();

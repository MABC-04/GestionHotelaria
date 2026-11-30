-- S5.1: persistencia para Stripe Checkout en modo de prueba, acceso público,
-- pre-registro, notificaciones y no-show. Ninguna función realiza I/O externo.

ALTER TABLE tarifa
    ADD COLUMN cierre_salida_dias integer NOT NULL DEFAULT 0
        CHECK (cierre_salida_dias >= 0);

CREATE TABLE transaccion_pago (
    id                       uuid PRIMARY KEY,
    propiedad_id             uuid NOT NULL REFERENCES propiedad(id),
    reserva_id               uuid NOT NULL,
    proveedor                varchar(20) NOT NULL DEFAULT 'STRIPE',
    modo_proveedor           varchar(10) NOT NULL DEFAULT 'TEST',
    operacion_id             uuid NOT NULL,
    tipo_operacion           varchar(40) NOT NULL,
    identidad_idempotente    varchar(160) NOT NULL,
    payload_hash             char(64) NOT NULL,
    importe                  numeric(12,2) NOT NULL,
    importe_reembolsado      numeric(12,2) NOT NULL DEFAULT 0,
    moneda                   char(3) NOT NULL,
    estado                   varchar(15) NOT NULL DEFAULT 'PENDIENTE',
    referencia_checkout      varchar(255),
    referencia_pago          varchar(255),
    ultima_secuencia_evento  bigint NOT NULL DEFAULT -1,
    creada_en                timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    actualizada_en           timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT transaccion_reserva_propiedad_fk
        FOREIGN KEY (reserva_id, propiedad_id)
        REFERENCES reserva(id, propiedad_id),
    CONSTRAINT transaccion_proveedor_ck
        CHECK (proveedor = 'STRIPE' AND modo_proveedor = 'TEST'),
    CONSTRAINT transaccion_operacion_ck
        CHECK (tipo_operacion IN ('CREAR_CHECKOUT', 'COBRAR')),
    CONSTRAINT transaccion_identidad_ck
        CHECK (btrim(identidad_idempotente) <> ''),
    CONSTRAINT transaccion_payload_hash_ck
        CHECK (payload_hash ~ '^[0-9a-f]{64}$'),
    CONSTRAINT transaccion_importe_ck CHECK (importe > 0),
    CONSTRAINT transaccion_moneda_ck CHECK (moneda ~ '^[A-Z]{3}$'),
    CONSTRAINT transaccion_estado_ck CHECK (estado IN (
        'PENDIENTE','APROBADO','RECHAZADO','CANCELADO','REEMBOLSADO'
    )),
    CONSTRAINT transaccion_reembolso_ck CHECK (
        (estado = 'REEMBOLSADO' AND importe_reembolsado = importe)
        OR (estado <> 'REEMBOLSADO' AND importe_reembolsado = 0)
    ),
    CONSTRAINT transaccion_secuencia_ck CHECK (ultima_secuencia_evento >= -1),
    CONSTRAINT transaccion_operacion_id_uk UNIQUE (operacion_id),
    CONSTRAINT transaccion_idempotencia_uk
        UNIQUE (identidad_idempotente, operacion_id, payload_hash),
    CONSTRAINT transaccion_id_propiedad_uk UNIQUE (id, propiedad_id),
    CONSTRAINT transaccion_checkout_uk UNIQUE (referencia_checkout),
    CONSTRAINT transaccion_pago_uk UNIQUE (referencia_pago)
);

CREATE INDEX transaccion_reserva_estado_idx
    ON transaccion_pago (reserva_id, estado);

CREATE OR REPLACE FUNCTION validar_transaccion_pago() RETURNS trigger AS $$
DECLARE
    v_moneda propiedad.moneda%TYPE;
BEGIN
    IF TG_OP = 'UPDATE' AND
       (NEW.id, NEW.propiedad_id, NEW.reserva_id, NEW.proveedor,
        NEW.modo_proveedor, NEW.operacion_id, NEW.tipo_operacion,
        NEW.identidad_idempotente, NEW.payload_hash, NEW.importe, NEW.moneda,
        NEW.creada_en)
       IS DISTINCT FROM
       (OLD.id, OLD.propiedad_id, OLD.reserva_id, OLD.proveedor,
        OLD.modo_proveedor, OLD.operacion_id, OLD.tipo_operacion,
        OLD.identidad_idempotente, OLD.payload_hash, OLD.importe, OLD.moneda,
        OLD.creada_en) THEN
        RAISE EXCEPTION 'la identidad y los importes del pago son inmutables'
            USING ERRCODE = '55000';
    END IF;

    SELECT moneda INTO v_moneda
      FROM propiedad
     WHERE id = NEW.propiedad_id
     FOR SHARE;
    IF FOUND AND NEW.moneda <> v_moneda THEN
        RAISE EXCEPTION 'la moneda debe coincidir con la propiedad'
            USING ERRCODE = '23514',
                  CONSTRAINT = 'transaccion_moneda_propiedad';
    END IF;

    IF TG_OP = 'UPDATE' AND OLD.estado IS DISTINCT FROM NEW.estado AND NOT (
        OLD.estado = 'PENDIENTE'
        AND NEW.estado IN ('APROBADO','RECHAZADO','CANCELADO')
        OR OLD.estado = 'APROBADO' AND NEW.estado = 'REEMBOLSADO'
    ) THEN
        RAISE EXCEPTION 'transición de pago no permitida: % -> %',
            OLD.estado, NEW.estado
            USING ERRCODE = '55000',
                  CONSTRAINT = 'transaccion_estado_transicion';
    END IF;
    NEW.actualizada_en := CURRENT_TIMESTAMP;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_transaccion_pago_validar
    BEFORE INSERT OR UPDATE ON transaccion_pago
    FOR EACH ROW EXECUTE FUNCTION validar_transaccion_pago();

-- operacion_id es la clave idempotente. Identidad, tipo y hash deben coincidir
-- para devolver el resultado previo.
CREATE OR REPLACE FUNCTION crear_transaccion_pago(
    p_id uuid,
    p_propiedad_id uuid,
    p_reserva_id uuid,
    p_operacion_id uuid,
    p_tipo_operacion varchar,
    p_identidad varchar,
    p_payload_hash char(64),
    p_importe numeric,
    p_moneda char(3)
) RETURNS transaccion_pago AS $$
DECLARE
    v_resultado transaccion_pago;
BEGIN
    INSERT INTO transaccion_pago(
        id, propiedad_id, reserva_id, operacion_id, tipo_operacion,
        identidad_idempotente, payload_hash, importe, moneda
    ) VALUES (
        p_id, p_propiedad_id, p_reserva_id, p_operacion_id, p_tipo_operacion,
        p_identidad, p_payload_hash, p_importe, p_moneda
    )
    ON CONFLICT (operacion_id) DO NOTHING
    RETURNING * INTO v_resultado;

    IF FOUND THEN
        RETURN v_resultado;
    END IF;

    SELECT * INTO v_resultado
      FROM transaccion_pago
     WHERE operacion_id = p_operacion_id
     FOR UPDATE;
    IF v_resultado.identidad_idempotente <> p_identidad
       OR v_resultado.tipo_operacion <> p_tipo_operacion
       OR v_resultado.payload_hash <> p_payload_hash
       OR (v_resultado.propiedad_id, v_resultado.reserva_id,
           v_resultado.importe, v_resultado.moneda)
          IS DISTINCT FROM
          (p_propiedad_id, p_reserva_id, p_importe, p_moneda) THEN
        RAISE EXCEPTION 'identidad idempotente reutilizada con otro payload'
            USING ERRCODE = '23505',
                  CONSTRAINT = 'transaccion_operacion_id_uk';
    END IF;
    RETURN v_resultado;
END;
$$ LANGUAGE plpgsql;

CREATE TABLE evento_proveedor_pago (
    id                    uuid PRIMARY KEY,
    transaccion_pago_id   uuid NOT NULL REFERENCES transaccion_pago(id),
    proveedor             varchar(20) NOT NULL DEFAULT 'STRIPE',
    referencia_evento     varchar(255) NOT NULL,
    secuencia             bigint NOT NULL,
    estado_objetivo       varchar(15) NOT NULL,
    payload_hash          char(64) NOT NULL,
    ocurrido_en           timestamptz NOT NULL,
    recibido_en           timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    estado_procesamiento  varchar(12) NOT NULL DEFAULT 'PENDIENTE',
    aplicado_en           timestamptz,
    detalle               text,
    CONSTRAINT evento_proveedor_ck CHECK (proveedor = 'STRIPE'),
    CONSTRAINT evento_secuencia_ck CHECK (secuencia >= 0),
    CONSTRAINT evento_objetivo_ck CHECK (estado_objetivo IN (
        'APROBADO','RECHAZADO','CANCELADO','REEMBOLSADO'
    )),
    CONSTRAINT evento_payload_hash_ck
        CHECK (payload_hash ~ '^[0-9a-f]{64}$'),
    CONSTRAINT evento_fechas_ck CHECK (recibido_en >= ocurrido_en),
    CONSTRAINT evento_procesamiento_ck CHECK (
        estado_procesamiento IN ('PENDIENTE','APLICADO','IGNORADO','FALLIDO')
    ),
    CONSTRAINT evento_aplicacion_ck CHECK (
        (estado_procesamiento = 'APLICADO' AND aplicado_en IS NOT NULL)
        OR (estado_procesamiento <> 'APLICADO' AND aplicado_en IS NULL)
    ),
    CONSTRAINT evento_proveedor_referencia_uk
        UNIQUE (proveedor, referencia_evento)
);

CREATE INDEX evento_pago_pendiente_idx
    ON evento_proveedor_pago (recibido_en, id)
    WHERE estado_procesamiento IN ('PENDIENTE','FALLIDO');

CREATE OR REPLACE FUNCTION proteger_evento_proveedor_pago() RETURNS trigger AS $$
BEGIN
    IF (NEW.id, NEW.transaccion_pago_id, NEW.proveedor, NEW.referencia_evento,
        NEW.secuencia, NEW.estado_objetivo, NEW.payload_hash, NEW.ocurrido_en,
        NEW.recibido_en)
       IS DISTINCT FROM
       (OLD.id, OLD.transaccion_pago_id, OLD.proveedor, OLD.referencia_evento,
        OLD.secuencia, OLD.estado_objetivo, OLD.payload_hash, OLD.ocurrido_en,
        OLD.recibido_en) THEN
        RAISE EXCEPTION 'la identidad y carga del evento son inmutables'
            USING ERRCODE = '55000';
    END IF;
    IF OLD.estado_procesamiento IN ('APLICADO','IGNORADO')
       AND NEW IS DISTINCT FROM OLD THEN
        RAISE EXCEPTION 'un evento procesado es inmutable'
            USING ERRCODE = '55000';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_evento_proveedor_proteger
    BEFORE UPDATE ON evento_proveedor_pago
    FOR EACH ROW EXECUTE FUNCTION proteger_evento_proveedor_pago();

CREATE OR REPLACE FUNCTION registrar_evento_proveedor_pago(
    p_id uuid,
    p_transaccion_pago_id uuid,
    p_referencia_evento varchar,
    p_secuencia bigint,
    p_estado_objetivo varchar,
    p_payload_hash char(64),
    p_ocurrido_en timestamptz
) RETURNS evento_proveedor_pago AS $$
DECLARE
    v_evento evento_proveedor_pago;
BEGIN
    INSERT INTO evento_proveedor_pago(
        id, transaccion_pago_id, referencia_evento, secuencia,
        estado_objetivo, payload_hash, ocurrido_en
    ) VALUES (
        p_id, p_transaccion_pago_id, p_referencia_evento, p_secuencia,
        p_estado_objetivo, p_payload_hash, p_ocurrido_en
    )
    ON CONFLICT (proveedor, referencia_evento) DO NOTHING
    RETURNING * INTO v_evento;
    IF FOUND THEN
        RETURN v_evento;
    END IF;

    SELECT * INTO v_evento
      FROM evento_proveedor_pago
     WHERE proveedor = 'STRIPE' AND referencia_evento = p_referencia_evento;
    IF (v_evento.transaccion_pago_id, v_evento.secuencia,
        v_evento.estado_objetivo, v_evento.payload_hash)
       IS DISTINCT FROM
       (p_transaccion_pago_id, p_secuencia, p_estado_objetivo, p_payload_hash) THEN
        RAISE EXCEPTION 'referencia de evento reutilizada con otro payload'
            USING ERRCODE = '23505',
                  CONSTRAINT = 'evento_proveedor_referencia_uk';
    END IF;
    RETURN v_evento;
END;
$$ LANGUAGE plpgsql;

CREATE OR REPLACE FUNCTION aplicar_evento_proveedor_pago(p_evento_id uuid)
RETURNS evento_proveedor_pago AS $$
DECLARE
    v_evento evento_proveedor_pago;
    v_pago transaccion_pago;
    v_transicion_valida boolean;
BEGIN
    SELECT * INTO v_evento
      FROM evento_proveedor_pago WHERE id = p_evento_id FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'evento de proveedor inexistente' USING ERRCODE = 'P0002';
    END IF;
    IF v_evento.estado_procesamiento IN ('APLICADO','IGNORADO') THEN
        RETURN v_evento;
    END IF;

    SELECT * INTO v_pago FROM transaccion_pago
     WHERE id = v_evento.transaccion_pago_id FOR UPDATE;

    IF v_evento.secuencia <= v_pago.ultima_secuencia_evento THEN
        UPDATE evento_proveedor_pago
           SET estado_procesamiento = 'IGNORADO',
               detalle = 'evento duplicado o anterior al último efecto'
         WHERE id = p_evento_id RETURNING * INTO v_evento;
        RETURN v_evento;
    END IF;

    v_transicion_valida :=
        (v_pago.estado = 'PENDIENTE'
         AND v_evento.estado_objetivo IN ('APROBADO','RECHAZADO','CANCELADO'))
        OR
        (v_pago.estado = 'APROBADO'
         AND v_evento.estado_objetivo = 'REEMBOLSADO');

    -- Un evento futuro (por ejemplo, reembolso antes de aprobación) permanece
    -- pendiente; se puede reintentar tras aplicar su predecesor.
    IF NOT v_transicion_valida THEN
        RETURN v_evento;
    END IF;

    UPDATE transaccion_pago
       SET estado = v_evento.estado_objetivo,
           importe_reembolsado = CASE
               WHEN v_evento.estado_objetivo = 'REEMBOLSADO' THEN importe
               ELSE 0
           END,
           ultima_secuencia_evento = v_evento.secuencia
     WHERE id = v_pago.id;
    UPDATE evento_proveedor_pago
       SET estado_procesamiento = 'APLICADO',
           aplicado_en = CURRENT_TIMESTAMP,
           detalle = NULL
     WHERE id = p_evento_id RETURNING * INTO v_evento;
    RETURN v_evento;
END;
$$ LANGUAGE plpgsql;

CREATE TABLE operacion_pago (
    id                    uuid PRIMARY KEY,
    propiedad_id          uuid NOT NULL REFERENCES propiedad(id),
    transaccion_pago_id   uuid,
    tipo                  varchar(20) NOT NULL,
    clave_idempotencia    varchar(160) NOT NULL,
    payload_hash          char(64) NOT NULL,
    estado                varchar(12) NOT NULL DEFAULT 'PENDIENTE',
    intentos              integer NOT NULL DEFAULT 0,
    proximo_intento_en    timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ultimo_error          text,
    creada_en             timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    iniciada_en           timestamptz,
    completada_en         timestamptz,
    CONSTRAINT operacion_pago_tipo_ck CHECK (
        tipo IN (
            'CREAR_CHECKOUT','EXPIRAR_CHECKOUT','REEMBOLSAR','RECONCILIAR'
        )
    ),
    CONSTRAINT operacion_pago_transaccion_propiedad_fk
        FOREIGN KEY (transaccion_pago_id, propiedad_id)
        REFERENCES transaccion_pago(id, propiedad_id),
    CONSTRAINT operacion_pago_transaccion_ck CHECK (
        tipo = 'RECONCILIAR' OR transaccion_pago_id IS NOT NULL
    ),
    CONSTRAINT operacion_pago_hash_ck
        CHECK (payload_hash ~ '^[0-9a-f]{64}$'),
    CONSTRAINT operacion_pago_estado_ck CHECK (
        estado IN ('PENDIENTE','EN_PROCESO','COMPLETADA','FALLIDA')
    ),
    CONSTRAINT operacion_pago_intentos_ck CHECK (intentos >= 0),
    CONSTRAINT operacion_pago_fechas_ck CHECK (
        (estado = 'COMPLETADA' AND completada_en IS NOT NULL)
        OR (estado <> 'COMPLETADA' AND completada_en IS NULL)
    ),
    CONSTRAINT operacion_pago_idempotencia_uk
        UNIQUE (propiedad_id, tipo, clave_idempotencia)
);

CREATE INDEX operacion_pago_ejecutable_idx
    ON operacion_pago (proximo_intento_en, id)
    WHERE estado IN ('PENDIENTE','FALLIDA');

CREATE OR REPLACE FUNCTION validar_operacion_pago() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'UPDATE' AND
       (NEW.id, NEW.propiedad_id, NEW.transaccion_pago_id, NEW.tipo,
        NEW.clave_idempotencia, NEW.payload_hash, NEW.creada_en)
       IS DISTINCT FROM
       (OLD.id, OLD.propiedad_id, OLD.transaccion_pago_id, OLD.tipo,
        OLD.clave_idempotencia, OLD.payload_hash, OLD.creada_en) THEN
        RAISE EXCEPTION 'la identidad de la operación de pago es inmutable'
            USING ERRCODE = '55000';
    END IF;
    IF TG_OP = 'UPDATE' AND OLD.estado IS DISTINCT FROM NEW.estado AND NOT (
        OLD.estado = 'PENDIENTE' AND NEW.estado = 'EN_PROCESO'
        OR OLD.estado = 'EN_PROCESO' AND NEW.estado IN ('COMPLETADA','FALLIDA')
        OR OLD.estado = 'FALLIDA' AND NEW.estado = 'PENDIENTE'
    ) THEN
        RAISE EXCEPTION 'transición de operación no permitida: % -> %',
            OLD.estado, NEW.estado USING ERRCODE = '55000';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_operacion_pago_validar
    BEFORE UPDATE ON operacion_pago
    FOR EACH ROW EXECUTE FUNCTION validar_operacion_pago();

CREATE TABLE credencial_publica (
    id                uuid PRIMARY KEY,
    propiedad_id      uuid NOT NULL REFERENCES propiedad(id),
    reserva_id        uuid REFERENCES reserva(id),
    retencion_id      uuid REFERENCES retencion_inventario(id),
    proposito         varchar(24) NOT NULL,
    token_hash        char(64) NOT NULL,
    alcance           text[] NOT NULL,
    creada_en         timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expira_en         timestamptz NOT NULL,
    revocada_en       timestamptz,
    uso_en            timestamptz,
    cantidad_usos     integer NOT NULL DEFAULT 0,
    CONSTRAINT credencial_proposito_ck CHECK (
        proposito IN (
            'SESION_RESERVA','CONSULTA_RESERVA','PAGO_RESERVA','PRE_REGISTRO'
        )
    ),
    CONSTRAINT credencial_vinculo_ck CHECK (
        (proposito = 'SESION_RESERVA'
         AND retencion_id IS NOT NULL AND reserva_id IS NULL)
        OR
        (proposito IN ('CONSULTA_RESERVA','PAGO_RESERVA','PRE_REGISTRO')
         AND reserva_id IS NOT NULL AND retencion_id IS NULL)
    ),
    CONSTRAINT credencial_hash_ck CHECK (token_hash ~ '^[0-9a-f]{64}$'),
    CONSTRAINT credencial_alcance_ck CHECK (
        cardinality(alcance) > 0 AND array_position(alcance, NULL) IS NULL
    ),
    CONSTRAINT credencial_alcance_proposito_ck CHECK (
        (proposito = 'SESION_RESERVA'
         AND alcance <@ ARRAY[
             'RESERVA:CREAR','RETENCION:LEER','RETENCION:LIBERAR'
         ]::text[])
        OR
        (proposito = 'PRE_REGISTRO'
         AND alcance <@ ARRAY[
             'PRE_REGISTRO:LEER','PRE_REGISTRO:ESCRIBIR'
         ]::text[])
        OR
        (proposito = 'PAGO_RESERVA'
         AND alcance <@ ARRAY[
             'PAGO:CREAR','PAGO:LEER'
         ]::text[])
        OR
        (proposito = 'CONSULTA_RESERVA'
         AND alcance <@ ARRAY['RESERVA:LEER']::text[])
    ),
    CONSTRAINT credencial_vigencia_ck CHECK (expira_en > creada_en),
    CONSTRAINT credencial_revocacion_ck CHECK (
        revocada_en IS NULL OR revocada_en >= creada_en
    ),
    CONSTRAINT credencial_uso_ck CHECK (
        (cantidad_usos = 0 AND uso_en IS NULL)
        OR (cantidad_usos > 0 AND uso_en IS NOT NULL)
    ),
    CONSTRAINT credencial_token_hash_uk UNIQUE (token_hash)
);

CREATE INDEX credencial_publica_vigente_idx
    ON credencial_publica (proposito, expira_en)
    WHERE revocada_en IS NULL;
CREATE INDEX credencial_publica_reserva_idx
    ON credencial_publica (reserva_id, proposito)
    WHERE reserva_id IS NOT NULL;
CREATE INDEX credencial_publica_retencion_idx
    ON credencial_publica (retencion_id)
    WHERE retencion_id IS NOT NULL;

CREATE OR REPLACE FUNCTION validar_credencial_publica() RETURNS trigger AS $$
DECLARE
    v_propiedad uuid;
    v_reserva_retencion uuid;
BEGIN
    IF TG_OP = 'UPDATE' AND
       (NEW.id, NEW.propiedad_id, NEW.reserva_id, NEW.retencion_id,
        NEW.proposito, NEW.token_hash, NEW.alcance, NEW.creada_en, NEW.expira_en)
       IS DISTINCT FROM
       (OLD.id, OLD.propiedad_id, OLD.reserva_id, OLD.retencion_id,
        OLD.proposito, OLD.token_hash, OLD.alcance, OLD.creada_en, OLD.expira_en) THEN
        RAISE EXCEPTION 'identidad, vínculo y alcance de credencial son inmutables'
            USING ERRCODE = '55000';
    END IF;
    IF TG_OP = 'UPDATE' THEN
        RETURN NEW;
    END IF;

    IF NEW.proposito = 'SESION_RESERVA' THEN
        SELECT h.propiedad_id, ri.reserva_id
          INTO v_propiedad, v_reserva_retencion
          FROM retencion_inventario ri
          JOIN habitacion h ON h.id = ri.habitacion_id
         WHERE ri.id = NEW.retencion_id
         FOR SHARE OF ri, h;
        IF NOT FOUND OR v_propiedad <> NEW.propiedad_id
           OR v_reserva_retencion IS NOT NULL THEN
            RAISE EXCEPTION 'la sesión exige una retención previa a reserva de la propiedad'
                USING ERRCODE = '23514',
                      CONSTRAINT = 'credencial_sesion_retencion';
        END IF;
    ELSE
        SELECT propiedad_id INTO v_propiedad
          FROM reserva WHERE id = NEW.reserva_id FOR SHARE;
        IF NOT FOUND OR v_propiedad <> NEW.propiedad_id THEN
            RAISE EXCEPTION 'la credencial y la reserva deben pertenecer a la misma propiedad'
                USING ERRCODE = '23514',
                      CONSTRAINT = 'credencial_reserva_propiedad';
        END IF;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_credencial_publica_validar
    BEFORE INSERT OR UPDATE ON credencial_publica
    FOR EACH ROW EXECUTE FUNCTION validar_credencial_publica();

CREATE TABLE pre_registro (
    id                    uuid PRIMARY KEY,
    reserva_id            uuid NOT NULL UNIQUE REFERENCES reserva(id),
    credencial_publica_id uuid NOT NULL UNIQUE REFERENCES credencial_publica(id),
    estado                varchar(12) NOT NULL DEFAULT 'BORRADOR',
    llegada_estimada      time,
    acepta_condiciones    boolean NOT NULL DEFAULT false,
    version_terminos      varchar(40),
    operacion_idempotente varchar(40),
    payload_hash          char(64),
    creada_en             timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completada_en         timestamptz,
    conservar_hasta       timestamptz,
    CONSTRAINT pre_registro_estado_ck
        CHECK (estado IN ('BORRADOR','COMPLETADO')),
    CONSTRAINT pre_registro_completado_ck CHECK (
        (estado = 'COMPLETADO'
         AND completada_en IS NOT NULL
         AND acepta_condiciones
         AND version_terminos IS NOT NULL
         AND btrim(version_terminos) <> ''
         AND operacion_idempotente IS NOT NULL
         AND operacion_idempotente = 'COMPLETAR_PRE_REGISTRO'
         AND payload_hash IS NOT NULL
         AND payload_hash ~ '^[0-9a-f]{64}$')
        OR (estado = 'BORRADOR'
            AND completada_en IS NULL
            AND version_terminos IS NULL
            AND operacion_idempotente IS NULL
            AND payload_hash IS NULL)
    ),
    CONSTRAINT pre_registro_conservacion_ck CHECK (
        conservar_hasta IS NULL OR conservar_hasta > creada_en
    ),
    CONSTRAINT pre_registro_idempotencia_uk
        UNIQUE (credencial_publica_id, operacion_idempotente)
);

CREATE OR REPLACE FUNCTION validar_pre_registro() RETURNS trigger AS $$
DECLARE
    v_estado reserva.estado%TYPE;
    v_propiedad uuid;
    v_credencial credencial_publica;
BEGIN
    IF TG_OP = 'UPDATE' AND
       (NEW.id, NEW.reserva_id, NEW.credencial_publica_id, NEW.creada_en)
       IS DISTINCT FROM
       (OLD.id, OLD.reserva_id, OLD.credencial_publica_id, OLD.creada_en) THEN
        RAISE EXCEPTION 'la identidad del pre-registro es inmutable'
            USING ERRCODE = '55000';
    END IF;
    IF TG_OP = 'UPDATE' AND OLD.estado = 'COMPLETADO'
       AND NEW IS DISTINCT FROM OLD THEN
        RAISE EXCEPTION 'un pre-registro completado es inmutable'
            USING ERRCODE = '55000';
    END IF;

    SELECT estado, propiedad_id INTO v_estado, v_propiedad
      FROM reserva WHERE id = NEW.reserva_id FOR SHARE;
    SELECT * INTO v_credencial FROM credencial_publica
      WHERE id = NEW.credencial_publica_id FOR UPDATE;
    IF v_estado <> 'CONFIRMADA' THEN
        RAISE EXCEPTION 'el pre-registro exige una reserva confirmada'
            USING ERRCODE = '23514',
                  CONSTRAINT = 'pre_registro_reserva_confirmada';
    END IF;
    IF EXISTS (SELECT 1 FROM estancia WHERE reserva_id = NEW.reserva_id) THEN
        RAISE EXCEPTION 'el pre-registro debe completarse antes del check-in'
            USING ERRCODE = '23514',
                  CONSTRAINT = 'pre_registro_antes_checkin';
    END IF;
    IF v_credencial.proposito <> 'PRE_REGISTRO'
       OR v_credencial.reserva_id <> NEW.reserva_id
       OR v_credencial.propiedad_id <> v_propiedad
       OR v_credencial.revocada_en IS NOT NULL
       OR v_credencial.expira_en <= CURRENT_TIMESTAMP THEN
        RAISE EXCEPTION 'credencial de pre-registro inválida'
            USING ERRCODE = '23514',
                  CONSTRAINT = 'pre_registro_credencial_valida';
    END IF;
    IF NEW.estado = 'COMPLETADO'
       AND (TG_OP = 'INSERT' OR OLD.estado = 'BORRADOR') THEN
        UPDATE credencial_publica
           SET cantidad_usos = cantidad_usos + 1,
               uso_en = CURRENT_TIMESTAMP
         WHERE id = NEW.credencial_publica_id;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_pre_registro_validar
    BEFORE INSERT OR UPDATE ON pre_registro
    FOR EACH ROW EXECUTE FUNCTION validar_pre_registro();

CREATE OR REPLACE FUNCTION completar_pre_registro(
    p_id uuid,
    p_payload_hash char(64),
    p_version_terminos varchar,
    p_llegada_estimada time,
    p_conservar_hasta timestamptz DEFAULT NULL
) RETURNS pre_registro AS $$
DECLARE
    v_resultado pre_registro;
BEGIN
    SELECT * INTO v_resultado FROM pre_registro WHERE id = p_id FOR UPDATE;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'pre-registro inexistente' USING ERRCODE = 'P0002';
    END IF;
    IF v_resultado.estado = 'COMPLETADO' THEN
        IF v_resultado.payload_hash = p_payload_hash THEN
            RETURN v_resultado;
        END IF;
        RAISE EXCEPTION 'operación de pre-registro reutilizada con otro payload'
            USING ERRCODE = '23505',
                  CONSTRAINT = 'pre_registro_idempotencia_uk';
    END IF;
    UPDATE pre_registro
       SET estado = 'COMPLETADO',
           llegada_estimada = p_llegada_estimada,
           acepta_condiciones = true,
           version_terminos = p_version_terminos,
           operacion_idempotente = 'COMPLETAR_PRE_REGISTRO',
           payload_hash = p_payload_hash,
           completada_en = CURRENT_TIMESTAMP,
           conservar_hasta = p_conservar_hasta
     WHERE id = p_id
     RETURNING * INTO v_resultado;
    RETURN v_resultado;
END;
$$ LANGUAGE plpgsql;

CREATE TABLE notificacion_smtp_outbox (
    id                    uuid PRIMARY KEY,
    reserva_id            uuid NOT NULL REFERENCES reserva(id),
    tipo                  varchar(20) NOT NULL,
    plantilla             varchar(80) NOT NULL,
    clave_deduplicacion   varchar(180) NOT NULL,
    programada_en         timestamptz NOT NULL,
    estado                varchar(12) NOT NULL DEFAULT 'PENDIENTE',
    intentos              integer NOT NULL DEFAULT 0,
    proximo_intento_en    timestamptz NOT NULL,
    enviada_en            timestamptz,
    ultimo_error          text,
    creada_en             timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT notificacion_tipo_ck CHECK (
        tipo IN (
            'CONFIRMACION','ENLACE_PRE_REGISTRO','INSTRUCCIONES',
            'RECORDATORIO_72H','RECORDATORIO_24H'
        )
    ),
    CONSTRAINT notificacion_estado_ck CHECK (
        estado IN ('PENDIENTE','EN_PROCESO','ENVIADA','FALLIDA','CANCELADA')
    ),
    CONSTRAINT notificacion_plantilla_ck CHECK (btrim(plantilla) <> ''),
    CONSTRAINT notificacion_intentos_ck CHECK (intentos >= 0),
    CONSTRAINT notificacion_envio_ck CHECK (
        (estado = 'ENVIADA' AND enviada_en IS NOT NULL)
        OR (estado <> 'ENVIADA' AND enviada_en IS NULL)
    ),
    CONSTRAINT notificacion_reserva_tipo_uk UNIQUE (reserva_id, tipo),
    CONSTRAINT notificacion_deduplicacion_uk UNIQUE (clave_deduplicacion)
);

CREATE INDEX notificacion_smtp_ejecutable_idx
    ON notificacion_smtp_outbox (proximo_intento_en, id)
    WHERE estado IN ('PENDIENTE','FALLIDA');

CREATE TABLE registro_no_show (
    id                         uuid PRIMARY KEY,
    reserva_id                 uuid NOT NULL UNIQUE REFERENCES reserva(id),
    operacion_id               uuid NOT NULL UNIQUE,
    payload_hash               char(64) NOT NULL,
    modalidad                  varchar(10) NOT NULL,
    fecha_operativa_no_show    date NOT NULL,
    fecha_operativa_registro   date NOT NULL,
    registrado_por            uuid NOT NULL REFERENCES usuario(id),
    cargo_segun_politica       numeric(12,2) NOT NULL,
    cargo_neto                 numeric(12,2) NOT NULL DEFAULT 0,
    registrado_en             timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT no_show_modalidad_ck
        CHECK (modalidad IN ('MANUAL','AUTOMATICO')),
    CONSTRAINT no_show_payload_hash_ck
        CHECK (payload_hash ~ '^[0-9a-f]{64}$'),
    CONSTRAINT no_show_fechas_ck
        CHECK (fecha_operativa_no_show <= fecha_operativa_registro),
    CONSTRAINT no_show_actor_ck CHECK (
        (modalidad = 'AUTOMATICO'
         AND registrado_por = '00000000-0000-0000-0000-000000000803'::uuid)
        OR
        (modalidad = 'MANUAL'
         AND registrado_por <> '00000000-0000-0000-0000-000000000803'::uuid)
    ),
    CONSTRAINT no_show_cargo_ck CHECK (
        cargo_segun_politica >= 0
        AND cargo_neto >= 0
        AND cargo_neto <= cargo_segun_politica
    )
);

CREATE OR REPLACE FUNCTION validar_y_aplicar_no_show() RETURNS trigger AS $$
DECLARE
    v_reserva reserva;
    v_propiedad propiedad;
    v_disponible numeric(12,2);
    v_cargo_noches integer;
    v_cargo_porcentaje numeric(5,2);
    v_primera_noche numeric(12,2);
BEGIN
    IF TG_OP <> 'INSERT' THEN
        RAISE EXCEPTION 'el registro de no-show es inmutable'
            USING ERRCODE = '55000';
    END IF;
    SELECT * INTO v_reserva FROM reserva WHERE id = NEW.reserva_id FOR UPDATE;
    SELECT * INTO v_propiedad
      FROM propiedad WHERE id = v_reserva.propiedad_id FOR SHARE;

    IF v_reserva.estado <> 'CONFIRMADA'
       OR EXISTS (SELECT 1 FROM estancia WHERE reserva_id = NEW.reserva_id) THEN
        RAISE EXCEPTION 'el no-show exige una reserva confirmada sin estancia'
            USING ERRCODE = '23514',
                  CONSTRAINT = 'no_show_reserva_elegible';
    END IF;
    IF NEW.fecha_operativa_no_show <> v_reserva.fecha_entrada
       OR NEW.fecha_operativa_registro <> v_propiedad.fecha_operativa
       OR NEW.fecha_operativa_no_show > v_propiedad.fecha_operativa THEN
        RAISE EXCEPTION 'fechas operativas de no-show incoherentes'
            USING ERRCODE = '23514',
                  CONSTRAINT = 'no_show_fecha_operativa';
    END IF;
    IF NEW.registrado_en <
       ((v_reserva.fecha_entrada
         + coalesce(v_reserva.hora_limite_llegada,
                    v_propiedad.hora_limite_llegada))
        AT TIME ZONE v_propiedad.zona_horaria) THEN
        RAISE EXCEPTION 'el no-show todavía no alcanzó la hora límite local'
            USING ERRCODE = '23514',
                  CONSTRAINT = 'no_show_hora_limite';
    END IF;

    SELECT coalesce(sum(importe - importe_reembolsado), 0)
      INTO v_disponible
      FROM transaccion_pago
     WHERE reserva_id = NEW.reserva_id
       AND estado IN ('APROBADO','REEMBOLSADO');

    SELECT cargo_noches, cargo_porcentaje
      INTO v_cargo_noches, v_cargo_porcentaje
      FROM politica_cancelacion
     WHERE id = v_reserva.politica_cancelacion_id;
    IF v_cargo_noches > 0 THEN
        SELECT pn.monto
          INTO v_primera_noche
          FROM reserva_habitacion rh
          JOIN precio_noche pn
            ON pn.tarifa_id = rh.tarifa_id
           AND pn.fecha = v_reserva.fecha_entrada
         WHERE rh.reserva_id = NEW.reserva_id
           AND v_reserva.fecha_entrada >= rh.fecha_entrada
           AND v_reserva.fecha_entrada < rh.fecha_salida
         ORDER BY rh.id
         LIMIT 1;
    END IF;
    NEW.cargo_segun_politica := CASE
        WHEN v_cargo_noches > 0 AND v_primera_noche IS NOT NULL
            THEN round(v_primera_noche * v_cargo_noches, 2)
        ELSE round(v_reserva.total * v_cargo_porcentaje / 100, 2)
    END;
    NEW.cargo_neto := greatest(NEW.cargo_segun_politica - v_disponible, 0);

    UPDATE reserva
       SET estado = 'NO_SHOW',
           fecha_no_show = NEW.registrado_en,
           cargo_no_show = NEW.cargo_neto,
           modificada_en = NEW.registrado_en,
           modificada_por = NEW.registrado_por
     WHERE id = NEW.reserva_id;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_no_show_validar_aplicar
    BEFORE INSERT OR UPDATE OR DELETE ON registro_no_show
    FOR EACH ROW EXECUTE FUNCTION validar_y_aplicar_no_show();

-- Los reembolsos reducen el pago neto aplicado y recalculan únicamente el saldo
-- pendiente; nunca generan un cargo automático.
CREATE OR REPLACE FUNCTION ajustar_cargo_no_show_tras_pago() RETURNS trigger AS $$
DECLARE
    v_disponible numeric(12,2);
BEGIN
    IF OLD.estado IS DISTINCT FROM NEW.estado
       OR OLD.importe_reembolsado IS DISTINCT FROM NEW.importe_reembolsado THEN
        SELECT coalesce(sum(importe - importe_reembolsado), 0)
          INTO v_disponible
          FROM transaccion_pago
         WHERE reserva_id = NEW.reserva_id
           AND estado IN ('APROBADO','REEMBOLSADO');
        UPDATE registro_no_show
           SET cargo_neto = greatest(cargo_segun_politica - v_disponible, 0)
         WHERE reserva_id = NEW.reserva_id
           AND cargo_neto IS DISTINCT FROM
               greatest(cargo_segun_politica - v_disponible, 0);
        UPDATE reserva r
           SET cargo_no_show = ns.cargo_neto
          FROM registro_no_show ns
         WHERE ns.reserva_id = NEW.reserva_id
           AND r.id = ns.reserva_id
           AND r.cargo_no_show IS DISTINCT FROM ns.cargo_neto;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

-- Este trigger se ejecuta después del validador de transición. La actualización
-- interna del registro no-show se distingue por profundidad de trigger.
CREATE OR REPLACE FUNCTION proteger_actualizacion_no_show() RETURNS trigger AS $$
BEGIN
    IF TG_OP <> 'INSERT' AND pg_trigger_depth() < 2 THEN
        RAISE EXCEPTION 'el registro de no-show es inmutable'
            USING ERRCODE = '55000';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER trg_no_show_validar_aplicar ON registro_no_show;
CREATE TRIGGER trg_00_no_show_proteger
    BEFORE UPDATE OR DELETE ON registro_no_show
    FOR EACH ROW EXECUTE FUNCTION proteger_actualizacion_no_show();
CREATE TRIGGER trg_no_show_validar_aplicar
    BEFORE INSERT ON registro_no_show
    FOR EACH ROW EXECUTE FUNCTION validar_y_aplicar_no_show();

CREATE OR REPLACE FUNCTION registrar_no_show(
    p_id uuid,
    p_reserva_id uuid,
    p_operacion_id uuid,
    p_payload_hash char(64),
    p_modalidad varchar,
    p_registrado_por uuid
) RETURNS registro_no_show AS $$
DECLARE
    v_resultado registro_no_show;
BEGIN
    PERFORM pg_advisory_xact_lock(hashtextextended(p_operacion_id::text, 0));
    SELECT * INTO v_resultado
      FROM registro_no_show
     WHERE operacion_id = p_operacion_id
     FOR UPDATE;
    IF FOUND THEN
        IF (v_resultado.reserva_id, v_resultado.payload_hash,
            v_resultado.modalidad, v_resultado.registrado_por)
           IS DISTINCT FROM
           (p_reserva_id, p_payload_hash, p_modalidad, p_registrado_por) THEN
            RAISE EXCEPTION 'operación no-show reutilizada con otro payload'
                USING ERRCODE = '23505',
                      CONSTRAINT = 'registro_no_show_operacion_id_key';
        END IF;
        RETURN v_resultado;
    END IF;

    INSERT INTO registro_no_show(
        id, reserva_id, operacion_id, payload_hash, modalidad,
        fecha_operativa_no_show, fecha_operativa_registro,
        registrado_por, cargo_segun_politica, cargo_neto
    )
    SELECT p_id, r.id, p_operacion_id, p_payload_hash, p_modalidad,
           r.fecha_entrada, p.fecha_operativa, p_registrado_por, 0, 0
      FROM reserva r
      JOIN propiedad p ON p.id = r.propiedad_id
     WHERE r.id = p_reserva_id
    RETURNING * INTO v_resultado;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'reserva inexistente para no-show' USING ERRCODE = 'P0002';
    END IF;
    RETURN v_resultado;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_transaccion_ajustar_no_show
    AFTER UPDATE OF estado, importe_reembolsado ON transaccion_pago
    FOR EACH ROW EXECUTE FUNCTION ajustar_cargo_no_show_tras_pago();

CREATE OR REPLACE FUNCTION comprobar_integridad_no_show() RETURNS trigger AS $$
DECLARE
    v_reserva_id uuid;
BEGIN
    IF TG_TABLE_NAME = 'reserva' THEN
        IF TG_OP = 'DELETE' THEN
            v_reserva_id := OLD.id;
        ELSE
            v_reserva_id := NEW.id;
        END IF;
    ELSE
        IF TG_OP = 'DELETE' THEN
            v_reserva_id := OLD.reserva_id;
        ELSE
            v_reserva_id := NEW.reserva_id;
        END IF;
    END IF;
    IF EXISTS (
        SELECT 1 FROM reserva r
         WHERE r.id = v_reserva_id AND r.estado = 'NO_SHOW'
    ) <> EXISTS (
        SELECT 1 FROM registro_no_show ns WHERE ns.reserva_id = v_reserva_id
    ) THEN
        RAISE EXCEPTION 'reserva NO_SHOW y registro no-show deben existir juntos'
            USING ERRCODE = '23514',
                  CONSTRAINT = 'reserva_registro_no_show';
    END IF;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE CONSTRAINT TRIGGER ctr_reserva_no_show
    AFTER INSERT OR UPDATE OR DELETE ON reserva
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION comprobar_integridad_no_show();

CREATE CONSTRAINT TRIGGER ctr_registro_no_show
    AFTER INSERT OR UPDATE OR DELETE ON registro_no_show
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION comprobar_integridad_no_show();

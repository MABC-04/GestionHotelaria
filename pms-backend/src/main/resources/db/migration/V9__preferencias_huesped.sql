-- HU-09: preferencias libres del huésped.
-- RN-15: una solicitud de supresión exige eliminar notas y preferencias.

ALTER TABLE huesped
    ADD COLUMN preferencias text;

ALTER TABLE huesped
    DROP CONSTRAINT huesped_supresion,
    ADD CONSTRAINT huesped_supresion CHECK (
        NOT solicitud_supresion
        OR (
            datos_anonimizados
            AND notas IS NULL
            AND preferencias IS NULL
        )
    );

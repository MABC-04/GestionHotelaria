-- S5.4.1: el consentimiento de comunicaciones es opcional y distinto del
-- consentimiento de tratamiento de datos ya almacenado en huesped.
-- No modifica V1–V10 ni datos existentes: el valor por defecto es "no acepta".

ALTER TABLE huesped
    ADD COLUMN acepta_comunicaciones boolean NOT NULL DEFAULT false;

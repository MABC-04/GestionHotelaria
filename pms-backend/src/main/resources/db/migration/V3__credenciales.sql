-- ============================================================================
-- V3 — Credenciales para la autenticación JWT de la Fase B
--
-- V1/V2 ya están aplicadas y Flyway valida sus checksums: este cambio entra
-- como migración nueva. Los hashes son bcrypt de "gerente123" y
-- "recepcion123", generados con BCryptPasswordEncoder(10).
-- ============================================================================

ALTER TABLE usuario ADD COLUMN clave_hash varchar(100);

UPDATE usuario
   SET clave_hash = '$2a$10$00QcTzyni3tQtuOhSKC8rOUIDxL1Ez0bdX.tZ9lYtnHb/6n/JTtq.'
 WHERE nombre_usuario = 'gerente';

UPDATE usuario
   SET clave_hash = '$2a$10$kwgKsSfX3K3JkbQ3SCjq2epkHh7M6Cgv0tdm2NcUOY7brGtyZa0eS'
 WHERE nombre_usuario = 'recepcion';

ALTER TABLE usuario ALTER COLUMN clave_hash SET NOT NULL;

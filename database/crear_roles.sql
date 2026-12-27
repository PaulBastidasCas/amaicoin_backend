-- ============================================================================
--  AMAICOIN · Usuarios con los que se conecta el backend
-- ============================================================================
--  Se ejecuta una vez, antes de Flyway, con el propietario de la base (en Supabase, postgres):
--     psql "<conexión directa>" -v clave_app='...' -v clave_admin='...' -f crear_roles.sql
--  Usa dos contraseñas largas y distintas: van al gestor de secretos del servidor, nunca a Git.
--  Repetirlo solo cambia las contraseñas.
-- ============================================================================
SELECT format('CREATE ROLE %I NOLOGIN', r) FROM unnest(ARRAY['amaicoin_app', 'amaicoin_admin']) r
 WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = r) \gexec
SELECT format('CREATE ROLE %I LOGIN IN ROLE %I', u, g)
  FROM (VALUES ('amaicoin_backend', 'amaicoin_app'), ('amaicoin_backend_admin', 'amaicoin_admin')) x(u, g)
 WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = u) \gexec
ALTER ROLE amaicoin_backend       PASSWORD :'clave_app';
ALTER ROLE amaicoin_backend_admin PASSWORD :'clave_admin';

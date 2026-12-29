-- ============================================================================
--  AMAICOIN · Usuario para sacar copias de la base
-- ============================================================================
--  Se ejecuta una vez con el propietario (en Supabase, postgres):
--     psql "<conexión directa>" -v clave_respaldo='...' -f crear_rol_respaldo.sql
--  Lee todo, también lo que RLS oculta, y no escribe nada: así el servidor no necesita la clave del propietario.
--  Repetirlo solo cambia la contraseña.
-- ============================================================================
SELECT 'CREATE ROLE amaicoin_respaldo LOGIN BYPASSRLS IN ROLE pg_read_all_data'
 WHERE NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'amaicoin_respaldo') \gexec
ALTER ROLE amaicoin_respaldo PASSWORD :'clave_respaldo';
ALTER ROLE amaicoin_respaldo SET default_transaction_read_only = on;
ALTER ROLE amaicoin_respaldo SET statement_timeout = 0;      -- copiar una tabla grande tarda más que una consulta

-- Lo mismo que database/crear_roles.sql, con claves que solo sirven dentro del contenedor de pruebas.
CREATE ROLE amaicoin_app NOLOGIN;
CREATE ROLE amaicoin_admin NOLOGIN;
CREATE ROLE amaicoin_backend LOGIN PASSWORD 'comun_prueba' IN ROLE amaicoin_app;
CREATE ROLE amaicoin_backend_admin LOGIN PASSWORD 'admin_prueba' IN ROLE amaicoin_admin;

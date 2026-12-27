-- ============================================================================
--  AMAICOIN · V2: PRIMER ADMINISTRADOR (RF-AUT-02.9)
-- ============================================================================
--  La ejecuta Flyway con el propietario, después de V1. El correo y el nombre llegan como
--  marcadores (admin_email y admin_name), nunca escritos en el repositorio. No crea una contraseña:
--  un administrador entra solo con Google. El correo debe ser de Gmail o de Google Workspace, porque
--  solo de esos responde Google, y la cuenta debe tener activada la verificación en dos pasos.
--  Si ya existe un administrador, no hace nada.
-- ============================================================================
INSERT INTO users (role, email, full_name)
SELECT 'ADMIN', lower(trim('${admin_email}')), trim('${admin_name}')
 WHERE NOT EXISTS (SELECT 1 FROM users WHERE role = 'ADMIN');

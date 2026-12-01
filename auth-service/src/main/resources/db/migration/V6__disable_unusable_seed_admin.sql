-- La semilla de V5 guardaba un hash bcrypt que no corresponde a la contraseña documentada,
-- así que nadie podía iniciar sesión con ella. El super admin se crea ahora al arrancar
-- auth-service con ADMIN_EMAIL / ADMIN_PASSWORD (ver AdminBootstrap).
-- Solo se desactiva la fila si sigue intacta (mismo hash y nunca ha iniciado sesión).
UPDATE public.admin_users
SET active = FALSE,
    updated_at = NOW()
WHERE email = 'admin@platform.com'
  AND password = '$2a$12$LQv3c1yqBWVHxkd0LHAkCOYz6TtxMQyCkJ1GZMkp5H3G9mMCdAcHm'
  AND last_login_at IS NULL;

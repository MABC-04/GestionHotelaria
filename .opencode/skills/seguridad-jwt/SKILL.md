---
name: Seguridad JWT
description: Revisa autenticación JWT, autorización por permisos y manejo seguro de secretos
---

## Controles

- HS256 requiere una clave suficiente, recibida por configuración externa.
- Nunca escribas secretos, tokens, claves planas o credenciales reales.
- Contraseñas persistidas usan bcrypt; no registres contraseña ni token.
- Distingue autenticación (401) de autorización (403).
- Valida firma, expiración, sujeto e identidad antes de confiar en claims.
- Aplica permisos en backend aunque la UI oculte acciones.

## Revisión

1. Traza login → emisión → almacenamiento → interceptor → filtro → contexto.
2. Comprueba expiración, sesión inválida y logout.
3. Verifica endpoints públicos y protegidos en `SecurityConfig`.
4. Prueba usuario sin permiso, token ausente, alterado y vencido.
5. Evita información sensible en errores y logs.

V3 es inmutable. Si cambian credenciales o estructura, diseña una migración
nueva mediante el perfil de base de datos. No implementes Fase C salvo un
bloque identificado y aprobado explícitamente por Build.

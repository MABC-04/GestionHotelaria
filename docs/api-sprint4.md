# API de Sprint 4

Contrato consolidado de HU-09, HU-26, HU-27 y HU-30. Todas las rutas requieren
JWT salvo `POST /api/auth/login`; la autorización efectiva se construye con los
permisos recargados desde PostgreSQL en cada petición.

## Sesión

| Método y ruta | Permiso | Contrato |
|---|---|---|
| `POST /api/auth/login` | público | autentica y emite JWT de identidad |
| `GET /api/auth/sesion` | sesión autenticada | devuelve identidad y permisos vigentes recargados |

El JWT no es autoridad de permisos. Revocar un permiso o desactivar el usuario
afecta inmediatamente a tokens emitidos con anterioridad.

## HU-09 — perfil de huésped

| Método y ruta | Permiso | Contrato |
|---|---|---|
| `GET /api/reservas/{id}/perfil` | `ESTANCIA_LEER` | perfil e historial derivado de estancias reales finalizadas; excluye la reserva consultada |
| `PUT /api/reservas/{id}/perfil` | `RESERVA_MODIFICAR` | actualiza notas y preferencias; audita sin exponer contenido sensible |

La persistencia de preferencias se incorpora en
`V9__preferencias_huesped.sql`. El tratamiento de datos conserva RN-15.

## HU-26 — roles y usuarios

Todas estas rutas exigen `USUARIO_ADMINISTRAR`.

| Método y ruta | Contrato |
|---|---|
| `GET /api/roles` | lista roles y sus permisos |
| `GET /api/usuarios` | lista usuarios con datos operativos redactados cuando corresponde |
| `GET /api/permisos` | catálogo de 19 permisos |
| `PUT /api/roles/{id}/permisos` | sustituye permisos del rol con anti-escalación y auditoría |
| `POST /api/usuarios` | crea usuario; la clave se almacena con BCrypt |
| `PATCH /api/usuarios/{id}` | actualiza datos admitidos |
| `PUT /api/usuarios/{id}/rol` | reasigna rol |
| `PATCH /api/usuarios/{id}/estado` | activa o desactiva usuario |

Las escrituras protegen las identidades `SISTEMA` y evitan retirar por carrera
al último administrador efectivo. La bitácora no conserva claves ni PII sin
redactar.

## HU-27 — bitácora

`GET /api/bitacora` exige `REPORTE_VER`.

| Parámetro | Tipo / default | Uso |
|---|---|---|
| `entidad` | texto opcional | filtra tipo de entidad |
| `entidadId` | UUID opcional | filtra entidad concreta |
| `desde`, `hasta` | fecha ISO opcional | limita el rango |
| `actor` | texto opcional | filtra actor |
| `accion` | texto opcional | filtra acción |
| `pagina` | entero, `0` | página solicitada |
| `tamano` | entero, `100` | tamaño de página |

La respuesta incluye contenido y metadatos de paginación. El orden es estable;
los valores sensibles se redactan y la persistencia permanece append-only.

## HU-30 — indicadores

`GET /api/reportes/indicadores?desde=YYYY-MM-DD&hasta=YYYY-MM-DD` exige
`REPORTE_VER`. El rango es semiabierto `[desde, hasta)`.

Los indicadores:

- usan habitaciones-noche como denominador;
- separan operación real y proyección;
- calculan alojamiento con descuento aplicado;
- excluyen impuestos y cargos de ADR/RevPAR;
- atribuyen cancelaciones por su fecha;
- exponen canales y tendencias;
- evitan divisiones inseguras cuando no hay ventas.

La disponibilidad histórica de habitaciones fuera de servicio no se almacena:
el cálculo aplica el estado actual y la UI declara esta limitación.

## Errores y autorización

- `400`: validación o rango inválido.
- `401`: identidad ausente o rechazada durante la recarga.
- `403`: identidad vigente sin el permiso requerido.
- `404`: recurso inexistente.
- `409`: conflicto de dominio, incluida la protección del último administrador.

En S4.3, una petición hecha con un token anterior a la revocación observó 401;
la denegación inmediata es el criterio funcional, y la diferencia respecto de
403 se acepta como semántica menor.

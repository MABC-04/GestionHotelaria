# Contratos REST de Sprint 5

Estado: contrato implementado por S5.1–S5.4.1 y cubierto por gates focalizados.
La integración real Stripe TEST/webhook, SMTP/Mailpit y Playwright S5 no fue
ejecutada; Sprint 5 no está aceptado integralmente.

## Límites y autoridad

- La moneda y zona horaria proceden siempre de `propiedad`. La propiedad
  existente conserva `USD` y `America/Guayaquil`; no se fuerza MXN.
- PostgreSQL conserva la autoridad sobre inventario y concurrencia mediante
  `rh_sin_solape` y las protecciones de retenciones de V7.
- La cotización, moneda, importe, política y restricciones se recalculan en el
  servidor. El navegador nunca confirma una reserva ni un pago.
- Stripe Checkout se usa alojado, en modo de pruebas. No se persisten PAN, CVV
  ni secretos.
- Las llamadas externas se realizan fuera de transacciones PostgreSQL. Su
  intención y resultado se registran durablemente mediante operaciones de
  compensación/reconciliación.

## Credenciales públicas

Las sesiones públicas y la administración JWT son dominios separados.

- El token público tiene entropía criptográfica y solo se entrega al crearlo.
- En persistencia se guarda exclusivamente su hash.
- Cada credencial declara propósito, alcance, expiración, revocación y, cuando
  corresponda, consumo.
- Los propósitos de acceso a reserva, pago y pre-registro no son
  intercambiables.
- Código de confirmación y correo no constituyen autenticación.
- El token se presenta en `Authorization`; nunca forma parte de la ruta ni de
  parámetros de consulta. Los enlaces enviados por correo deben transportarlo
  en un fragmento de URL para evitar `Referer`, y la aplicación lo retira de la
  barra antes de efectuar llamadas.
- Tokens, hashes y datos personales se redactan de logs y bitácora.

## API pública implementada

Todos los recursos quedan bajo `/api/publico`; no se alteran los contratos
administrativos actuales.

| Método y ruta | Credencial | Contrato |
|---|---|---|
| `GET /api/publico/disponibilidad` | No | Entrada/salida, adultos, niños y tipo opcional. Devuelve opciones agregadas por tipo, política, restricciones, importes y moneda; nunca habitación, número o UUID interno. |
| `POST /api/publico/sesiones` | No | Crea una sesión pública de alcance limitado y devuelve el token una sola vez. |
| `POST /api/publico/retenciones` | Sesión pública + `Idempotency-Key` | Retiene una habitación elegida por el servidor a partir del tipo y rango. Payload distinto con la misma identidad/operación produce `409`. |
| `GET /api/publico/retenciones/actual` | Sesión pública | Estado efectivo y segundos restantes, sin identificadores internos. |
| `DELETE /api/publico/retenciones/actual` | Sesión pública + `Idempotency-Key` | Liberación idempotente. |
| `POST /api/publico/reservas` | Sesión pública + `Idempotency-Key` | Crea la reserva pendiente y sus datos mínimos; vuelve a cotizar y validar restricciones. |
| `POST /api/publico/pagos/checkout` | Credencial de pago + `Idempotency-Key` | Crea o reutiliza una operación Checkout para el importe y moneda calculados por servidor. |
| `POST /api/publico/pagos/webhooks/stripe` | Firma `Stripe-Signature` | Registra primero el evento único y después intenta aplicarlo. Una redirección del navegador nunca confirma. |
| `GET /api/publico/reservas/estado` | Credencial de reserva | Expone únicamente estado, código cuando ya esté confirmado y estado de comunicación. |
| `GET /api/publico/pre-registros` | Credencial de pre-registro | Devuelve el formulario mínimo y su estado. |
| `PUT /api/publico/pre-registros` | Credencial de pre-registro + `Idempotency-Key` | Completa idempotentemente el pre-registro de una reserva confirmada. |

Las respuestas de creación no exponen UUID internos. La protección contra abuso
(límites por IP/credencial y tamaño, rangos máximos y respuestas uniformes) es
obligatoria en S5.2.

## API privada implementada

- La administración de estancia mínima/máxima y cierres de llegada/salida
  conserva `TARIFA_MODIFICAR`.
- `POST /api/reservas/{id}/no-show` requiere `RESERVA_MODIFICAR`.
- La consulta operativa de pre-registro conserva `ESTANCIA_LEER`; reportes y
  seguimiento agregado conservan `REPORTE_VER`.
- No se añade ningún permiso: permanecen los 19 de S4.1.
- `GET /api/pre-registros?estado=` lista la bandeja operativa con
  `ESTANCIA_LEER`.
- La ficha `GET /api/reservas/{id}` agrega `estadoPago`, `estadoPreRegistro` y
  `estadoNotificaciones`; los dos primeros se minimizan según
  `FOLIO_LEER`/`ESTANCIA_LEER` y nunca exponen tokens ni errores SMTP.

## Consentimiento

`POST /api/publico/reservas` exige `aceptaTratamientoDatos=true` y acepta
`aceptaComunicaciones` opcional. El servidor vuelve a validarlos, los persiste
en el huésped (V11 para comunicaciones) y los incluye en la identidad
idempotente del payload.

## Pago, TTL y eventos

### Máquina de estados

```text
PENDIENTE -> APROBADO | RECHAZADO | CANCELADO
APROBADO  -> REEMBOLSADO
```

`RECHAZADO`, `CANCELADO` y `REEMBOLSADO` son terminales. Un evento tardío no
puede retroceder el estado. Todo evento del proveedor tiene identificador único,
hash de carga, fecha de recepción y resultado de procesamiento. Un duplicado
devuelve el resultado previo; un evento fuera de orden se conserva para
reconciliación sin aplicar una transición inválida.

### Contrato de diez minutos

1. Crear Checkout no modifica el TTL de la retención.
2. Al vencer la retención se expiran localmente retención/reserva y se registra
   `EXPIRAR_CHECKOUT`; el ejecutor solicitará explícitamente a Stripe la
   expiración de la sesión y reintentará fallos temporales.
3. Pago verificado dentro del TTL: una transacción corta bloquea
   reserva/retención, vuelve a comprobar vigencia e inventario, registra
   `APROBADO` y confirma atómicamente.
4. Pago aprobado después del TTL, webhook tardío o pérdida de la carrera:
   se conserva `APROBADO`, la reserva sigue `EXPIRADA` y se registra
   `REEMBOLSAR`. Nunca se reactiva ni recupera inventario.
5. Mientras el reembolso esté pendiente o haya fallado, el pago sigue
   `APROBADO` y la operación durable conserva intentos y próximo reintento.
   Solo el evento verificado de reembolso lo mueve a `REEMBOLSADO`.
6. Un evento duplicado no confirma, reembolsa ni notifica dos veces.
7. Una incertidumbre de comunicación registra `RECONCILIAR`; no se infiere
   éxito ni se mantiene abierta una transacción de base de datos.

## Pre-registro

- Existe como máximo uno por reserva y solo puede completarse para una reserva
  `CONFIRMADA`, antes del check-in.
- La tabla registra estado, aceptación/versionado de términos y marcas
  temporales. Los datos personales reutilizables permanecen en `huesped` para
  evitar copias.
- Completarlo es idempotente por credencial, operación y hash de payload.
- La credencial puede caducar o revocarse independientemente; completar el
  pre-registro la consume.
- Los plazos de conservación son configurables y no fijan todavía un plazo
  legal definitivo.

## Notificaciones

La outbox se inserta en la misma transacción que el evento de negocio. El envío
SMTP ocurre después y su fallo no revierte una reserva.

- Tipos mínimos: confirmación, enlace de pre-registro, instrucciones,
  recordatorio 72 h y recordatorio 24 h.
- Una clave de deduplicación identifica reserva, tipo y ventana.
- Se persisten estado, programación, intentos, próximo intento y error
  redactado; no se copia contenido personal innecesario.
- Mailpit se utilizará únicamente en pruebas aisladas de S5.2.

## Restricciones de venta

El servidor aplica estancia mínima, estancia máxima, cierre de llegada y cierre
de salida tanto al cotizar como al retener y crear. Una modificación requiere
`TARIFA_MODIFICAR` y no recalcula reservas históricas.

## No-show

- Admite ejecución manual y automática sobre una reserva `CONFIRMADA`, sin
  estancia/check-in.
- Es válido desde la hora límite local del día de llegada y también en días
  posteriores si el job estuvo interrumpido.
- La transición se serializa sobre la reserva y es idempotente.
- El cargo pendiente es `max(cargo según política - pagos netos aprobados, 0)`;
  los reembolsos reducen el pago neto. No se realiza un nuevo cargo automático.
- Estado, fecha, cargo, actor y origen manual/automático quedan auditados sin
  datos personales.
- Pasar a `NO_SHOW` libera inventario mediante los mecanismos existentes y
  nunca reactiva una reserva expirada.

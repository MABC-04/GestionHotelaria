# ADR-004 — Ciclo explícito de reserva pendiente y confirmada

- **Estado:** aceptado
- **Fecha:** 2026-11-28
- **Contexto:** Fase C, bloque aprobado C-00 y dependencia mínima de C-01
- **Sucesión:** refina temporalmente DEC-04 y el contrato `RESERVA::confirmar`
  del plan hasta implementar las retenciones en Fase D

## Contexto

El modelo ya distingue `PENDIENTE`, `CONFIRMADA` y `EXPIRADA`, y RN-06 ya
especifica la hora límite de una reserva `SIN_GARANTIA`. Falta fijar el contrato
operativo de confirmación sin adelantar estancia, folio, cobros ni el resto de
Fase C. El plan exige una retención con TTL para confirmar, pero ese mecanismo
no forma parte del bloque aprobado.

## Decisión

1. La confirmación es una operación explícita `PENDIENTE → CONFIRMADA`,
   protegida por el nuevo permiso `RESERVA_CONFIRMAR`.
2. Solo una garantía `TARJETA`, `DEPOSITO` o `EMPRESA` con `autorizadaEn`
   informada permite confirmar. `SIN_GARANTIA` permanece `PENDIENTE` y expira
   conforme a RN-06.
3. Confirmar una reserva ya `CONFIRMADA` devuelve `200` sin cambios: la
   operación no tiene payload y es idempotente. Cualquier otro estado devuelve
   `409`.
4. Como excepción temporal, C-00/C-01 no crea ni exige una retención de
   inventario. El TTL de retención y la hora límite de RN-06 son conceptos
   distintos; la retención se difiere a Fase D y RN-06 no se reutiliza como TTL.
5. Un job ejecutado cada minuto expira por RN-06 usando la fecha y zona horaria
   de la propiedad, no las del servidor.
6. Solo `PENDIENTE` y `CONFIRMADA` son cancelables; en ambos casos se aplica
   RN-05.
7. La migración técnica V4 autorizará al actor `SISTEMA` para ejecutar el
   trabajo automático.

## Alcance y consecuencias

- Este ADR habilita únicamente C-00 y la dependencia mínima de C-01. No habilita
  estancia, folio, cobros ni C-03 general.
- La ausencia temporal de retenciones deja una desviación conocida respecto de
  DEC-04 y del contrato del plan; debe cerrarse en Fase D antes de declarar
  completo el flujo con TTL.
- La autorización de confirmación debe existir de extremo a extremo en datos,
  seguridad y servicio. La base de datos conserva la autoridad concurrente de
  RN-01.
- RN-06 y sus tres invariantes existentes no cambian; tampoco cambian el
  catálogo OCL/Java ni su conteo de 45.
- Las pruebas deben cubrir permiso, tipos y autorización de garantía,
  idempotencia, conflictos de estado, cancelación con RN-05 y expiración en la
  zona de la propiedad.

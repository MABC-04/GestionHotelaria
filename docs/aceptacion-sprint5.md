# Matriz de aceptación de Sprint 5

Fecha documental: 2026-11-30. Estado global: **parcial; no aceptado
integralmente**.

| Requisito | Implementado | Evidencia aprobada | Estado de aceptación |
|---|---|---|---|
| HU-02 reserva web y pago | API/UI pública, retención, Checkout TEST, webhook idempotente y compensaciones | S5.1/S5.2; S5.3; S5.4.1; gate S5.4.2; Checkout alojado TEST y webhook firmado reales | Integración Stripe aprobada; flujo UI Playwright S5 no ejecutado |
| HU-19 restricciones | estancia mínima/máxima y cierres de llegada/salida al cotizar, retener y crear | `S51ModeloTest`, `S52BackendIT` y gate S5.4.2 aprobados | Implementación validada; flujo Playwright S5 no ejecutado |
| HU-23 pre-registro | credencial separada, formulario público y bandeja operativa | S5.1/S5.2; UI focalizada S5.3; gate S5.4.2; enlace entregado por Mailpit | Integración SMTP aprobada; flujo UI Playwright S5 no ejecutado |
| HU-24 notificaciones | outbox, recordatorios 72/24 h, deduplicación y reintentos | S5.1/S5.2; gate S5.4.2; tres notificaciones reales `ENVIADA` y recepción Mailpit | Entrega SMTP/Mailpit aprobada |
| CU-19 / RN-08 no-show | manual/automático, después del límite, idempotente, cargo neto calculado sin cobro nuevo | `S51ModeloTest`, `PagosPublicosNoShowIT`, `S52BackendIT` y gate S5.4.2 | Implementación validada; aceptación UI integral no ejecutada |

## Evidencia y clasificación

- **Aprobado:** gates focalizados consignados en `memoria.md`: S5.1, S5.2,
  S5.3, S5.4.1 y el punto de control MDD/IT de S5.4.2.
- **Aprobado externamente:** Checkout alojado Stripe TEST, pago de prueba,
  webhook firmado reenviado por Stripe CLI, evento `APLICADO`, outbox SMTP y
  recepción en Mailpit.
- **Defectos corregidos:** nombres explícitos de parámetros públicos y tipado
  SQL del filtro `tipo` nulo.
- **No ejecutado:** aceptación Playwright de la UI S5.
- **Pendiente:** ejecutar el flujo UI S5 sobre el perfil aislado documentado.

No se realizaron pruebas unitarias, IT, Playwright, servidores, base de datos,
instalación de dependencias ni CI durante S5.4.3.

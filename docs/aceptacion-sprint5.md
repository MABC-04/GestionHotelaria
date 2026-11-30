# Matriz de aceptación de Sprint 5

Fecha documental: 2026-11-30. Estado global: **parcial; no aceptado
integralmente**.

| Requisito | Implementado | Evidencia aprobada | Estado de aceptación |
|---|---|---|---|
| HU-02 reserva web y pago | API/UI pública, retención, Checkout TEST, webhook idempotente y compensaciones | S5.1/S5.2; S5.3; S5.4.1; gate S5.4.2 | Parcial: Stripe TEST y webhook con Stripe CLI no ejecutados |
| HU-19 restricciones | estancia mínima/máxima y cierres de llegada/salida al cotizar, retener y crear | `S51ModeloTest`, `S52BackendIT` y gate S5.4.2 aprobados | Implementación validada; flujo Playwright S5 no ejecutado |
| HU-23 pre-registro | credencial separada, formulario público y bandeja operativa | S5.1/S5.2; UI focalizada S5.3; gate S5.4.2 | Parcial: correo/enlace real vía Mailpit no ejecutado |
| HU-24 notificaciones | outbox, recordatorios 72/24 h, deduplicación y reintentos | S5.1/S5.2 y gate S5.4.2 | Parcial: entrega SMTP/Mailpit no ejecutada |
| CU-19 / RN-08 no-show | manual/automático, después del límite, idempotente, cargo neto calculado sin cobro nuevo | `S51ModeloTest`, `PagosPublicosNoShowIT`, `S52BackendIT` y gate S5.4.2 | Implementación validada; aceptación UI integral no ejecutada |

## Evidencia y clasificación

- **Aprobado:** gates focalizados consignados en `memoria.md`: S5.1, S5.2,
  S5.3, S5.4.1 y el punto de control MDD/IT de S5.4.2.
- **Implementado, no aceptación externa:** adaptadores Stripe TEST y SMTP,
  webhook firmado, UI pública y flujo de pre-registro.
- **No ejecutado:** Stripe CLI, webhook real TEST, Mailpit/SMTP y Playwright S5.
- **No fallido:** no existe una ejecución externa fallida que reclasificar; la
  causa es ausencia de herramientas/variables en S5.4.2.
- **Pendiente externo:** instalar/arrancar Stripe CLI y Mailpit, definir
  variables solo en proceso y ejecutar el flujo integral. La receta de
  instalación, ejecución y reanudación está en `README.md`.

No se realizaron pruebas unitarias, IT, Playwright, servidores, base de datos,
instalación de dependencias ni CI durante S5.4.3.

---
name: Reglas de negocio hotel
description: Interpreta RN-01 a RN-15 y preserva su semántica entre todas las capas
---

## Método

1. Localiza la regla en `analisis_sistema_reservas_hotel.md` y su refinamiento
   en el plan, OCL, catálogo Java y trazabilidad.
2. Describe precondición, transición, resultado, error y responsable último de
   la garantía.
3. Conserva vocabulario español y estados/enums existentes.
4. Usa intervalos hoteleros semiabiertos `[entrada, salida)`: una salida y una
   entrada el mismo día no se solapan.
5. Exige pruebas positivas, de frontera, negativas y, donde aplique,
   concurrentes.

## Reglas críticas

- RN-01: PostgreSQL decide la exclusión por habitación; `23P01` es conflicto.
- RN-04: no inventar precios cuando falta una noche tarifada.
- Descuentos, garantías, cancelaciones, capacidad y permisos deben coincidir en
  modelo, servicio, UI y pruebas.
- Una validación amigable en UI o Java no reemplaza la restricción autoritativa.

## Entrega

Para cada cambio, genera una tabla breve:

`RN | artefacto normativo | garantía ejecutable | endpoint/UI | prueba`.

Si las fuentes divergen, detén la implementación y eleva la decisión a
arquitectura. No implementes reglas de Fase C salvo un bloque identificado y
aprobado explícitamente por Build.

---
name: Documentación y trazabilidad
description: Actualiza documentación basada en evidencia y mantiene la matriz generada sin deriva
---

## Jerarquía de evidencia

Contrasta código, tests ejecutados, `memoria.md`, plan, requisitos y ADR. Cuando
README, AGENTS o CHANGELOG estén atrasados, actualízalos; no describas el estado
deseado como si estuviera implementado.

## Flujo

1. Recibe handoffs y resultados de QA.
2. Actualiza alcance, comandos, arquitectura y limitaciones con lenguaje preciso.
3. Vincula cada RN con modelo, garantía, API/UI y prueba.
4. Registra decisiones duraderas en ADR; no reescribas decisiones aceptadas sin
   una decisión sucesora.
5. Regenera `pms-docs/trazabilidad.md` con
   `.\mvnw.cmd -pl pms-generator -am process-classes`.
6. Revisa que el generador sea determinista y que el diff no incluya timestamps.

## Prohibiciones

No edites a mano la trazabilidad generada, no publiques cifras no comprobadas
ni documentes credenciales/puertos de una máquina. No declares Fase C completa
antes de satisfacer todos sus criterios; se permiten bloques parciales
identificados y aprobados explícitamente por Build.

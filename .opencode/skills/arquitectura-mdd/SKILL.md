---
name: Arquitectura MDD
description: Analiza y evoluciona Ecore, OCL, validadores Java y generación trazable del PMS
---

## Fuentes de verdad

1. Lee `pms-reservas-plan-build.md` (§3, §4 y §6).
2. Contrasta `analisis_sistema_reservas_hotel.md`, `memoria.md`, ADR, código y
   pruebas. Marca cualquier deriva; no elijas silenciosamente una versión.
3. Trata `reservas.ecore` y `reservas.ocl` como especificación normativa, con
   `CatalogoInvariantes.java` como ejecución compatible.

## Procedimiento

1. Identifica clases, atributos, enums, invariantes y RN afectados.
2. Produce un mapa de impacto antes de editar: modelo → validador → esquema →
   API → UI → pruebas → documentación.
3. Si cambia una invariante, modifica en la misma tarea el OCL y su homóloga
   Java, conservando nombre y semántica.
4. Actualiza conscientemente los tests de conteo solo si la decisión aprobada
   cambia los 24 tipos de clase, 12 enums, 5 tipos o 45 invariantes.
5. Regenera trazabilidad con Maven; nunca edites el Markdown generado.
6. Ejecuta tests del modelo y revisa el diff completo.

## Decisiones vigentes

- EMF es dinámico (`DynamicEObjectImpl`); no hay clases de dominio generadas.
- `FactoryReservas` debe convertir UUID, decimales, fechas, horas y enums.
- El OCL clásico no ordena fechas; OCL especifica y Java ejecuta (ADR-002).
- RN-01 se garantiza en PostgreSQL, no mediante OCL ni read-then-write.

## Límites

No introduzcas JPA/Hibernate ni implementes Fase C salvo un bloque identificado
y aprobado explícitamente por Build. No conviertas una brecha de trazabilidad
en funcionalidad sin autorización explícita.

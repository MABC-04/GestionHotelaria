---
name: Spring Boot REST
description: Implementa APIs Spring Boot transaccionales con JdbcClient y errores HTTP consistentes
---

## Convenciones

- Usa Spring Boot y `JdbcClient`; JPA/Hibernate están prohibidos.
- Mantén paquetes, DTO, columnas, mensajes y documentación en español.
- Define DTO de entrada/salida; no expongas filas ni detalles SQL.
- Usa validación Bean Validation para forma y servicio/base para negocio.
- Marca transacciones en operaciones multi-paso.

## Flujo

1. Parte del contrato de dominio y esquema aprobado.
2. Define endpoint, autorización, entrada, salida y estados HTTP.
3. Escribe consultas parametrizadas y mapeos explícitos.
4. Deja RN-01 a PostgreSQL y traduce `23P01` a 409.
5. Reutiliza `GlobalExceptionHandler` y excepciones de dominio.
6. Entrega el contrato a frontend y escenarios a testing.

## Compatibilidad

Conserva `/health` público y los contratos existentes salvo decisión explícita.
No añadas `repackage` sin classifier: el jar principal debe conservar recursos
Flyway. No implementes Fase C salvo un bloque identificado y aprobado
explícitamente por Build.

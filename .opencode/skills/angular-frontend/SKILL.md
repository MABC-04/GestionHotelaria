---
name: Angular frontend
description: Desarrolla Angular 22 standalone con contratos tipados, señales y pruebas Vitest
---

## Convenciones

- Conserva componentes standalone y `@angular/build:application`.
- Usa servicios tipados, `inject`, señales y formularios coherentes con el
  código cercano.
- Llama a `/api/...`, `/health` y `/actuator` con URLs relativas.
- Representa carga, vacío, éxito, validación y error; no ocultes 409/401/403.
- Mantén navegación por teclado, etiquetas y mensajes comprensibles.

## Flujo

1. Consume únicamente el contrato estabilizado por backend.
2. Evita duplicar la autoridad de reglas que viven en servidor/base.
3. Mantén JWT mediante interceptor, guard y `sessionStorage` existentes.
4. Añade o entrega escenarios para `HttpTestingController`.
5. Ejecuta con `npm.cmd`: tests sin watch y build de producción.

## Límites

No cambies `angular.json` ni inyectes analytics de máquina. No uses Karma, no
guardes credenciales, no incrustes el host del backend y no implementes Fase C.

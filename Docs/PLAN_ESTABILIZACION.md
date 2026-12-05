# Plan de estabilización de WISP — 2026-12-04

Objetivo: completar la aplicación local existente sin perder aportes, sin publicar ni fusionar.
Arquitectura: HTTP y WebSocket en 127.0.0.1, servicio persistente por identidad autenticada,
modelos POO y DAO SQLite. El ejercicio original en memoria queda separado como demostración.

Restricciones: Java 21; HTTP 8000 y WS 8080; data/wisp.db; conservar pruebas, controles y umbrales.
Estado inicial: feature/mvp-integration, HEAD 0572fec, numerosos cambios locales preexistentes.
Especificación: solicitud adjunta de auditoría final del usuario (fases 1–11).

- [x] Auditar código, commit 1adfd8e, ejecución 47274034009 y ejecutar línea base.
- [x] Corregir ciclo de vida en ServidorMensajeria, ServidorWispApp y lanzador E2E;
      probar puerto ocupado, cierre repetido, EOF del padre, reinicio y puertos liberados.
- [x] Extraer servicio SistemaMensajeria persistente; conservar ejercicio POO como demo;
      probar registro, credenciales, sesiones independientes y autorización.
- [x] Persistir tokens derivados y solicitudes idempotentes en SQLite con transacciones;
      probar reinicio, colisión de solicitud, escritura concurrente e historial offline.
- [x] Conectar registro, contactos e historial con UI existente; gestionar timeout,
      pendientes, reconexión y respuestas inválidas; ampliar regresiones Vitest.
- [x] Ejecutar Playwright con dos contextos, Java y SQLite reales; capturar ambos clientes,
      comprobar responsive, offline, autenticación, idempotencia y liberación de puertos.
- [x] Añadir caché/reintentos limitados de infraestructura a CI sin relajar los escáneres.
- [x] Ejecutar Maven verify, npm ci/sintaxis/lint/test, actualizar README, protocolo,
      DevSecOps y AUDITORIA_FINAL con evidencia real y límites explícitos.

Revisión transversal: confirmación perdida antes del reinicio; sesión revocada tras logout;
peticiones desde otro origen; dos envíos concurrentes con igual ID; cambio de cuenta con
mensajes pendientes. Cada caso verificado en su capa correspondiente.

Decisión: ejecutado en este checkout conservando los cambios sin commit para revisión del usuario.
No se realizaron push, merge ni despliegues.

# Integración WISP — MVP local

Base: PR #1 (módulos JavaScript), PR #3 (POO) y WISP_FINAL.zip (SQLite/WebSocket).
El esquema SQL y la separación DAO/DTO proceden del ZIP. Se adapta la conexión a una ruta inyectada, y la persistencia de texto utiliza el modelo Mensaje aprobado (máximo 1000 caracteres). No se copia la base de datos de demostración. Las tablas y los índices son idempotentes.

## Fase 1: SQLite
Prueba JUnit con archivo temporal, claves foráneas, unicidad, participantes, contenido Unicode y reapertura. Ejecutar `mvn verify`. No cambiar umbrales ni excluir nuevas clases.

## Alcance
Desarrollo local; autenticación pública, TLS, archivos y confirmación de lectura quedan fuera del MVP.

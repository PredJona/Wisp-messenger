# Entrega, despliegue y observabilidad previstos

## Requisitos para activar CD

El punto de entrada Java y el servidor WebSocket tienen TODO. Antes de añadir un Dockerfile se necesita un proceso que escuche, un protocolo documentado con gestión de errores, configuración externa del puerto y cierre ordenado. Para habilitar staging también se necesitan hosting, identidad del servicio, red, TLS, ambientes de GitHub y una prueba de intercambio entre clientes. La entrega persistente requerirá almacenamiento, retención y una estrategia de migraciones y copias de seguridad. El equipo aún debe definir proveedor, destinos y responsables de guardia.

## Construir una sola vez

Tras el merge, enlazar la construcción al **WISP Quality Gate** exitoso del SHA exacto en `master`. El workflow de entrega usará un Dockerfile multistage, imágenes base fijadas por digest, dependencias bloqueadas, marcas de tiempo de build reproducibles, usuario sin privilegios y un `.dockerignore` que descarte fuentes sensibles, cachés y reportes. Comprobar que la imagen arranca y que readiness responde. Generar SBOM SPDX o CycloneDX, evaluar vulnerabilidades altas y críticas y adjuntar procedencia verificable si la plataforma la admite. Verificar que una reconstrucción controlada del mismo origen produce el mismo resultado o documentar fuentes de variación.

Publicar en GHCR con un permiso `packages: write` limitado al job de entrega confiable. Asociar etiquetas `sha-<commit>` y SemVer `vX.Y.Z` cuando corresponda un release. Guardar digest OCI, commit, ejecución, SBOM y referencia a la atestación. El digest identifica el artefacto que puede desplegarse.

```mermaid
flowchart LR
    A["Merge validado"] --> B["Construir · probar arranque"]
    B --> C["Escanear · SBOM · procedencia"]
    C --> D["GHCR por digest"]
    D --> E["Staging"]
    E --> F["WebSocket real · integración · E2E"]
    F --> G["Aprobación de producción"]
    G --> H["Mismo digest en producción"]
    H --> I["Readiness · smoke · métricas"]
    I -->|Regresión| J["Restaurar digest anterior"]
```

## Promover y revertir

1. Configurar ambientes separados `staging` y `production` con destinos, variables y permisos independientes. Guardar referencias no sensibles como variables. Usar OIDC con identidad de corta duración si el proveedor lo soporta. Limitar el acceso a secretos del ambiente al job de despliegue aprobado. Aplicar TLS al tráfico WebSocket.
2. Serializar las operaciones de cada ambiente con grupos de concurrencia distintos y `cancel-in-progress: false`. Comprobar el digest aprobado inmediatamente antes de mutar el ambiente y registrar la versión anterior. Rechazar una promoción obsoleta.
3. Desplegar en staging por digest. Diferenciar liveness del proceso y readiness para aceptar sesiones. Usar dos clientes con cuentas de prueba para verificar conexión, envío, recepción, cierre y reconexión. Completar las pruebas E2E antes de autorizar producción.
4. Exigir revisión del ambiente de producción, verificar el digest, la procedencia y el resultado de staging. Promover la misma imagen. Validar salud y un mensaje sintético con datos de prueba.
5. Ante un fallo de readiness, entrega o degradación sostenida, detener la promoción, volver al último digest sano y repetir los smoke tests. Si hay migraciones, verificar compatibilidad con la versión anterior o ejecutar el procedimiento ensayado de restauración. Registrar operador, versiones, tiempo de recuperación y motivo.

## Observar el servidor cuando exista

Emitir logs JSON con hora UTC, nivel, evento, versión, ambiente e identificador de correlación. Excluir contenido de mensajes, credenciales e identificadores personales. Instrumentar un contador de mensajes procesados por resultado, un contador de reconexiones, un indicador de conexiones activas y un histograma de latencia. Mantener etiquetas de cardinalidad acotada.

Exponer las métricas a Prometheus dentro del ambiente y usar Grafana para seguir disponibilidad, latencia p95, errores, mensajes procesados y reconexiones. Correlacionar cada despliegue con su digest en los paneles. Definir umbrales y ventanas de alertas con mediciones de staging y una persona responsable de responder antes de abrir producción.

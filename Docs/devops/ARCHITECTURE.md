# Arquitectura de WISP y de su CI

## Punto de partida

La auditoría se hizo sobre `a42564e`. GitHub identificó `master` como rama predeterminada del repositorio público. El PR #1 incorporó `feature/messaging-system` (`df9e206`). La raíz de `master` es `4041cbb`, mientras que `main` parte de `92339a7` en un historial independiente. GitHub informó de cinco cuentas con acceso de escritura o administración, Actions habilitado y cero rulesets al comenzar.

| Componente inspeccionado | Comportamiento disponible |
|---|---|
| Siete clases Java | Cinco constructores guardan datos. `Usuario` inicializa su estado como Desconectado. `Main`, el servicio, validaciones y operaciones del servidor tienen TODO. Las siete clases compilaron con `javac --release 21`. |
| `pom.xml` original | Declaraba las coordenadas Maven, release 21 y UTF-8. En una copia limpia Maven 3.9.16 completó `verify`, produjo un JAR e informó `No tests to run`. |
| Seis módulos ESM | `users`, `messages` y `notifications` manejan datos en memoria. `app` coordina sesión y contacto. `connection` y `reconnection` gestionan el WebSocket, su cierre y hasta cinco reintentos separados por tres segundos. |
| Pruebas originales | Dos páginas HTML con comprobaciones manuales. La de `app` combina módulos en el cliente. Faltaban suites ejecutables de Java y JavaScript. |
| Infraestructura original | Sin workflow, base de datos, servidor de mensajería operativo ni manifiestos de despliegue. El árbol local incluía una salida Maven sin versionar. |

## Del hallazgo a la implementación

1. Conservar el historial, las demostraciones y los documentos académicos. Usar una rama de trabajo y reutilizar el directorio `Docs` para evitar diferencias de mayúsculas entre Windows y Linux.
2. Validar los constructores y estados iniciales que Java implementa. En el cliente, ejercitar las operaciones en memoria y los temporizadores con un WebSocket de prueba. Una suite vacía o sin pruebas ejecutadas bloquea la validación.
3. Ejecutar en paralelo los controles de aplicación, workflows y seguridad. El gate central recibe las conclusiones de la misma ejecución del PR.
4. Vincular el gate al ruleset de `master`, conservar revisión humana y preparar la promoción de un futuro artefacto por digest.

```mermaid
flowchart LR
    E["PR · push a master · manual"] --> CI["ci.yml"]
    CI --> J["Java 21 · Maven verify"]
    CI --> F["Node 24 · ESLint · Vitest"]
    CI --> Q["quality.yml · actionlint"]
    CI --> S["security.yml · SAST, secretos y dependencias"]
    J --> G["WISP Quality Gate"]
    F --> G
    Q --> G
    S --> G
    G --> P["Ruleset + revisión humana"]
```

Cada job se ejecuta en un runner efímero de GitHub. El gate consume resultados y métricas. Los informes expiran a los siete días. Un binario de una contribución nunca se promociona a un ambiente desde ese flujo.
